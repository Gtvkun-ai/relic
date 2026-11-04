package com.relic.ordering;

import com.relic.identity.domain.UserAccount;
import com.relic.identity.domain.UserRole;
import com.relic.identity.infrastructure.UserAccountRepository;
import com.relic.ordering.events.OrderConfirmed;
import com.relic.testsupport.PostgresTestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * V6 integration test: domain event + persistent publication registry + async module listener + idempotency.
 *
 * <p>Đây không phải unit test mock ApplicationEventPublisher. Mục tiêu là chứng minh toàn pipeline thật:</p>
 * <pre>
 * HTTP -> Ordering @Transactional
 *      -> publish domain event
 *      -> Spring Modulith JDBC event_publication (cùng PostgreSQL transaction)
 *      -> COMMIT
 *      -> @ApplicationModuleListener async + REQUIRES_NEW
 *      -> notification_intents
 *      -> event_publication = COMPLETED
 * </pre>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfiguration.class)
@ActiveProfiles("test")
class DomainEventsPostgresIntegrationTest {

    private static final Pattern ACCESS_TOKEN = Pattern.compile("\\\"accessToken\\\":\\\"([^\\\"]+)\\\"");
    private static final Pattern ORDER_ID = Pattern.compile("\\\"orderId\\\":\\\"([^\\\"]+)\\\"");

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserAccountRepository accounts;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired ApplicationEventPublisher events;
    @Autowired PlatformTransactionManager transactionManager;

    @BeforeEach
    void cleanBusinessData() {
        /*
         * Không truncate event_publication/notification_intents ở đây.
         *
         * Lý do: @ApplicationModuleListener là async. Một test class khác vừa commit event có thể còn đang hoàn tất
         * listener khi test này bắt đầu. Truncate bảng registry đúng lúc đó sẽ tạo race trong test suite.
         * Mỗi assertion V6 vì vậy dùng orderId/eventId/timestamp riêng để chỉ nhìn dữ liệu do chính test tạo.
         */
        jdbc.update("delete from order_items");
        jdbc.update("delete from orders");
        jdbc.update("delete from cart_items");
        jdbc.update("delete from carts");
        jdbc.update("delete from inventory_items");
        jdbc.update("delete from user_account_roles");
        jdbc.update("delete from user_accounts");
        jdbc.update("delete from products");
        jdbc.update("delete from product_collections");
    }

    @Test
    void checkoutPersistsPublicationThenNotificationCompletesIt() throws Exception {
        var productId = insertProduct("event-product", "Event Product", new BigDecimal("120.00"));
        initializeInventory(productId, 5);
        var buyer = register("event-buyer@example.com", "password-123");
        addToCart(buyer, productId, 2);

        var startedAt = Instant.now().minusSeconds(1);
        var orderId = checkoutAndGetId(buyer);

        // Listener là async nên HTTP response KHÔNG có nghĩa side-effect đã chạy xong.
        // Ta polling có timeout thay vì sleep một con số cố định dễ flaky trên CI chậm.
        await("ORDER_PLACED notification intent", Duration.ofSeconds(20), () ->
                count("""
                        select count(*) from notification_intents
                        where order_id = ? and notification_type = 'ORDER_PLACED'
                        """, orderId) == 1
        );

        await("ORDER_PLACED publication completed", Duration.ofSeconds(20), () ->
                count("""
                        select count(*) from event_publication
                        where listener_id = 'notification.order-placed.v1'
                          and publication_date >= ?
                          and status = 'COMPLETED'
                          and completion_date is not null
                          and serialized_event like ?
                        """, startedAt, "%" + orderId + "%") >= 1
        );

        assertThat(count("""
                select count(*) from notification_intents
                where order_id = ? and notification_type = 'ORDER_PLACED'
                """, orderId)).isEqualTo(1);
    }

    @Test
    void confirmationPublishesIndependentBusinessFact() throws Exception {
        var productId = insertProduct("confirmed-event", "Confirmed Event", new BigDecimal("90.00"));
        initializeInventory(productId, 3);
        var buyer = register("confirm-event-buyer@example.com", "password-123");
        addToCart(buyer, productId, 1);
        var orderId = checkoutAndGetId(buyer);

        // Đợi placed listener xong để assertion dưới chỉ tập trung transition confirm.
        await("placed intent before confirm", Duration.ofSeconds(20), () ->
                count("select count(*) from notification_intents where order_id = ? and notification_type = 'ORDER_PLACED'", orderId) == 1
        );

        var merchant = createMerchantAndLogin("event-merchant@example.com", "merchant-pass-123");
        mockMvc.perform(post("/api/v1/orders/{orderId}/confirm", orderId)
                        .header("Authorization", "Bearer " + merchant))
                .andExpect(status().isOk());

        await("ORDER_CONFIRMED notification intent", Duration.ofSeconds(20), () ->
                count("select count(*) from notification_intents where order_id = ? and notification_type = 'ORDER_CONFIRMED'", orderId) == 1
        );

        await("ORDER_CONFIRMED publication completed", Duration.ofSeconds(20), () ->
                count("""
                        select count(*) from event_publication
                        where listener_id = 'notification.order-confirmed.v1'
                          and status = 'COMPLETED'
                          and serialized_event like ?
                        """, "%" + orderId + "%") >= 1
        );
    }

    @Test
    void failedCheckoutRollsBackBusinessDataAndNeverPublishesPlacedEvent() throws Exception {
        var first = insertProduct("event-ok", "Enough Stock", new BigDecimal("10.00"));
        var second = insertProduct("event-oos", "Out Of Stock", new BigDecimal("20.00"));
        initializeInventory(first, 5);
        initializeInventory(second, 1);
        var buyer = register("event-rollback@example.com", "password-123");
        addToCart(buyer, first, 1);
        addToCart(buyer, second, 2); // line thứ hai chắc chắn fail reserve

        var before = count("select count(*) from event_publication where listener_id = 'notification.order-placed.v1'");

        mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", "Bearer " + buyer))
                .andExpect(status().isConflict());

        /*
         * Không có OrderPlaced vì code chỉ publish sau khi reserve tất cả line + save order + checkout cart.
         * Đây cũng chứng minh ta không dùng event để thay thế invariant đồng bộ của Inventory.
         */
        assertThat(count("select count(*) from orders")).isZero();
        assertThat(count("select count(*) from event_publication where listener_id = 'notification.order-placed.v1'"))
                .isEqualTo(before);
    }

    @Test
    void duplicateDeliveryCreatesOnlyOneNotificationIntent() {
        var eventId = UUID.randomUUID();
        var orderId = UUID.randomUUID();
        var ownerId = UUID.randomUUID();
        var event = new OrderConfirmed(eventId, orderId, ownerId, Instant.now());
        var tx = new TransactionTemplate(transactionManager);

        /*
         * Cố tình publish CÙNG business event hai lần trong transaction thật.
         * Đây mô phỏng at-least-once delivery/resubmission: consumer không được giả định "listener chỉ chạy 1 lần".
         */
        tx.executeWithoutResult(status -> {
            events.publishEvent(event);
            events.publishEvent(event);
        });

        await("idempotent notification intent", Duration.ofSeconds(20), () ->
                count("select count(*) from notification_intents where source_event_id = ?", eventId) == 1
        );

        assertThat(count("select count(*) from notification_intents where source_event_id = ?", eventId))
                .isEqualTo(1);
    }

    private UUID checkoutAndGetId(String token) throws Exception {
        var result = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(extract(ORDER_ID, result.getResponse().getContentAsString(), "orderId"));
    }

    private void addToCart(String token, UUID productId, int quantity) throws Exception {
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + productId + "\",\"quantity\":" + quantity + "}"))
                .andExpect(status().isOk());
    }

    private String register(String email, String password) throws Exception {
        var result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return extract(ACCESS_TOKEN, result.getResponse().getContentAsString(), "accessToken");
    }

    private String createMerchantAndLogin(String email, String password) throws Exception {
        var merchant = UserAccount.register(email, passwordEncoder.encode(password));
        merchant.grantRole(UserRole.MERCHANT);
        accounts.saveAndFlush(merchant);

        var result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return extract(ACCESS_TOKEN, result.getResponse().getContentAsString(), "accessToken");
    }

    private UUID insertProduct(String slug, String name, BigDecimal price) {
        var id = UUID.randomUUID();
        var now = Instant.now();
        jdbc.update("""
                insert into products(
                    id, slug, name, description, price, currency, status,
                    collection_id, limited_edition, edition_size, created_at, updated_at
                ) values (?, ?, ?, ?, ?, 'VND', 'ACTIVE', null, false, null, ?, ?)
                """, id, slug, name, "V6 test product", price, Timestamp.from(now), Timestamp.from(now));
        return id;
    }

    private void initializeInventory(UUID productId, int onHand) {
        var now = Instant.now();
        jdbc.update("""
                insert into inventory_items(id, product_id, on_hand, reserved, version, created_at, updated_at)
                values (?, ?, ?, 0, 0, ?, ?)
                """, UUID.randomUUID(), productId, onHand, Timestamp.from(now), Timestamp.from(now));
    }

    private int count(String sql, Object... args) {
        Object[] converted = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            if (args[i] instanceof Instant instant) {
                converted[i] = Timestamp.from(instant);
            } else {
                converted[i] = args[i];
            }
        }
        return jdbc.queryForObject(sql, Integer.class, converted);
    }

    /**
     * Polling helper nhỏ, không thêm Awaitility chỉ cho bốn assertion async.
     * Timeout có message rõ để khi CI fail biết listener nào không hoàn tất.
     */
    private static void await(String description, Duration timeout, BooleanSupplier condition) {
        var deadline = System.nanoTime() + timeout.toNanos();
        AssertionError last = null;

        while (System.nanoTime() < deadline) {
            try {
                if (condition.getAsBoolean()) {
                    return;
                }
            } catch (AssertionError error) {
                last = error;
            }

            try {
                Thread.sleep(50);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Interrupted while waiting for " + description, interrupted);
            }
        }

        if (last != null) {
            throw last;
        }
        throw new AssertionError("Timed out after " + timeout + " waiting for " + description);
    }

    private static String extract(Pattern pattern, String body, String field) {
        var matcher = pattern.matcher(body);
        if (!matcher.find()) {
            throw new AssertionError(field + " missing from response: " + body);
        }
        return matcher.group(1);
    }
}
