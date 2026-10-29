package com.relic.identity;

import com.relic.identity.application.GoogleIdTokenVerifier;
import com.relic.identity.application.GoogleIdTokenVerifier.VerifiedGoogleAccount;
import com.relic.identity.domain.UserAccount;
import com.relic.identity.infrastructure.GoogleIdentityRepository;
import com.relic.identity.infrastructure.UserAccountRepository;
import com.relic.testsupport.PostgresTestcontainersConfiguration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Google token verification is mocked; real HTTP Security/JWT/JPA/Flyway/PostgreSQL is exercised. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfiguration.class)
@ActiveProfiles("test")
class GoogleIdentityPostgresIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired UserAccountRepository accounts;
    @Autowired GoogleIdentityRepository googleIdentities;
    @Autowired JsonMapper objectMapper;
    @MockitoBean GoogleIdTokenVerifier verifier;

    @BeforeEach
    void clean() {
        googleIdentities.deleteAllInBatch();
        accounts.deleteAllInBatch();
    }

    @Test
    void createsGoogleOnlyCustomerAndReusesSameAccount() throws Exception {
        when(verifier.verify("credential-a"))
                .thenReturn(new VerifiedGoogleAccount("sub-a", "Collector@GMAIL.com"));

        JsonNode first = googleLogin("credential-a");
        JsonNode second = googleLogin("credential-a");
        assertThat(first.at("/account/id").asText()).isEqualTo(second.at("/account/id").asText());
        assertThat(first.at("/account/roles/0").asText()).isEqualTo("CUSTOMER");
        assertThat(first.at("/account/email").asText()).isEqualTo("collector@gmail.com");
        assertThat(googleIdentities.count()).isEqualTo(1L);
        assertThat(accounts.count()).isEqualTo(1L);
        assertThat(accounts.findByEmail("collector@gmail.com").orElseThrow().getPasswordHash()).isNull();

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + first.get("accessToken").asText()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("collector@gmail.com"));

        // A Google-only account must not accept a local password.
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"collector@gmail.com","password":"password-123"}
                                """))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void existingLocalEmailMustBeExplicitlyLinkedWhileLoggedIn() throws Exception {
        when(verifier.verify("credential-b"))
                .thenReturn(new VerifiedGoogleAccount("sub-b", "registered@gmail.com"));
        var register = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"registered@gmail.com","password":"password-123"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        var localAccount = objectMapper.readTree(register.getResponse().getContentAsString());
        String token = localAccount.get("accessToken").asText();

        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"credential-b\"}"))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/auth/google/link")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"credential-b\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/google/link")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"credential-b\"}"))
                .andExpect(status().isOk());

        JsonNode googleAccount = googleLogin("credential-b");
        assertThat(googleAccount.at("/account/id").asText())
                .isEqualTo(localAccount.at("/account/id").asText());
        assertThat(accounts.count()).isEqualTo(1L);
    }

    @Test
    void linkingDifferentEmailIsDenied() throws Exception {
        when(verifier.verify("credential-c"))
                .thenReturn(new VerifiedGoogleAccount("sub-c", "other@gmail.com"));
        var register = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"account@gmail.com","password":"password-123"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String token = objectMapper.readTree(register.getResponse().getContentAsString())
                .get("accessToken").asText();
        mockMvc.perform(post("/api/v1/auth/google/link")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"credential-c\"}"))
                .andExpect(status().isUnauthorized());
        assertThat(googleIdentities.count()).isZero();
    }

    @Test
    void disabledGoogleAccountCannotSignIn() throws Exception {
        when(verifier.verify("credential-d"))
                .thenReturn(new VerifiedGoogleAccount("sub-d", "disabled@gmail.com"));
        googleLogin("credential-d");
        UserAccount account = accounts.findByEmail("disabled@gmail.com").orElseThrow();
        account.disable();
        accounts.saveAndFlush(account);
        mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"credential-d\"}"))
                .andExpect(status().isUnauthorized());
    }

    private JsonNode googleLogin(String credential) throws Exception {
        var result = mockMvc.perform(post("/api/v1/auth/google")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"" + credential + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
