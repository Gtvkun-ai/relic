package com.relic.catalog;

import com.relic.identity.domain.UserAccount;
import com.relic.identity.domain.UserRole;
import com.relic.identity.infrastructure.UserAccountRepository;
import com.relic.inventory.InventoryOperations;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration test kiểm chứng nâng cấp Quản lý Sản phẩm RELIC:
 * - Flyway V18 (product_images) & V19 (product_attributes) + tương thích sản phẩm cũ không ảnh;
 * - Upload multipart ảnh thật, validate type/size/magic-bytes, serve công khai qua /uploads/**, đổi ảnh chính, xóa ảnh;
 * - Thuộc tính động (tạo/sửa kèm sản phẩm + CRUD riêng) hiển thị qua storefront;
 * - Đổi collection & editionSize (validate với tồn kho/reserved/đã bán) + CRUD collection.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfiguration.class)
@ActiveProfiles("test")
class CatalogProductProductionIntegrationTest {

    private static final Pattern ACCESS_TOKEN = Pattern.compile("\"accessToken\":\"([^\"]+)\"");
    private static final Pattern ID_FIELD = Pattern.compile("\"id\":\"([^\"]+)\"");
    private static final Pattern IMAGE_URL_FIELD = Pattern.compile("\"imageUrl\":\"([^\"]+)\"");

    // 1x1 transparent PNG bytes (valid PNG signature + IHDR/IDAT/IEND)
    private static final byte[] VALID_PNG = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
            0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, (byte) 0xC4, (byte) 0x89
    };
    private static final byte[] VALID_JPEG = new byte[]{
            (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 0x4A, 0x46, 0x49, 0x46
    };

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserAccountRepository accounts;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired InventoryOperations inventory;
    @Autowired CatalogProducts catalogProducts;

    @BeforeEach
    void clean() {
        jdbc.update("delete from order_items");
        jdbc.update("delete from orders");
        jdbc.update("delete from drops");
        jdbc.update("delete from certificates");
        jdbc.update("delete from inventory_items");
        jdbc.update("delete from product_images");
        jdbc.update("delete from product_attributes");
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
        jdbc.update("delete from order_items");
        jdbc.update("delete from orders");
        jdbc.update("delete from drops");
        jdbc.update("delete from certificates");
        jdbc.update("delete from inventory_items");
        jdbc.update("delete from product_images");
        jdbc.update("delete from product_attributes");
        jdbc.update("delete from products");
        jdbc.update("delete from product_collections");
        jdbc.update("delete from user_account_roles");
        jdbc.update("delete from user_accounts");
    }

    @Test
    void flywayV18AndV19ExistAndLegacyProductWithoutImagesStillRendersOnStorefront() throws Exception {
        var applied = jdbc.queryForList(
                "select version from flyway_schema_history where success = true", String.class
        );
        assertThat(applied).contains("18", "19");

        var merchantToken = createToken("merchant@relic.vn", UserRole.MERCHANT);
        mockMvc.perform(post("/api/v1/admin/products")
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "slug": "legacy-no-image-relic",
                                  "name": "Legacy Relic Without Image",
                                  "description": "Created without any images or attributes",
                                  "price": 500000,
                                  "collectionSlug": "print-editions",
                                  "editionSize": 10
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.primaryImageUrl").doesNotExist())
                .andExpect(jsonPath("$.images").isEmpty())
                .andExpect(jsonPath("$.attributes").isEmpty());

        mockMvc.perform(get("/api/v1/products/legacy-no-image-relic"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("legacy-no-image-relic"))
                .andExpect(jsonPath("$.images").isEmpty())
                .andExpect(jsonPath("$.attributes").isEmpty());
    }

    @Test
    void uploadValidateServeSetPrimaryAndDeleteProductImages() throws Exception {
        var customerToken = createToken("customer@relic.vn", UserRole.CUSTOMER);
        var merchantToken = createToken("merchant@relic.vn", UserRole.MERCHANT);

        var createdBody = mockMvc.perform(post("/api/v1/admin/products")
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "slug": "obsidian-bust-01",
                                  "name": "Obsidian Bust 01",
                                  "description": "Hand-cast dark resin sculpture",
                                  "price": 2400000,
                                  "collectionSlug": "print-editions",
                                  "editionSize": 30
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var productId = extract(ID_FIELD, createdBody);

        // Customer is forbidden from uploading
        mockMvc.perform(multipart("/api/v1/admin/products/{id}/images", productId)
                        .file(new MockMultipartFile("file", "a.png", "image/png", VALID_PNG))
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        // Reject invalid MIME type
        mockMvc.perform(multipart("/api/v1/admin/products/{id}/images", productId)
                        .file(new MockMultipartFile("file", "bad.svg", "image/svg+xml", "<svg/>".getBytes()))
                        .header("Authorization", "Bearer " + merchantToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_INVALID"));

        // Reject oversized file (> 5MB)
        byte[] over5Mb = new byte[5 * 1024 * 1024 + 64];
        System.arraycopy(VALID_PNG, 0, over5Mb, 0, VALID_PNG.length);
        mockMvc.perform(multipart("/api/v1/admin/products/{id}/images", productId)
                        .file(new MockMultipartFile("file", "huge.png", "image/png", over5Mb))
                        .header("Authorization", "Bearer " + merchantToken))
                .andExpect(status().isBadRequest());

        // Upload 1st image -> auto primary
        var img1Body = mockMvc.perform(multipart("/api/v1/admin/products/{id}/images", productId)
                        .file(new MockMultipartFile("file", "../../sneaky.png", "image/png", VALID_PNG))
                        .header("Authorization", "Bearer " + merchantToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.primary").value(true))
                .andReturn().getResponse().getContentAsString();
        var img1Id = extract(ID_FIELD, img1Body);
        var img1Url = extract(IMAGE_URL_FIELD, img1Body);
        assertThat(img1Url).startsWith("/uploads/").endsWith(".png").doesNotContain("sneaky");

        // Uploaded file is publicly served via /uploads/** without auth
        mockMvc.perform(get(img1Url))
                .andExpect(status().isOk())
                .andExpect(content().bytes(VALID_PNG));

        // Upload 2nd image (JPEG) -> non-primary initially
        var img2Body = mockMvc.perform(multipart("/api/v1/admin/products/{id}/images", productId)
                        .file(new MockMultipartFile("file", "side.jpg", "image/jpeg", VALID_JPEG))
                        .header("Authorization", "Bearer " + merchantToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.primary").value(false))
                .andReturn().getResponse().getContentAsString();
        var img2Id = extract(ID_FIELD, img2Body);
        var img2Url = extract(IMAGE_URL_FIELD, img2Body);

        // Set 2nd image as primary
        mockMvc.perform(put("/api/v1/admin/products/{id}/images/{imageId}/primary", productId, img2Id)
                        .header("Authorization", "Bearer " + merchantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.primary").value(true));

        // Storefront & CatalogProducts contract expose primaryImageUrl and gallery
        mockMvc.perform(get("/api/v1/products/obsidian-bust-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.primaryImageUrl").value(img2Url))
                .andExpect(jsonPath("$.images.length()").value(2))
                .andExpect(jsonPath("$.images[0].imageUrl").value(img2Url))
                .andExpect(jsonPath("$.images[0].primary").value(true));

        var sellable = catalogProducts.findSellableProduct(UUID.fromString(productId)).orElseThrow();
        assertThat(sellable.primaryImageUrl()).isEqualTo(img2Url);
        assertThat(catalogProducts.findProductImageUrls(UUID.fromString(productId)))
                .containsExactly(img2Url, img1Url);

        // Delete primary image (img2) -> deletes file and promotes img1 back to primary
        mockMvc.perform(delete("/api/v1/admin/products/{id}/images/{imageId}", productId, img2Id)
                        .header("Authorization", "Bearer " + merchantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(img1Id))
                .andExpect(jsonPath("$[0].primary").value(true));

        mockMvc.perform(get(img2Url))
                .andExpect(status().isNotFound());

        // Clean up img1 from disk
        mockMvc.perform(delete("/api/v1/admin/products/{id}/images/{imageId}", productId, img1Id)
                        .header("Authorization", "Bearer " + merchantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void attributesCollectionsAndEditionSizeValidationWorkEndToEnd() throws Exception {
        var merchantToken = createToken("merchant@relic.vn", UserRole.MERCHANT);

        // Create a new collection via admin endpoint
        var colBody = mockMvc.perform(post("/api/v1/admin/collections")
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "slug": "resin-statues",
                                  "name": "Resin Statues",
                                  "description": "Hand-painted collectible statues"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value("resin-statues"))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn().getResponse().getContentAsString();
        var colId = extract(ID_FIELD, colBody);

        // Update collection name
        mockMvc.perform(put("/api/v1/admin/collections/{id}", colId)
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Resin Statues Deluxe",
                                  "description": "Museum-grade resin editions",
                                  "active": true
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Resin Statues Deluxe"));

        // Create product with initial attributes
        var createdBody = mockMvc.perform(post("/api/v1/admin/products")
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "slug": "goliath-resin-01",
                                  "name": "Goliath Resin 01",
                                  "description": "1/6 scale sculpture",
                                  "price": 3500000,
                                  "collectionSlug": "print-editions",
                                  "editionSize": 20,
                                  "attributes": [
                                    {"key": "Chất liệu", "value": "Nhựa PVC & Resin", "sortOrder": 0},
                                    {"key": "Kích thước", "value": "30cm", "sortOrder": 1}
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.attributes.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        var productId = UUID.fromString(extract(ID_FIELD, createdBody));

        // Add & update & delete individual attribute endpoints
        var attrBody = mockMvc.perform(post("/api/v1/admin/products/{id}/attributes", productId)
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"key": "Nghệ sĩ", "value": "Studio RELIC"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value("Nghệ sĩ"))
                .andReturn().getResponse().getContentAsString();
        var attrId = extract(ID_FIELD, attrBody);

        mockMvc.perform(put("/api/v1/admin/products/{id}/attributes/{attrId}", productId, attrId)
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"key": "Nghệ sĩ", "value": "Studio RELIC Tokyo", "sortOrder": 2}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.value").value("Studio RELIC Tokyo"));

        // Storefront returns all 3 attributes
        mockMvc.perform(get("/api/v1/products/goliath-resin-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attributes.length()").value(3))
                .andExpect(jsonPath("$.attributes[0].key").value("Chất liệu"))
                .andExpect(jsonPath("$.attributes[2].value").value("Studio RELIC Tokyo"));

        // Delete 3rd attribute
        mockMvc.perform(delete("/api/v1/admin/products/{id}/attributes/{attrId}", productId, attrId)
                        .header("Authorization", "Bearer " + merchantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // Initialize inventory stock (onHand = 12) and reserve 4 units
        inventory.initializeStock(productId, 12);
        inventory.reserve(productId, 4);

        // Attempt to shrink editionSize below inventory onHand (12) -> rejected!
        mockMvc.perform(put("/api/v1/admin/products/{id}", productId)
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Goliath Resin 01",
                                  "description": "1/6 scale sculpture",
                                  "price": 3500000,
                                  "collectionSlug": "resin-statues",
                                  "editionSize": 10
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CATALOG_INVALID"));

        // Valid update: switch collection to resin-statues AND raise editionSize to 25
        mockMvc.perform(put("/api/v1/admin/products/{id}", productId)
                        .header("Authorization", "Bearer " + merchantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Goliath Resin 01 Updated",
                                  "description": "1/6 scale museum sculpture",
                                  "price": 3900000,
                                  "collectionSlug": "resin-statues",
                                  "editionSize": 25
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.collectionSlug").value("resin-statues"))
                .andExpect(jsonPath("$.editionSize").value(25));

        // Verify storefront reflects updated collection & editionSize
        mockMvc.perform(get("/api/v1/products/goliath-resin-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.collection.slug").value("resin-statues"))
                .andExpect(jsonPath("$.collection.name").value("Resin Statues Deluxe"))
                .andExpect(jsonPath("$.editionSize").value(25));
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
