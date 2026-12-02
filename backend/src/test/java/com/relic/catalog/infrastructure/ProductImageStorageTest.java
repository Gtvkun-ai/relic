package com.relic.catalog.infrastructure;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductImageStorageTest {

    // Minimal valid signatures for JPEG, PNG, and WEBP
    private static final byte[] VALID_JPEG = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10};
    private static final byte[] VALID_PNG = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00};
    private static final byte[] VALID_WEBP = new byte[]{'R', 'I', 'F', 'F', 0x24, 0x00, 0x00, 0x00, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' '};

    @TempDir
    Path tempDir;

    @Test
    void storesValidJpegPngAndWebpWithUuidFilenamesAndDeletesSafely() {
        var storage = new ProductImageStorage(tempDir.toString(), 5 * 1024 * 1024L);

        var jpegUrl = storage.store(new MockMultipartFile("file", "../../evil.jpg", "image/jpeg", VALID_JPEG));
        var pngUrl = storage.store(new MockMultipartFile("file", "photo.png", "image/png", VALID_PNG));
        var webpUrl = storage.store(new MockMultipartFile("file", "render.webp", "image/webp", VALID_WEBP));

        assertThat(jpegUrl).matches("^/uploads/[0-9a-f\\-]{36}\\.jpg$");
        assertThat(pngUrl).matches("^/uploads/[0-9a-f\\-]{36}\\.png$");
        assertThat(webpUrl).matches("^/uploads/[0-9a-f\\-]{36}\\.webp$");

        Path jpegFile = tempDir.resolve(jpegUrl.substring("/uploads/".length()));
        assertThat(Files.exists(jpegFile)).isTrue();

        storage.deleteIfManaged(jpegUrl);
        assertThat(Files.exists(jpegFile)).isFalse();

        // Path traversal attempts on delete are ignored safely
        storage.deleteIfManaged("/uploads/../../outside.txt");
        storage.deleteIfManaged("https://example.com/external.jpg");
    }

    @Test
    void rejectsUnsupportedContentTypesSpoofedMagicBytesEmptyAndOversizedFiles() {
        var storage = new ProductImageStorage(tempDir.toString(), 1024L);

        assertThatThrownBy(() -> storage.store(new MockMultipartFile("file", "x.png", "image/png", new byte[0])))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("trống");

        assertThatThrownBy(() -> storage.store(new MockMultipartFile("file", "x.svg", "image/svg+xml", "<svg/>".getBytes())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("JPEG");

        assertThatThrownBy(() -> storage.store(new MockMultipartFile("file", "fake.png", "image/png", "not-a-png-file".getBytes())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("khớp định dạng");

        byte[] oversized = new byte[2048];
        System.arraycopy(VALID_PNG, 0, oversized, 0, VALID_PNG.length);
        assertThatThrownBy(() -> storage.store(new MockMultipartFile("file", "huge.png", "image/png", oversized)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("vượt quá giới hạn");
    }
}
