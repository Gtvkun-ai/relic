package com.relic.identity;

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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * V3 end-to-end identity test: HTTP -> Security -> Identity -> JPA -> PostgreSQL thật.
 * Không mock repository, password encoder hay JWT decoder.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfiguration.class)
@ActiveProfiles("test")
class IdentityPostgresIntegrationTest {

    private static final Pattern ACCESS_TOKEN = Pattern.compile("\\\"accessToken\\\":\\\"([^\\\"]+)\\\"");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void cleanIdentity() {
        accounts.deleteAllInBatch();
    }

    @Test
    void registerIssuesJwtAndBearerTokenCanReadMe() throws Exception {
        var token = register("Owner@Example.com", "correct-horse-42");

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("owner@example.com"))
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"));

        var stored = accounts.findByEmail("owner@example.com").orElseThrow();
        assertThat(stored.getPasswordHash()).startsWith("{");
        assertThat(stored.getPasswordHash()).doesNotContain("correct-horse-42");
    }

    @Test
    void duplicateEmailIsCaseInsensitiveConflict() throws Exception {
        register("same@example.com", "password-123");

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"SAME@example.com","password":"password-456"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Email is already registered"));
    }

    @Test
    void wrongPasswordDoesNotRevealWhetherAccountExists() throws Exception {
        register("known@example.com", "password-123");

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"known@example.com","password":"totally-wrong"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void customerIsForbiddenFromAdminServiceButAdminTokenPassesRbac() throws Exception {
        var customerToken = register("customer@example.com", "password-123");

        mockMvc.perform(get("/api/v1/admin/identity/users")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        var admin = UserAccount.register("admin@example.com", passwordEncoder.encode("admin-pass-123"));
        admin.grantRole(UserRole.ADMIN);
        accounts.saveAndFlush(admin);

        var adminToken = login("admin@example.com", "admin-pass-123");
        mockMvc.perform(get("/api/v1/admin/identity/users")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2));
    }

    @Test
    void protectedEndpointRejectsMissingBearerToken() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminCanRevokeMerchantPreservingCustomerAndCannotRevokeAdminSelf() throws Exception {
        register("seller@example.com", "password-123");
        var seller = accounts.findByEmail("seller@example.com").orElseThrow();

        var admin = UserAccount.register("admin@example.com", passwordEncoder.encode("admin-pass-123"));
        admin.grantRole(UserRole.ADMIN);
        admin.grantRole(UserRole.MERCHANT);
        accounts.saveAndFlush(admin);
        var adminToken = login("admin@example.com", "admin-pass-123");

        // Cấp MERCHANT cho seller
        mockMvc.perform(post("/api/v1/admin/identity/users/{id}/merchant", seller.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles").value(org.hamcrest.Matchers.containsInAnyOrder("CUSTOMER", "MERCHANT")));

        // Gỡ MERCHANT -> giữ nguyên CUSTOMER
        mockMvc.perform(delete("/api/v1/admin/identity/users/{id}/merchant", seller.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles").value(org.hamcrest.Matchers.contains("CUSTOMER")));

        // Chặn tự gỡ quyền trên tài khoản ADMIN
        mockMvc.perform(delete("/api/v1/admin/identity/users/{id}/merchant", admin.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());
    }

    @Test
    void adminCanSuspendAndReactivateUserAndSuspendedUserCannotLogin() throws Exception {
        register("violator@example.com", "password-123");
        var violator = accounts.findByEmail("violator@example.com").orElseThrow();

        var admin = UserAccount.register("admin@example.com", passwordEncoder.encode("admin-pass-123"));
        admin.grantRole(UserRole.ADMIN);
        accounts.saveAndFlush(admin);
        var adminToken = login("admin@example.com", "admin-pass-123");

        // Khóa tài khoản -> SUSPENDED
        mockMvc.perform(post("/api/v1/admin/identity/users/{id}/status", violator.getId())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        // Đăng nhập bị chặn khi đang SUSPENDED
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"violator@example.com\",\"password\":\"password-123\"}"))
                .andExpect(status().isUnauthorized());

        // Mở khóa -> ACTIVE -> đăng nhập lại thành công
        mockMvc.perform(post("/api/v1/admin/identity/users/{id}/status", violator.getId())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"violator@example.com\",\"password\":\"password-123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.account.status").value("ACTIVE"));

        // Admin không được tự khóa chính mình
        mockMvc.perform(post("/api/v1/admin/identity/users/{id}/status", admin.getId())
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void adminUserListSupportsEmailRoleStatusFiltersAndPagination() throws Exception {
        register("alice@relic.vn", "password-123");
        register("bob@relic.vn", "password-123");
        register("charlie@other.com", "password-123");

        var bob = accounts.findByEmail("bob@relic.vn").orElseThrow();
        bob.grantRole(UserRole.MERCHANT);
        accounts.saveAndFlush(bob);

        var charlie = accounts.findByEmail("charlie@other.com").orElseThrow();
        charlie.suspend();
        accounts.saveAndFlush(charlie);

        var admin = UserAccount.register("admin@relic.vn", passwordEncoder.encode("admin-pass-123"));
        admin.grantRole(UserRole.ADMIN);
        accounts.saveAndFlush(admin);
        var adminToken = login("admin@relic.vn", "admin-pass-123");

        mockMvc.perform(get("/api/v1/admin/identity/users")
                        .param("email", "relic.vn")
                        .param("page", "0")
                        .param("size", "2")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items.length()").value(2));

        mockMvc.perform(get("/api/v1/admin/identity/users")
                        .param("role", "MERCHANT")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].email").value("bob@relic.vn"));

        mockMvc.perform(get("/api/v1/admin/identity/users")
                        .param("status", "SUSPENDED")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].email").value("charlie@other.com"));
    }

    private String register(String email, String password) throws Exception {
        var result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return extractAccessToken(result.getResponse().getContentAsString());
    }

    private String login(String email, String password) throws Exception {
        var result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return extractAccessToken(result.getResponse().getContentAsString());
    }

    private static String extractAccessToken(String body) {
        var matcher = ACCESS_TOKEN.matcher(body);
        if (!matcher.find()) {
            throw new AssertionError("accessToken missing from response: " + body);
        }
        return matcher.group(1);
    }
}
