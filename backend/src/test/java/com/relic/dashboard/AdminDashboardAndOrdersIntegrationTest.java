package com.relic.dashboard;

import com.relic.identity.domain.UserAccount;
import com.relic.identity.domain.UserRole;
import com.relic.identity.infrastructure.UserAccountRepository;
import com.relic.testsupport.PostgresTestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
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
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm chứng Dashboard Summary (Nhóm 3), lọc/phân trang/chi tiết Admin Orders & Payment Detail (Nhóm 4),
 * và endpoint restock HTTP (Nhóm 1).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfiguration.class)
@ActiveProfiles("test")
class AdminDashboardAndOrdersIntegrationTest {

    private static final Pattern ACCESS_TOKEN = Pattern.compile("\\\"accessToken\\\":\\\"([^\\\"]+)\\\"");

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserAccountRepository accounts;
    @Autowired PasswordEncoder passwordEncoder;

    @BeforeEach
    @AfterEach
    void clean() {
        jdbc.update("delete from vnpay_payments");
        jdbc.update("delete from order_items");
        jdbc.update("delete from orders");
        jdbc.update("delete from cart_items");
        jdbc.update("delete from carts");
        jdbc.update("delete from drops");
        jdbc.update("delete from certificates");
        jdbc.update("delete from inventory_items");
        jdbc.update("delete from products");
        jdbc.update("delete from product_collections");
        jdbc.update("delete from user_account_roles");
        jdbc.update("delete from user_accounts");
    }

    @Test
    void dashboardSummaryAggregatesMetricsAndEnforcesRbac() throws Exception {
        var now = Instant.now();
        var customer = createAccount("buyer@relic.vn", UserRole.CUSTOMER, false);
        var suspended = createAccount("blocked@relic.vn", UserRole.CUSTOMER, true);
        var admin = createAccount("admin@relic.vn", UserRole.ADMIN, false);
        var customerToken = login("buyer@relic.vn");
        var adminToken = login("admin@relic.vn");

        // Customer không được xem dashboard
        mockMvc.perform(get("/api/v1/admin/dashboard/summary")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        var pActive = insertProduct("active-art", "Active Art", new BigDecimal("1200000.00"), "VND", "ACTIVE", 10);
        var pArchived = insertProduct("archived-art", "Archived Art", new BigDecimal("900000.00"), "VND", "ARCHIVED", 5);
        insertInventory(pActive, 3, 1); // available = 2 <= 5 (low stock)

        // 1 drop đang mở + 1 drop đã kết thúc (mỗi drop gắn một product_id duy nhất theo uq_drops_product)
        insertDrop("live-drop", "Live Drop", pActive, now.minus(1, ChronoUnit.HOURS), now.plus(2, ChronoUnit.HOURS), "LIVE");
        insertDrop("ended-drop", "Ended Drop", pArchived, now.minus(5, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS), "ENDED");

        // 3 đơn: 1 PENDING (có VNPay PENDING), 1 CONFIRMED (VND), 1 CANCELLED
        var pendingOrderId = insertOrder(customer.getId(), "PENDING_CONFIRMATION", "VND", new BigDecimal("1200000.00"), true, now);
        insertOrderItem(pendingOrderId, pActive, "active-art", "Active Art", new BigDecimal("1200000.00"), "VND", 1);
        insertVnpay(pendingOrderId, customer.getId(), "TXN_PENDING_001", 1200000L, "PENDING", now);

        var confirmedOrderId = insertOrder(customer.getId(), "CONFIRMED", "VND", new BigDecimal("2400000.00"), false, now.minus(10, ChronoUnit.MINUTES));
        insertOrderItem(confirmedOrderId, pActive, "active-art", "Active Art", new BigDecimal("1200000.00"), "VND", 2);

        insertOrder(suspended.getId(), "CANCELLED", "VND", new BigDecimal("1200000.00"), false, now.minus(20, ChronoUnit.MINUTES));

        mockMvc.perform(get("/api/v1/admin/dashboard/summary")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeProducts").value(1))
                .andExpect(jsonPath("$.archivedProducts").value(1))
                .andExpect(jsonPath("$.ordersByStatus.pending").value(1))
                .andExpect(jsonPath("$.ordersByStatus.confirmed").value(1))
                .andExpect(jsonPath("$.ordersByStatus.cancelled").value(1))
                .andExpect(jsonPath("$.ordersByStatus.total").value(3))
                .andExpect(jsonPath("$.confirmedRevenue[0].currency").value("VND"))
                .andExpect(jsonPath("$.confirmedRevenue[0].amount").value(2400000.00))
                .andExpect(jsonPath("$.confirmedRevenue[0].confirmedOrders").value(1))
                .andExpect(jsonPath("$.totalUsers").value(3))
                .andExpect(jsonPath("$.activeUsers").value(2))
                .andExpect(jsonPath("$.suspendedUsers").value(1))
                .andExpect(jsonPath("$.openDrops").value(1))
                .andExpect(jsonPath("$.pendingVnpayPayments").value(1))
                .andExpect(jsonPath("$.recentPendingOrders[0].orderId").value(pendingOrderId.toString()))
                .andExpect(jsonPath("$.recentPendingOrders[0].buyerEmail").value("buyer@relic.vn"))
                .andExpect(jsonPath("$.lowStockProducts[0].productId").value(pActive.toString()))
                .andExpect(jsonPath("$.lowStockProducts[0].available").value(2));

        // Kiểm chứng lọc & phân trang GET /api/v1/orders/admin + chi tiết đơn + payment detail
        mockMvc.perform(get("/api/v1/orders/admin")
                        .param("status", "CONFIRMED")
                        .param("page", "0")
                        .param("size", "10")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].orderId").value(confirmedOrderId.toString()))
                .andExpect(jsonPath("$.items[0].buyerEmail").value("buyer@relic.vn"));

        mockMvc.perform(get("/api/v1/orders/admin/{id}", pendingOrderId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.buyerEmail").value("buyer@relic.vn"))
                .andExpect(jsonPath("$.onlinePaymentStarted").value(true))
                .andExpect(jsonPath("$.items[0].name").value("Active Art"));

        mockMvc.perform(get("/api/v1/payments/admin/orders/{id}", pendingOrderId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.txnRef").value("TXN_PENDING_001"))
                .andExpect(jsonPath("$.status").value("PENDING"));

        // Đơn không dùng VNPay -> 204 No Content
        mockMvc.perform(get("/api/v1/payments/admin/orders/{id}", confirmedOrderId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());

        // Kiểm chứng HTTP restock endpoint + RBAC
        mockMvc.perform(post("/api/v1/admin/inventory/{id}/restock", pActive)
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":2}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/admin/inventory/{id}/restock", pActive)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onHand").value(7))
                .andExpect(jsonPath("$.reserved").value(1))
                .andExpect(jsonPath("$.available").value(6));
    }

    private UserAccount createAccount(String email, UserRole role, boolean suspended) {
        var user = UserAccount.register(email, passwordEncoder.encode("secret-pass-123"));
        if (role != UserRole.CUSTOMER) user.grantRole(role);
        if (suspended) user.suspend();
        return accounts.saveAndFlush(user);
    }

    private String login(String email) throws Exception {
        var res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"secret-pass-123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        var matcher = ACCESS_TOKEN.matcher(res.getResponse().getContentAsString());
        if (!matcher.find()) throw new AssertionError("No token");
        return matcher.group(1);
    }

    private UUID insertProduct(String slug, String name, BigDecimal price, String currency, String status, int editionSize) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update("""
                insert into products (id, slug, name, description, price, currency, status, limited_edition, edition_size, created_at, updated_at)
                values (?, ?, ?, 'Description', ?, ?, ?, true, ?, ?, ?)
                """, id, slug, name, price, currency, status, editionSize, now, now);
        return id;
    }

    private void insertInventory(UUID productId, int onHand, int reserved) {
        var now = Timestamp.from(Instant.now());
        jdbc.update("""
                insert into inventory_items (id, product_id, on_hand, reserved, version, created_at, updated_at)
                values (?, ?, ?, ?, 0, ?, ?)
                """, UUID.randomUUID(), productId, onHand, reserved, now, now);
    }

    private void insertDrop(String slug, String name, UUID productId, Instant opensAt, Instant closesAt, String status) {
        var now = Timestamp.from(Instant.now());
        jdbc.update("""
                insert into drops (id, slug, name, description, product_id, edition_size, per_account_limit, opens_at, closes_at, status, created_at, updated_at)
                values (?, ?, ?, 'Drop', ?, 10, 1, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), slug, name, productId, Timestamp.from(opensAt), Timestamp.from(closesAt), status, now, now);
    }

    private UUID insertOrder(UUID ownerId, String status, String currency, BigDecimal subtotal, boolean onlineStarted, Instant createdAt) {
        var id = UUID.randomUUID();
        var ts = Timestamp.from(createdAt);
        var exp = Timestamp.from(createdAt.plus(15, ChronoUnit.MINUTES));
        var confirmedAt = "CONFIRMED".equals(status) ? ts : null;
        var cancelledAt = "CANCELLED".equals(status) ? ts : null;
        jdbc.update("""
                insert into orders (id, owner_id, source_cart_id, status, currency, subtotal, online_payment_started, version, created_at, updated_at, confirmed_at, cancelled_at, reservation_expires_at)
                values (?, ?, ?, ?, ?, ?, ?, 0, ?, ?, ?, ?, ?)
                """, id, ownerId, UUID.randomUUID(), status, currency, subtotal, onlineStarted, ts, ts, confirmedAt, cancelledAt, exp);
        return id;
    }

    private void insertOrderItem(UUID orderId, UUID productId, String slug, String name, BigDecimal unitPrice, String currency, int qty) {
        jdbc.update("""
                insert into order_items (id, order_id, product_id, product_slug, product_name, unit_price, currency, quantity)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), orderId, productId, slug, name, unitPrice, currency, qty);
    }

    private void insertVnpay(UUID orderId, UUID ownerId, String txnRef, long amountVnd, String status, Instant createdAt) {
        jdbc.update("""
                insert into vnpay_payments (id, order_id, owner_id, txn_ref, amount_vnd, status, created_at)
                values (?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), orderId, ownerId, txnRef, amountVnd, status, Timestamp.from(createdAt));
    }
}
