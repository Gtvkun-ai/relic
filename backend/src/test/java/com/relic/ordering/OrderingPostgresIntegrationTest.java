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
@SpringBootTest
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

    @BeforeEach
    void cleanDatabase() {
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
