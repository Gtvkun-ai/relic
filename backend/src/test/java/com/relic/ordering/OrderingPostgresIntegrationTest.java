package com.relic.ordering;

import com.relic.identity.domain.UserAccount;
import com.relic.identity.domain.UserRole;
import com.relic.identity.infrastructure.UserAccountRepository;
import com.relic.testsupport.PostgresTestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * V5 integration test chạy xuyên HTTP -> JWT/RBAC -> Cart/Catalog/Inventory public contract -> Ordering -> PostgreSQL.
 */
@SpringBootTest(properties = {"relic.payment.vnpay.tmn-code=TEST0001", "relic.payment.vnpay.hash-secret=test-v12-only-secret"})
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfiguration.class)
@ActiveProfiles("test")
class OrderingPostgresIntegrationTest {

    private static final Pattern ACCESS_TOKEN = Pattern.compile("\\\"accessToken\\\":\\\"([^\\\"]+)\\\"");
    private static final Pattern ORDER_ID = Pattern.compile("\\\"orderId\\\":\\\"([^\\\"]+)\\\"");

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserAccountRepository accounts;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired com.relic.ordering.report.SalesReportQuery salesReportQuery;

    @BeforeEach
    void cleanDatabase() {
        jdbc.update("delete from vnpay_payments");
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
    void checkoutReservesStockAndCreatesImmutableTransactionSnapshot() throws Exception {
        var productId = insertProduct("limited-one", "Limited One", new BigDecimal("100.00"), "VND", "ACTIVE");
        initializeInventory(productId, 3);
        var buyer = register("buyer@example.com", "password-123");
        addToCart(buyer, productId, 2);

        mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", "Bearer " + buyer))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_CONFIRMATION"))
                .andExpect(jsonPath("$.subtotal").value(200.00))
                .andExpect(jsonPath("$.items[0].productId").value(productId.toString()))
                .andExpect(jsonPath("$.items[0].quantity").value(2));

        assertThat(jdbc.queryForObject(
                "select reserved from inventory_items where product_id = ?", Integer.class, productId
        )).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "select status from carts", String.class
        )).isEqualTo("CHECKED_OUT");
        assertThat(jdbc.queryForObject("select count(*) from orders", Integer.class)).isEqualTo(1);
    }

    @Test
    void checkoutRejectsChangedPriceBeforeTouchingInventoryOrCart() throws Exception {
        var productId = insertProduct("repriced", "Repriced", new BigDecimal("100.00"), "VND", "ACTIVE");
        initializeInventory(productId, 5);
        var buyer = register("price@example.com", "password-123");
        addToCart(buyer, productId, 1);

        jdbc.update("update products set price = ?, updated_at = ? where id = ?", new BigDecimal("125.00"), Timestamp.from(Instant.now()), productId);

        mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", "Bearer " + buyer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_PRICE_CHANGED"));

        assertThat(jdbc.queryForObject(
                "select reserved from inventory_items where product_id = ?", Integer.class, productId
        )).isZero();
        assertThat(jdbc.queryForObject("select status from carts", String.class)).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("select count(*) from orders", Integer.class)).isZero();
    }

    @Test
    void failedSecondLineRollsBackReservationOfFirstLine() throws Exception {
        var first = insertProduct("first", "First", new BigDecimal("10.00"), "VND", "ACTIVE");
        var second = insertProduct("second", "Second", new BigDecimal("20.00"), "VND", "ACTIVE");
        initializeInventory(first, 5);
        initializeInventory(second, 1);
        var buyer = register("rollback@example.com", "password-123");
        addToCart(buyer, first, 2);
        addToCart(buyer, second, 2);

        mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", "Bearer " + buyer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_INSUFFICIENT_STOCK"));

        assertThat(jdbc.queryForObject(
                "select reserved from inventory_items where product_id = ?", Integer.class, first
        )).isZero();
        assertThat(jdbc.queryForObject("select count(*) from orders", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select status from carts", String.class)).isEqualTo("ACTIVE");
    }

    @Test
    void merchantConfirmationCommitsReservationButCustomerCannotConfirm() throws Exception {
        var productId = insertProduct("confirmable", "Confirmable", new BigDecimal("50.00"), "VND", "ACTIVE");
        initializeInventory(productId, 3);
        var buyer = register("owner@example.com", "password-123");
        addToCart(buyer, productId, 2);
        var orderId = checkoutAndGetId(buyer);

        mockMvc.perform(post("/api/v1/orders/{orderId}/confirm", orderId)
                        .header("Authorization", "Bearer " + buyer))
                .andExpect(status().isForbidden());

        var merchant = createMerchantAndLogin("merchant@example.com", "merchant-pass-123");
        mockMvc.perform(post("/api/v1/orders/{orderId}/confirm", orderId)
                        .header("Authorization", "Bearer " + merchant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        assertThat(jdbc.queryForObject(
                "select on_hand from inventory_items where product_id = ?", Integer.class, productId
        )).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select reserved from inventory_items where product_id = ?", Integer.class, productId
        )).isZero();
    }

    @Test
    void customerCanCancelOwnPendingOrderAndReservationIsReleased() throws Exception {
        var productId = insertProduct("cancelable", "Cancelable", new BigDecimal("70.00"), "VND", "ACTIVE");
        initializeInventory(productId, 2);
        var owner = register("cancel@example.com", "password-123");
        addToCart(owner, productId, 1);
        var orderId = checkoutAndGetId(owner);

        mockMvc.perform(post("/api/v1/orders/{orderId}/cancel", orderId)
                        .header("Authorization", "Bearer " + owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertThat(jdbc.queryForObject(
                "select reserved from inventory_items where product_id = ?", Integer.class, productId
        )).isZero();
        assertThat(jdbc.queryForObject(
                "select on_hand from inventory_items where product_id = ?", Integer.class, productId
        )).isEqualTo(2);
    }

    @Test
    void anotherCustomerCannotReadOrCancelOwnersOrder() throws Exception {
        var productId = insertProduct("private-order", "Private", new BigDecimal("80.00"), "VND", "ACTIVE");
        initializeInventory(productId, 2);
        var owner = register("owner2@example.com", "password-123");
        var stranger = register("stranger@example.com", "password-123");
        addToCart(owner, productId, 1);
        var orderId = checkoutAndGetId(owner);

        mockMvc.perform(get("/api/v1/orders/{orderId}", orderId)
                        .header("Authorization", "Bearer " + stranger))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/orders/{orderId}/cancel", orderId)
                        .header("Authorization", "Bearer " + stranger))
                .andExpect(status().isNotFound());
    }

    @Test
    void sameCartCannotBeCheckedOutTwice() throws Exception {
        var productId = insertProduct("single-checkout", "Single Checkout", new BigDecimal("30.00"), "VND", "ACTIVE");
        initializeInventory(productId, 3);
        var buyer = register("once@example.com", "password-123");
        addToCart(buyer, productId, 1);

        checkoutAndGetId(buyer);

        mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", "Bearer " + buyer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ORDER_EMPTY_CART"));

        assertThat(jdbc.queryForObject("select count(*) from orders", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select reserved from inventory_items where product_id = ?", Integer.class, productId
        )).isEqualTo(1);
    }

    private UUID checkoutAndGetId(String token) throws Exception {
        var result = mockMvc.perform(post("/api/v1/orders/checkout")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andReturn();
        var matcher = ORDER_ID.matcher(result.getResponse().getContentAsString());
        if (!matcher.find()) {
            throw new AssertionError("orderId missing from checkout response");
        }
        return UUID.fromString(matcher.group(1));
    }

    // V12: test nghiệp vụ xuyên HTTP + PostgreSQL thật, không mock kho/ordering.
    private UUID limitedDrop(int cap, int limit, Instant opens, Instant closes) {
        var product = insertProduct("drop-" + UUID.randomUUID(), "V12 limited", new BigDecimal("100.00"), "VND", "ACTIVE");
        jdbc.update("update products set limited_edition=true, edition_size=? where id=?", cap, product);
        initializeInventory(product, cap);
        jdbc.update("""
                insert into drops(id,slug,name,product_id,edition_size,per_account_limit,opens_at,closes_at,status,created_at,updated_at)
                values (?,?,?,?,?,?,?,?,?,now(),now())
                """, UUID.randomUUID(), "drop-"+UUID.randomUUID(), "V12 drop", product, cap, limit,
                Timestamp.from(opens), Timestamp.from(closes), "SCHEDULED");
        return product;
    }

    @Test
    void v12RejectsScheduledAndEndedDrops() throws Exception {
        var now = Instant.now();
        var upcoming = limitedDrop(5, 2, now.plusSeconds(3600), now.plusSeconds(7200));
        var ended = limitedDrop(5, 2, now.minusSeconds(7200), now.minusSeconds(3600));
        var a = register("early@example.com", "password-123");
        var b = register("late@example.com", "password-123");
        addToCart(a, upcoming, 1); addToCart(b, ended, 1);
        for (var token : java.util.List.of(a,b)) {
            mockMvc.perform(post("/api/v1/orders/checkout").header("Authorization", "Bearer " + token))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ORDER_DROP_CLOSED"));
        }
        assertThat(jdbc.queryForObject("select count(*) from orders", Integer.class)).isZero();
    }

    @Test
    void v12AccountQuotaIncludesPendingAndCancellationReleasesIt() throws Exception {
        var now = Instant.now();
        var product = limitedDrop(5, 1, now.minusSeconds(60), now.plusSeconds(3600));
        var buyer = register("quota@example.com", "password-123");
        addToCart(buyer, product, 1);
        var first = checkoutAndGetId(buyer);
        addToCart(buyer, product, 1);
        mockMvc.perform(post("/api/v1/orders/checkout").header("Authorization", "Bearer " + buyer))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ORDER_DROP_ACCOUNT_LIMIT"));
        mockMvc.perform(post("/api/v1/orders/{id}/cancel",first).header("Authorization","Bearer " + buyer)).andExpect(status().isOk());
        checkoutAndGetId(buyer);
    }

    @Test
    void v12TwoBuyersCannotReserveLastEdition() throws Exception {
        var now = Instant.now();
        var product = limitedDrop(1, 1, now.minusSeconds(60), now.plusSeconds(3600));
        var a = register("race-a@example.com", "password-123");
        var b = register("race-b@example.com", "password-123");
        addToCart(a, product, 1); addToCart(b, product, 1);
        var gate = new java.util.concurrent.CountDownLatch(1);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.function.Function<String, java.util.concurrent.Callable<Integer>> checkout = token -> () -> {
                gate.await();
                return mockMvc.perform(post("/api/v1/orders/checkout").header("Authorization", "Bearer " + token))
                        .andReturn().getResponse().getStatus();
            };
            var first = pool.submit(checkout.apply(a)); var second = pool.submit(checkout.apply(b));
            gate.countDown();
            assertThat(java.util.List.of(first.get(30, java.util.concurrent.TimeUnit.SECONDS), second.get(30, java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201,409);
            assertThat(jdbc.queryForObject("select reserved from inventory_items where product_id=?", Integer.class, product)).isEqualTo(1);
        } finally { pool.shutdownNow(); }
    }

    @Test
    void v20BatchStockAndPaymentReferenceRespectOwnership() throws Exception {
        var product = limitedDrop(2, 1, Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600));
        var buyer = register("v20-buyer@example.com", "password-123");
        var other = register("v20-other@example.com", "password-123");
        addToCart(buyer, product, 1);
        var order = checkoutAndGetId(buyer);
        mockMvc.perform(get("/api/v1/inventory/batch").param("ids", product.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].available").value(1));
        mockMvc.perform(post("/api/v1/payments/vnpay/orders/{id}", order).header("Authorization", "Bearer " + buyer)).andExpect(status().isOk());
        var ref = jdbc.queryForObject("select txn_ref from vnpay_payments where order_id=?", String.class, order);
        mockMvc.perform(get("/api/v1/payments/references/{ref}",ref).header("Authorization","Bearer " + other)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/payments/references/{ref}",ref).header("Authorization","Bearer " + buyer)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        mockMvc.perform(get("/api/v1/payments/admin/pending").header("Authorization","Bearer " + buyer)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/auth/config")).andExpect(status().isOk()).andExpect(jsonPath("$.googleClientId").exists());
        mockMvc.perform(get("/api/v1/payments/vnpay/return").param("vnp_TxnRef",ref)).andExpect(status().isFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Location",org.hamcrest.Matchers.endsWith("#/payment")));
        assertThat(jdbc.queryForObject("select status from vnpay_payments where order_id=?",String.class,order)).isEqualTo("PENDING");
    }

    @Test
    void v12SignedIpnIssuesOneCertificatePerUnitAndCannotDuplicate() throws Exception {
        var now = Instant.now();
        var product = limitedDrop(5, 2, now.minusSeconds(60), now.plusSeconds(3600));
        var buyer = register("serial@example.com", "password-123");
        var stranger = register("other@example.com", "password-123");
        addToCart(buyer, product, 2);
        var order = checkoutAndGetId(buyer);
        mockMvc.perform(post("/api/v1/payments/vnpay/orders/{id}", order).header("Authorization", "Bearer " + buyer)).andExpect(status().isOk());
        var ref = jdbc.queryForObject("select txn_ref from vnpay_payments where order_id=?", String.class, order);
        var params = new java.util.HashMap<>(java.util.Map.of("vnp_TmnCode","TEST0001","vnp_TxnRef",ref,
                "vnp_Amount","20000","vnp_ResponseCode","00","vnp_TransactionStatus","00","vnp_TransactionNo","123456"));
        params.put("vnp_SecureHash",new com.relic.payment.application.VnpaySigner().sign(params,"test-v12-only-secret"));
        var request = get("/api/v1/payments/vnpay/ipn"); params.forEach(request::param);
        mockMvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.RspCode").value("00"));
        var repeated = get("/api/v1/payments/vnpay/ipn"); params.forEach(repeated::param);
        mockMvc.perform(repeated).andExpect(status().isOk()).andExpect(jsonPath("$.RspCode").value("02"));
        assertThat(jdbc.queryForList("select serial_number from certificates where order_id=? order by serial_number",String.class,order))
                .containsExactly("001/5","002/5");
        mockMvc.perform(get("/api/v1/me/certificates").header("Authorization","Bearer " + buyer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mockMvc.perform(get("/api/v1/me/certificates").header("Authorization","Bearer " + stranger))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        var certToken = jdbc.queryForObject("select token from certificates where order_id=? and serial_number='001/5'", String.class, order);
        String path = "/api/v1/me/certificates/{token}/pdf";
        mockMvc.perform(get(path, certToken)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(path, certToken).header("Authorization", "Bearer " + stranger)).andExpect(status().isNotFound());
        var pdf = mockMvc.perform(get(path, certToken).header("Authorization", "Bearer " + buyer))
                .andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().contentType(MediaType.APPLICATION_PDF))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(pdfText(pdf)).contains("001/5", certToken);
        assertThat(jdbc.queryForObject("select count(*) from certificates where order_id=?", Integer.class, order)).isEqualTo(2);
    }

    @Test
    void v13ReportUsesConfirmedTimeInVietnamAndChecksAdminRole() throws Exception {
        // 17:00 UTC là 00:00 ngày kế tiếp tại Việt Nam. Mốc cuối không được tính.
        var start = Instant.parse("2026-11-26T17:00:00Z");
        var end = start.plusSeconds(86400);
        insertReportOrder("CONFIRMED", "VND", "125.00", start);
        insertReportOrder("CONFIRMED", "USD", "8.00", start.plusSeconds(1));
        insertReportOrder("CONFIRMED", "VND", "999.00", start.minusSeconds(1));
        insertReportOrder("CONFIRMED", "VND", "999.00", end);
        insertReportOrder("CANCELLED", "VND", "999.00", start);
        insertReportOrder("PENDING_CONFIRMATION", "VND", "999.00", start);
        var date = java.time.LocalDate.of(2026, 11, 27);
        var rows = salesReportQuery.revenue(date, date);
        assertThat(rows).hasSize(2);
        assertThat(rows).allMatch(r -> r.day().equals(date) && r.orders() == 1);
        assertThat(rows.stream().filter(r -> r.currency().equals("VND")).findFirst().orElseThrow().amount()).isEqualByComparingTo("125.00");
        assertThat(rows.stream().filter(r -> r.currency().equals("USD")).findFirst().orElseThrow().amount()).isEqualByComparingTo("8.00");
        var admin = createStaffAndLogin("reports-admin@example.com", "password-123", UserRole.ADMIN);
        var merchant = createMerchantAndLogin("reports-merchant@example.com", "password-123");
        var buyer = register("reports-buyer@example.com", "password-123");
        String path = "/api/v1/admin/reports/revenue/pdf";
        mockMvc.perform(get(path).param("from", "2026-11-27").param("to", "2026-11-27")).andExpect(status().isUnauthorized());
        for (var token : java.util.List.of(buyer, merchant)) {
            mockMvc.perform(get(path).param("from", "2026-11-27").param("to", "2026-11-27")
                    .header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        }
        var response = mockMvc.perform(get(path).param("from", "2026-11-27").param("to", "2026-11-27")
                .header("Authorization", "Bearer " + admin)).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().contentType(MediaType.APPLICATION_PDF))
                .andReturn().getResponse();
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(response.getHeader("Content-Disposition")).contains("attachment");
        assertThat(pdfText(response.getContentAsByteArray())).contains("125.00", "USD", "VND");
        mockMvc.perform(get(path).param("from", "2026-11-28").param("to", "2026-11-27")
                .header("Authorization", "Bearer " + admin)).andExpect(status().isBadRequest());
    }

    private UUID insertReportOrder(String status, String currency, String amount, Instant timestamp) {
        var id = UUID.randomUUID();
        var at = Timestamp.from(timestamp);
        jdbc.update("""
                insert into orders(id,owner_id,source_cart_id,status,currency,subtotal,online_payment_started,version,created_at,updated_at,confirmed_at,cancelled_at,reservation_expires_at)
                values (?,?,?,?,?,?,true,0,?,?,?,?,?)
                """, id, UUID.randomUUID(), UUID.randomUUID(), status, currency, new BigDecimal(amount), at, at,
                status.equals("CONFIRMED") ? at : null, status.equals("CANCELLED") ? at : null,
                Timestamp.from(timestamp.plusSeconds(900)));
        return id;
    }

    @Test
    void v13DropReportCountsOnlyConfirmedLinesInDropWindow() throws Exception {
        var start = Instant.parse("2026-11-26T17:00:00Z");
        var end = start.plusSeconds(3600);
        var product = limitedDrop(5, 2, start, end);
        var dropId = jdbc.queryForObject("select id from drops where product_id=?", UUID.class, product);
        for (var status : java.util.List.of("CONFIRMED", "CANCELLED", "PENDING_CONFIRMATION")) {
            var id = insertReportOrder(status, "VND", "200.00", start.plusSeconds(1));
            insertReportLine(id, product);
        }
        insertReportLine(insertReportOrder("CONFIRMED", "VND", "200.00", end), product);
        // Đơn đặt trong kỳ nhưng xác nhận sau khi đóng vẫn được tính theo chính sách báo cáo.
        jdbc.update("update orders set confirmed_at=? where status='CONFIRMED' and created_at<?", Timestamp.from(end.plusSeconds(1)), Timestamp.from(end));
        var snapshot = salesReportQuery.drop(dropId);
        assertThat(snapshot.rows()).hasSize(1);
        assertThat(snapshot.rows().getFirst().confirmedUnits()).isEqualTo(2);
        assertThat(snapshot.rows().getFirst().amount()).isEqualByComparingTo("200.00");
        var admin = createStaffAndLogin("drop-report-admin@example.com", "password-123", UserRole.ADMIN);
        var pdf = mockMvc.perform(get("/api/v1/admin/reports/drops/{id}/pdf", dropId)
                .header("Authorization", "Bearer " + admin)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(pdfText(pdf)).contains("40.0%", "VND");
        mockMvc.perform(get("/api/v1/admin/reports/drops/{id}/pdf", UUID.randomUUID())
                .header("Authorization", "Bearer " + admin)).andExpect(status().isNotFound());
    }

    private void insertReportLine(UUID order, UUID product) {
        jdbc.update("""
                insert into order_items(id,order_id,product_id,product_slug,product_name,unit_price,currency,quantity)
                values (?,?,?,'report-test','V13 fixture',100,'VND',2)
                """, UUID.randomUUID(), order, product);
    }

    private String pdfText(byte[] pdf) throws Exception {
        var reader = new com.lowagie.text.pdf.PdfReader(pdf);
        try { return new com.lowagie.text.pdf.parser.PdfTextExtractor(reader).getTextFromPage(1); }
        finally { reader.close(); }
    }

    @Test
    void v12NoticeReadRequiresOwnership() throws Exception {
        var owner = register("notice-owner@example.com", "password-123");
        var stranger = register("notice-stranger@example.com", "password-123");
        var userId = jdbc.queryForObject("select id from user_accounts where email=?", UUID.class, "notice-owner@example.com");
        var id = UUID.randomUUID();
        jdbc.update("""
                insert into notification_intents(id,source_event_id,order_id,recipient_user_id,notification_type,status,occurred_at,created_at)
                values (?,?,?,?, 'ORDER_PLACED','PENDING',now(),now())
                """, id,UUID.randomUUID(),UUID.randomUUID(),userId);
        mockMvc.perform(get("/api/v1/me/notices/unread").header("Authorization","Bearer " + owner)).andExpect(status().isOk()).andExpect(jsonPath("$.unread").value(1));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/me/notices/{id}/read",id)
                .header("Authorization","Bearer " + stranger)).andExpect(status().isNotFound());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/me/notices/{id}/read",id)
                .header("Authorization","Bearer " + owner)).andExpect(status().isOk()).andExpect(jsonPath("$.read").value(true));
        mockMvc.perform(get("/api/v1/me/notices/unread").header("Authorization","Bearer " + owner)).andExpect(status().isOk()).andExpect(jsonPath("$.unread").value(0));
    }

    private void addToCart(String token, UUID productId, int quantity) throws Exception {
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + productId + "\",\"quantity\":" + quantity + "}"))
                .andExpect(status().isOk());
    }

    // V14: HTTP + JWT thật + GraphQL + PostgreSQL; không mock resolver.
    @Test
    void v14GraphqlRequiresStaffRole() throws Exception {
        String payload = "{\"query\":\"{ catalogSummary { products } }\"}";
        mockMvc.perform(post("/api/v1/admin/graphql").contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isUnauthorized());
        String customer = register("graphql-customer@example.com", "password-123");
        mockMvc.perform(post("/api/v1/admin/graphql").header("Authorization", "Bearer " + customer)
                        .contentType(MediaType.APPLICATION_JSON).content(payload))
                .andExpect(status().isForbidden());
    }

    @Test
    void v14GraphqlReadsPageAndNestedRelations() throws Exception {
        String staff = createStaffAndLogin("graphql-staff@example.com", "password-123", UserRole.MERCHANT);
        var first = insertProduct("graphql-a", "A", new BigDecimal("123.45"), "VND", "ACTIVE");
        insertProduct("graphql-b", "B", new BigDecimal("200.00"), "VND", "ARCHIVED");
        var collection = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update("insert into product_collections(id,slug,name,description,active,created_at,updated_at) values (?,?,?,?,?,?,?)",
                collection, "graphql-collection", "GraphQL Collection", "Demo", true, now, now);
        jdbc.update("update products set collection_id = ?, limited_edition = true, edition_size = 10 where id = ?", collection, first);
        var dropId = UUID.randomUUID();
        jdbc.update("""
                insert into drops(id,slug,name,product_id,edition_size,per_account_limit,opens_at,closes_at,status,created_at,updated_at)
                values (?,?,?,?,?,?,?,?,?,now(),now())
                """, dropId, "graphql-drop", "GraphQL Drop", first, 10, 2,
                Timestamp.from(Instant.now().minusSeconds(60)), Timestamp.from(Instant.now().plusSeconds(3600)), "LIVE");
        mockMvc.perform(post("/api/v1/admin/graphql").header("Authorization", "Bearer " + staff)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                        {"query":"{ catalogSummary { products activeProducts archivedProducts } adminProducts(size:1,status:ACTIVE) { totalItems totalPages items { id price status collection { name } drop { id } } } adminCollections { totalItems } adminDrops { totalItems } }"}
                        """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.data.catalogSummary.products").value("2"))
                .andExpect(jsonPath("$.data.catalogSummary.archivedProducts").value("1"))
                .andExpect(jsonPath("$.data.adminProducts.totalItems").value("1"))
                .andExpect(jsonPath("$.data.adminProducts.items[0].id").value(first.toString()))
                .andExpect(jsonPath("$.data.adminProducts.items[0].price").value("123.45"))
                .andExpect(jsonPath("$.data.adminProducts.items[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.adminProducts.items[0].collection.name").value("GraphQL Collection"))
                .andExpect(jsonPath("$.data.adminProducts.items[0].drop.id").value(dropId.toString()))
                .andExpect(jsonPath("$.data.adminCollections.totalItems").value("1"))
                .andExpect(jsonPath("$.data.adminDrops.totalItems").value("1"));
    }

    @Test
    void v14GraphqlRejectsOversizedPageAndMutation() throws Exception {
        String staff = createStaffAndLogin("graphql-admin@example.com", "password-123", UserRole.ADMIN);
        mockMvc.perform(post("/api/v1/admin/graphql").header("Authorization", "Bearer " + staff)
                        .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"{ adminProducts(size:51) { totalItems } }\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.errors[0]").exists());
        // Không có Mutation root; request invalid được GraphQL trả errors (HTTP tùy media type).
        mockMvc.perform(post("/api/v1/admin/graphql").header("Authorization", "Bearer " + staff)
                        .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"mutation { archiveProduct }\"}"))
                .andExpect(jsonPath("$.errors[0]").exists());
    }

    @Test
    void v14GraphqlRejectsExcessiveAliases() throws Exception {
        String staff = createStaffAndLogin("graphql-limit@example.com", "password-123", UserRole.ADMIN);
        var query = new StringBuilder("{");
        for (int i = 0; i < 110; i++) query.append(" alias").append(i).append(": catalogSummary { products } ");
        query.append("}");
        mockMvc.perform(post("/api/v1/admin/graphql").header("Authorization", "Bearer " + staff)
                        .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"" + query + "\"}"))
                .andExpect(jsonPath("$.errors[0]").exists());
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
        return createStaffAndLogin(email, password, UserRole.MERCHANT);
    }

    private String createStaffAndLogin(String email, String password, UserRole role) throws Exception {
        var staff = UserAccount.register(email, passwordEncoder.encode(password));
        staff.grantRole(role);
        accounts.saveAndFlush(staff);

        var result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return extract(ACCESS_TOKEN, result.getResponse().getContentAsString(), "accessToken");
    }

    private UUID insertProduct(String slug, String name, BigDecimal price, String currency, String status) {
        var id = UUID.randomUUID();
        var now = Instant.now();
        jdbc.update("""
                insert into products(
                    id, slug, name, description, price, currency, status,
                    collection_id, limited_edition, edition_size, created_at, updated_at
                ) values (?, ?, ?, ?, ?, ?, ?, null, false, null, ?, ?)
                """, id, slug, name, "Test product", price, currency, status, Timestamp.from(now), Timestamp.from(now));
        return id;
    }

    private void initializeInventory(UUID productId, int onHand) {
        var now = Instant.now();
        jdbc.update("""
                insert into inventory_items(id, product_id, on_hand, reserved, version, created_at, updated_at)
                values (?, ?, ?, 0, 0, ?, ?)
                """, UUID.randomUUID(), productId, onHand, Timestamp.from(now), Timestamp.from(now));
    }

    private static String extract(Pattern pattern, String body, String field) {
        var matcher = pattern.matcher(body);
        if (!matcher.find()) {
            throw new AssertionError(field + " missing from response: " + body);
        }
        return matcher.group(1);
    }
}
