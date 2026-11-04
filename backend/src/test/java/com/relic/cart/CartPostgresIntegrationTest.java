package com.relic.cart;

import com.relic.testsupport.PostgresTestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * V4 integration test chạy xuyên HTTP -> JWT -> IdentityContext -> Cart -> Catalog contract -> PostgreSQL thật.
 *
 * <p>Mục tiêu quan trọng nhất là chứng minh ownership không phụ thuộc ownerId do client gửi lên:
 * API chỉ thao tác cart của subject trong JWT.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfiguration.class)
@ActiveProfiles("test")
class CartPostgresIntegrationTest {

    private static final Pattern ACCESS_TOKEN = Pattern.compile("\\\"accessToken\\\":\\\"([^\\\"]+)\\\"");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void cleanDatabase() {
        // Xóa theo thứ tự dependency để mỗi test có state hoàn toàn độc lập.
        jdbc.update("delete from cart_items");
        jdbc.update("delete from carts");
        jdbc.update("delete from inventory_items");
        jdbc.update("delete from user_account_roles");
        jdbc.update("delete from user_accounts");
        jdbc.update("delete from products");
        jdbc.update("delete from product_collections");
    }

    @Test
    void customerCanAddProductAndReadPriceSnapshot() throws Exception {
        var productId = insertProduct("obsidian-relay", "Obsidian Relay", new BigDecimal("1290000.00"), "VND", "ACTIVE");
        var token = register("buyer@example.com", "password-123");

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + productId + "\",\"quantity\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].productId").value(productId.toString()))
                .andExpect(jsonPath("$.items[0].name").value("Obsidian Relay"))
                .andExpect(jsonPath("$.items[0].unitPrice").value(1290000.00))
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.items[0].lineTotal").value(2580000.00))
                .andExpect(jsonPath("$.totalQuantity").value(2))
                .andExpect(jsonPath("$.totals[0].currency").value("VND"));

        mockMvc.perform(get("/api/v1/cart")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].quantity").value(2));
    }

    @Test
    void eachJwtSubjectOwnsAnIndependentCart() throws Exception {
        var productId = insertProduct("silver-echo", "Silver Echo", new BigDecimal("450000.00"), "VND", "ACTIVE");
        var alice = register("alice@example.com", "password-123");
        var bob = register("bob@example.com", "password-123");

        add(alice, productId, 2);

        // Bob không hề thấy cart của Alice vì endpoint không nhận ownerId từ client.
        mockMvc.perform(get("/api/v1/cart")
                        .header("Authorization", "Bearer " + bob))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cartId").doesNotExist())
                .andExpect(jsonPath("$.items.length()").value(0));

        add(bob, productId, 1);

        mockMvc.perform(get("/api/v1/cart")
                        .header("Authorization", "Bearer " + alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].quantity").value(2));

        mockMvc.perform(get("/api/v1/cart")
                        .header("Authorization", "Bearer " + bob))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].quantity").value(1));

        var owners = jdbc.queryForObject("select count(distinct owner_id) from carts where status = 'ACTIVE'", Integer.class);
        assertThat(owners).isEqualTo(2);
    }

    @Test
    void changingQuantityRefreshesCatalogPriceSnapshot() throws Exception {
        var productId = insertProduct("price-shift", "Price Shift", new BigDecimal("100.00"), "VND", "ACTIVE");
        var token = register("repricing@example.com", "password-123");
        add(token, productId, 1);

        jdbc.update("update products set price = ?, updated_at = ? where id = ?", new BigDecimal("125.00"), Timestamp.from(Instant.now()), productId);

        mockMvc.perform(put("/api/v1/cart/items/{productId}", productId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].unitPrice").value(125.00))
                .andExpect(jsonPath("$.items[0].quantity").value(3))
                .andExpect(jsonPath("$.items[0].lineTotal").value(375.00));
    }

    @Test
    void archivedProductCannotBeAddedToCart() throws Exception {
        var productId = insertProduct("archived-piece", "Archived Piece", new BigDecimal("10.00"), "VND", "ARCHIVED");
        var token = register("buyer2@example.com", "password-123");

        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + productId + "\",\"quantity\":1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CART_PRODUCT_UNAVAILABLE"));
    }

    @Test
    void removeAndClearOnlyMutateCurrentOwnersCart() throws Exception {
        var first = insertProduct("first-item", "First Item", new BigDecimal("10.00"), "VND", "ACTIVE");
        var second = insertProduct("second-item", "Second Item", new BigDecimal("20.00"), "VND", "ACTIVE");
        var token = register("cleanup@example.com", "password-123");

        add(token, first, 1);
        add(token, second, 1);

        mockMvc.perform(delete("/api/v1/cart/items/{productId}", first)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].productId").value(second.toString()));

        mockMvc.perform(delete("/api/v1/cart")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.totalQuantity").value(0));
    }

    @Test
    void cartRejectsMissingBearerTokenAndInvalidQuantity() throws Exception {
        var productId = insertProduct("guarded-item", "Guarded Item", new BigDecimal("5.00"), "VND", "ACTIVE");

        mockMvc.perform(get("/api/v1/cart"))
                .andExpect(status().isUnauthorized());

        var token = register("valid@example.com", "password-123");
        mockMvc.perform(post("/api/v1/cart/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + productId + "\",\"quantity\":0}"))
                .andExpect(status().isBadRequest());
    }

    private void add(String token, UUID productId, int quantity) throws Exception {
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
        var matcher = ACCESS_TOKEN.matcher(result.getResponse().getContentAsString());
        if (!matcher.find()) {
            throw new AssertionError("accessToken missing from register response");
        }
        return matcher.group(1);
    }

    private UUID insertProduct(String slug, String name, BigDecimal price, String currency, String status) {
        var id = UUID.randomUUID();
        var now = Instant.now();
        jdbc.update("""
                        insert into products(
                            id, slug, name, description, price, currency, status,
                            collection_id, limited_edition, edition_size, created_at, updated_at
                        ) values (?, ?, ?, ?, ?, ?, ?, null, false, null, ?, ?)
                        """,
                id, slug, name, "Integration test product", price, currency, status, Timestamp.from(now), Timestamp.from(now)
        );
        return id;
    }
}
