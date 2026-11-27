package com.relic.analytics;

import com.relic.analytics.application.AnalyticsEvent;
import com.relic.analytics.infrastructure.AnalyticsKafkaConfiguration;
import com.relic.identity.domain.UserAccount;
import com.relic.identity.domain.UserRole;
import com.relic.identity.infrastructure.UserAccountRepository;
import com.relic.ordering.events.ConfirmedProductUnits;
import com.relic.payment.application.VnpaySigner;
import com.relic.testsupport.PostgresTestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Test thật: HTTP/JWT + PostgreSQL + Kafka KRaft; RabbitMQ tắt để tách trách nhiệm. */
@SpringBootTest(properties={"relic.analytics.enabled=true", "relic.analytics.publish-delay-ms=100",
        "relic.payment.vnpay.tmn-code=TEST0001", "relic.payment.vnpay.hash-secret=test-v15-only-secret"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({PostgresTestcontainersConfiguration.class, AnalyticsKafkaIntegrationTest.Broker.class})
class AnalyticsKafkaIntegrationTest {
    @TestConfiguration(proxyBeanMethods=false)
    static class Broker {
        @Bean @ServiceConnection KafkaContainer kafkaContainer() {
            return new KafkaContainer(DockerImageName.parse("apache/kafka:4.1.1"));
        }
    }
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired KafkaTemplate<String,String> kafka;
    @Autowired ApplicationEventPublisher events;
    @Autowired PlatformTransactionManager tx;
    @Autowired UserAccountRepository accounts;
    @Autowired PasswordEncoder passwords;

    @Test void customerViewsAndMerchantConfirmationReachKafkaAndRanking() throws Exception {
        UUID product=product("ACTIVE");
        String buyer=register(), merchant=staff();
        // Hai request giống nhau trong ngày chỉ tính một lượt (kể cả React StrictMode).
        for (int i=0;i<2;i++) mvc.perform(post("/api/v1/analytics/views/{id}",product).header("Authorization","Bearer "+buyer))
                .andExpect(status().isAccepted());
        UUID order=checkout(buyer,product,2);
        assertThat(count(product,"PRODUCT_CONFIRMED")).isZero(); // PENDING chưa được tính là bán.
        mvc.perform(post("/api/v1/orders/{id}/confirm",order).header("Authorization","Bearer "+merchant))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));
        await(() -> count(product,"PRODUCT_VIEWED")==1 && count(product,"PRODUCT_CONFIRMED")==2);
        await(() -> jdbc.queryForObject("select count(*) from analytics_outbox where product_id=? and published_at is not null",Long.class,product)==2);
        mvc.perform(get("/api/v1/analytics/trending").param("sort","BEST_SELLING"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.productId == '"+product+"')].confirmedUnits").value(org.hamcrest.Matchers.hasItem(2)));
        mvc.perform(get("/api/v1/analytics/trending").param("sort","TRENDING"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.productId == '"+product+"')].score").value(org.hamcrest.Matchers.hasItem(11)));
    }

    @Test void signedVnpayIpnEmitsOnceAndCancelledOrderDoesNotCount() throws Exception {
        UUID product=product("ACTIVE"); String buyer=register();
        UUID cancelled=checkout(buyer,product,1);
        mvc.perform(post("/api/v1/orders/{id}/cancel",cancelled).header("Authorization","Bearer "+buyer)).andExpect(status().isOk());
        UUID order=checkout(buyer,product,3);
        mvc.perform(post("/api/v1/payments/vnpay/orders/{id}",order).header("Authorization","Bearer "+buyer)).andExpect(status().isOk());
        String ref=jdbc.queryForObject("select txn_ref from vnpay_payments where order_id=?",String.class,order);
        var params=new HashMap<>(Map.of("vnp_TmnCode","TEST0001","vnp_TxnRef",ref,"vnp_Amount","30000",
                "vnp_ResponseCode","00","vnp_TransactionStatus","00","vnp_TransactionNo","123456"));
        params.put("vnp_SecureHash",new VnpaySigner().sign(params,"test-v15-only-secret"));
        for (String expected : java.util.List.of("00","02")) {
            var request=get("/api/v1/payments/vnpay/ipn"); params.forEach(request::param);
            mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.RspCode").value(expected));
        }
        await(() -> count(product,"PRODUCT_CONFIRMED")==3);
        assertThat(jdbc.queryForObject("select count(*) from analytics_outbox where product_id=?",Long.class,product)).isEqualTo(1);
    }

    @Test void rollbackLeavesNoOutboxAndReplayDoesNotDoubleCount() throws Exception {
        var product=product("ACTIVE"); var now=Instant.now();
        var order=UUID.randomUUID(); var fact=new ConfirmedProductUnits(order,product,4,now);
        var wire=AnalyticsEvent.confirmed(order,product,4,now);
        new TransactionTemplate(tx).executeWithoutResult(s -> { events.publishEvent(fact); s.setRollbackOnly(); });
        assertThat(jdbc.queryForObject("select count(*) from analytics_outbox where event_id=?",Long.class,wire.eventId())).isZero();
        new TransactionTemplate(tx).executeWithoutResult(s -> { events.publishEvent(fact); events.publishEvent(fact); });
        await(() -> count(product,"PRODUCT_CONFIRMED")==4);
        // Gửi bản trùng + poison + marker cùng partition; marker xuất hiện nghĩa là bản trước đã xử lý.
        send(product,wire.encode());
        var rejected=send(product,"malformed-v15");
        var marker=AnalyticsEvent.view(UUID.randomUUID(),product,now); send(product,marker.encode());
        await(() -> count(product,"PRODUCT_VIEWED")==1);
        assertThat(count(product,"PRODUCT_CONFIRMED")).isEqualTo(4);
        assertThat(jdbc.queryForObject("select count(*) from analytics_rejected_records where topic=? and partition_id=? and record_offset=?",
                Long.class,rejected.topic(),rejected.partition(),rejected.offset())).isEqualTo(1);
    }

    @Test void rankingExcludesArchivedAndOldEventsAndAdminIsProtected() throws Exception {
        UUID archived=product("ARCHIVED"), old=product("ACTIVE"), viewed=product("ACTIVE");
        var now=Instant.now();
        send(archived,AnalyticsEvent.confirmed(UUID.randomUUID(),archived,99,now).encode());
        send(old,AnalyticsEvent.confirmed(UUID.randomUUID(),old,99,now.minusSeconds(8*86400L)).encode());
        send(viewed,AnalyticsEvent.view(UUID.randomUUID(),viewed,now).encode());
        await(() -> count(archived,"PRODUCT_CONFIRMED")==99 && count(old,"PRODUCT_CONFIRMED")==99 && count(viewed,"PRODUCT_VIEWED")==1);
        mvc.perform(get("/api/v1/analytics/trending").param("limit","20"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.productId == '"+archived+"')]").isEmpty())
                .andExpect(jsonPath("$[?(@.productId == '"+old+"')]").isEmpty())
                .andExpect(jsonPath("$[?(@.productId == '"+viewed+"')]").isNotEmpty());
        mvc.perform(get("/api/v1/analytics/trending").param("sort","BEST_SELLING").param("limit","20"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.productId == '"+viewed+"')]").isEmpty());
        mvc.perform(get("/api/v1/analytics/trending").param("limit","21")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/admin/analytics")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/analytics/views/{id}",viewed)).andExpect(status().isUnauthorized());
        String buyer=register();
        mvc.perform(get("/api/v1/admin/analytics").header("Authorization","Bearer "+buyer)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/analytics/views/{id}",archived).header("Authorization","Bearer "+buyer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/admin/analytics").header("Authorization","Bearer "+staff())).andExpect(status().isOk())
                .andExpect(jsonPath("$.collectionEnabled").value(true)).andExpect(jsonPath("$.top").isArray());
    }

    @Test void failedBrokerAckKeepsOutboxPendingAndRetryMarksPublished() {
        // Mô phỏng ACK lỗi có kiểm soát để không phải stop container giữa suite.
        // JDBC và transaction vẫn là PostgreSQL thật. Rollback cuối test tránh làm giả dữ liệu broker.
        var product=UUID.randomUUID();
        var event=AnalyticsEvent.confirmed(UUID.randomUUID(),product,1,Instant.now());
        @SuppressWarnings("unchecked") KafkaTemplate<String,String> fake=org.mockito.Mockito.mock(KafkaTemplate.class);
        var publisher=new com.relic.analytics.infrastructure.AnalyticsKafkaPublisher(jdbc,fake);
        org.mockito.Mockito.when(fake.send(AnalyticsKafkaConfiguration.TOPIC,product.toString(),event.encode()))
                .thenReturn(java.util.concurrent.CompletableFuture.failedFuture(new IllegalStateException("Broker unavailable")))
                .thenReturn(java.util.concurrent.CompletableFuture.completedFuture(null));
        new TransactionTemplate(tx).executeWithoutResult(s -> {
            jdbc.update("insert into analytics_outbox(event_id,product_id,payload,created_at) values (?,?,?,now()-interval '365 days')",
                    event.eventId(),product,event.encode());
            publisher.publishDue();
            assertThat(jdbc.queryForObject("select attempts from analytics_outbox where event_id=?",Integer.class,event.eventId())).isEqualTo(1);
            assertThat(jdbc.queryForObject("select published_at is null from analytics_outbox where event_id=?",Boolean.class,event.eventId())).isTrue();
            jdbc.update("update analytics_outbox set next_attempt_at=now() where event_id=?",event.eventId());
            publisher.publishDue();
            assertThat(jdbc.queryForObject("select published_at is not null from analytics_outbox where event_id=?",Boolean.class,event.eventId())).isTrue();
            s.setRollbackOnly();
        });
    }

    private org.apache.kafka.clients.producer.RecordMetadata send(UUID product,String wire) throws Exception {
        return kafka.send(AnalyticsKafkaConfiguration.TOPIC,product.toString(),wire).get(15,TimeUnit.SECONDS).getRecordMetadata();
    }
    private long count(UUID product,String type) {
        return jdbc.queryForObject("select coalesce(sum(quantity),0) from analytics_events where product_id=? and event_type=?",Long.class,product,type);
    }
    private static void await(BooleanSupplier condition) throws Exception {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(45);
        while(!condition.getAsBoolean() && System.nanoTime()<deadline) Thread.sleep(100);
        assertThat(condition.getAsBoolean()).as("Kafka projection eventually updates").isTrue();
    }
    private UUID product(String status) {
        UUID id=UUID.randomUUID();
        jdbc.update("""
                insert into products(id,slug,name,description,price,currency,status,limited_edition,created_at,updated_at)
                values (?,?,?,'V15 test',100,'VND',?,false,now(),now())
                """,id,"v15-"+id,"V15 Product",status);
        jdbc.update("insert into inventory_items(id,product_id,on_hand,reserved,version,created_at,updated_at) values (?,?,10,0,0,now(),now())",UUID.randomUUID(),id);
        return id;
    }
    private UUID checkout(String buyer,UUID product,int quantity) throws Exception {
        mvc.perform(post("/api/v1/cart/items").header("Authorization","Bearer "+buyer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"productId\":\""+product+"\",\"quantity\":"+quantity+"}" )).andExpect(status().isOk());
        String json=mvc.perform(post("/api/v1/orders/checkout").header("Authorization","Bearer "+buyer))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(extract(json,"orderId"));
    }
    private String register() throws Exception { return auth("register",UUID.randomUUID()+"@example.com"); }
    private String staff() throws Exception {
        String email=UUID.randomUUID()+"@example.com";
        var user=UserAccount.register(email,passwords.encode("password-123")); user.grantRole(UserRole.MERCHANT); accounts.saveAndFlush(user);
        return auth("login",email);
    }
    private String auth(String path,String email) throws Exception {
        var res=mvc.perform(post("/api/v1/auth/"+path).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\""+email+"\",\"password\":\"password-123\"}" )).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(path.equals("register")?201:200);
        return extract(res.getContentAsString(),"accessToken");
    }
    private static String extract(String json,String key) {
        var matcher=Pattern.compile("\""+key+"\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        if (!matcher.find()) throw new AssertionError("Missing "+key);
        return matcher.group(1);
    }
}
