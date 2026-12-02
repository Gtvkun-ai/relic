package com.relic.catalog;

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

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm chứng vòng đời 2 chiều của sản phẩm admin (tạo -> sửa -> lưu trữ -> kích hoạt lại) và RBAC.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfiguration.class)
@ActiveProfiles("test")
class CatalogAdminIntegrationTest {

    private static final Pattern ACCESS_TOKEN = Pattern.compile("\\\"accessToken\\\":\\\"([^\\\"]+)\\\"");
    private static final Pattern ID_FIELD = Pattern.compile("\\\"id\\\":\\\"([^\\\"]+)\\\"");

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserAccountRepository accounts;
    @Autowired PasswordEncoder passwordEncoder;

    @BeforeEach
    void clean() {
        jdbc.update("delete from drops");
        jdbc.update("delete from certificates");
        jdbc.update("delete from inventory_items");
        jdbc.update("delete from products");
        jdbc.update("delete from product_collections");
        jdbc.update("delete from user_account_roles");
        jdbc.update("delete from user_accounts");

        var now = Timestamp.from(Instant.now());
        jdbc.update("""
                insert into product_collections (id, slug, name, description, active, created_at, updated_at)
                values (?, 'print-editions', 'Print Editions', 'Limited prints', true, ?, ?)
                """, UUID.randomUUID(), now, now);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from drops");
        jdbc.update("delete from certificates");
        jdbc.update("delete from inventory_items");
        jdbc.update("delete from products");
        jdbc.update("delete from product_collections");
        jdbc.update("delete from user_account_roles");
        jdbc.update("delete from user_accounts");
    }

    @Test
    void merchantCanCreateUpdateArchiveAndReactivateProductWhileCustomerIsForbidden() throws Exception {
        var customerToken = createToken("customer@relic.vn", UserRole.CUSTOMER);
        var merchantToken = createToken("merchant@relic.vn", UserRole.MERCHANT);

        mockMvc.perform(get("/api/v1/admin/products")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        var createdBody = mockMvc.perform(post("/api/v1/admin/products")
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "slug": "vault-statue-01",
                                  "name": "Vault Statue 01",
                                  "description": "Original edition description",
                                  "price": 1500000,
                                  "collectionSlug": "print-editions",
                                  "editionSize": 25
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.price").value(1500000))
                .andExpect(jsonPath("$.description").value("Original edition description"))
                .andReturn().getResponse().getContentAsString();

        var productId = extract(ID_FIELD, createdBody);

        // Sửa thông tin sản phẩm
        mockMvc.perform(put("/api/v1/admin/products/{id}", productId)
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Vault Statue 01 Deluxe",
                                  "description": "Updated archival description",
                                  "price": 1850000
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Vault Statue 01 Deluxe"))
                .andExpect(jsonPath("$.description").value("Updated archival description"))
                .andExpect(jsonPath("$.price").value(1850000));

        // Lưu trữ -> ARCHIVED
        mockMvc.perform(delete("/api/v1/admin/products/{id}", productId)
                        .header("Authorization", "Bearer " + merchantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"));

        // Kích hoạt lại -> ACTIVE (vòng đời 2 chiều)
        mockMvc.perform(post("/api/v1/admin/products/{id}/activate", productId)
                        .header("Authorization", "Bearer " + merchantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    private String createToken(String email, UserRole extraRole) throws Exception {
        var user = UserAccount.register(email, passwordEncoder.encode("secret-pass-123"));
        if (extraRole != UserRole.CUSTOMER) {
            user.grantRole(extraRole);
        }
        accounts.saveAndFlush(user);
        var res = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"secret-pass-123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return extract(ACCESS_TOKEN, res.getResponse().getContentAsString());
    }

    private static String extract(Pattern pattern, String body) {
        var matcher = pattern.matcher(body);
        if (!matcher.find()) throw new AssertionError("Missing pattern in: " + body);
        return matcher.group(1);
    }
}
