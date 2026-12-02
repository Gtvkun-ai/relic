package com.relic.catalog.infrastructure;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Lưu trữ file ảnh sản phẩm an toàn trên filesystem cấu hình qua RELIC_UPLOAD_DIR.
 *
 * <p>Kiểm tra Content-Type + magic bytes, giới hạn dung lượng (mặc định 5MB), đổi tên file sang UUID
 * và chống path traversal khi ghi lẫn xóa.</p>
 */
@Component
public class ProductImageStorage {

    public static final String PUBLIC_PREFIX = "/uploads/";

    private static final Map<String, String> ALLOWED_TYPES = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp"
    );

    private final Path uploadRoot;
    private final long maxFileSizeBytes;

    public ProductImageStorage(
            @Value("${relic.uploads.dir:uploads}") String uploadDir,
            @Value("${relic.uploads.max-file-size-bytes:5242880}") long maxFileSizeBytes
    ) {
        if (uploadDir == null || uploadDir.isBlank()) {
            throw new IllegalArgumentException("RELIC_UPLOAD_DIR must not be blank");
        }
        if (maxFileSizeBytes <= 0) {
            throw new IllegalArgumentException("maxFileSizeBytes must be > 0");
        }
        this.uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
        this.maxFileSizeBytes = maxFileSizeBytes;
    }

    public String store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("File ảnh không được để trống");
        }
        if (file.getSize() > maxFileSizeBytes) {
            long maxMb = Math.max(1, maxFileSizeBytes / (1024 * 1024));
            throw new IllegalArgumentException("Kích thước file vượt quá giới hạn " + maxMb + "MB");
        }
        String contentType = normalizeContentType(file.getContentType());
        String ext = ALLOWED_TYPES.get(contentType);
        if (ext == null) {
            throw new IllegalArgumentException("Chỉ chấp nhận ảnh định dạng JPEG, PNG hoặc WEBP");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException("Không thể đọc nội dung file tải lên", ex);
        }

        if (bytes.length == 0) {
            throw new IllegalArgumentException("File ảnh không được để trống");
        }
        if (bytes.length > maxFileSizeBytes) {
            long maxMb = Math.max(1, maxFileSizeBytes / (1024 * 1024));
            throw new IllegalArgumentException("Kích thước file vượt quá giới hạn " + maxMb + "MB");
        }
        if (!matchesMagicBytes(contentType, bytes)) {
            throw new IllegalArgumentException("Nội dung file không khớp định dạng ảnh hợp lệ (" + ext.toUpperCase(Locale.ROOT) + ")");
        }

        String safeFileName = UUID.randomUUID() + "." + ext;
        Path target = resolveSafe(safeFileName);
        try {
            Files.createDirectories(uploadRoot);
            Files.write(target, bytes);
        } catch (IOException ex) {
            throw new UncheckedIOException("Không thể lưu file ảnh lên đĩa", ex);
        }
        return PUBLIC_PREFIX + safeFileName;
    }

    public void deleteIfManaged(String imageUrl) {
        if (imageUrl == null || !imageUrl.startsWith(PUBLIC_PREFIX)) {
            return;
        }
        String fileName = imageUrl.substring(PUBLIC_PREFIX.length());
        if (fileName.isBlank() || fileName.contains("/") || fileName.contains("\\") || fileName.contains("..")) {
            return;
        }
        Path target = resolveSafe(fileName);
        try {
            Files.deleteIfExists(target);
        } catch (IOException ex) {
            throw new UncheckedIOException("Không thể xóa file ảnh khỏi đĩa", ex);
        }
    }

    public Path getUploadRoot() {
        return uploadRoot;
    }

    private Path resolveSafe(String fileName) {
        if (fileName == null || fileName.isBlank()
                || fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")) {
            throw new IllegalArgumentException("Tên file không hợp lệ");
        }
        Path target = uploadRoot.resolve(fileName).normalize();
        if (!target.startsWith(uploadRoot)) {
            throw new IllegalArgumentException("Đường dẫn file không hợp lệ");
        }
        return target;
    }

    private static String normalizeContentType(String raw) {
        if (raw == null) return "";
        int semi = raw.indexOf(';');
        String base = semi >= 0 ? raw.substring(0, semi) : raw;
        return base.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean matchesMagicBytes(String contentType, byte[] bytes) {
        return switch (contentType) {
            case "image/jpeg" -> bytes.length >= 3
                    && (bytes[0] & 0xFF) == 0xFF
                    && (bytes[1] & 0xFF) == 0xD8
                    && (bytes[2] & 0xFF) == 0xFF;
            case "image/png" -> bytes.length >= 8
                    && (bytes[0] & 0xFF) == 0x89
                    && bytes[1] == 0x50
                    && bytes[2] == 0x4E
                    && bytes[3] == 0x47
                    && bytes[4] == 0x0D
                    && bytes[5] == 0x0A
                    && bytes[6] == 0x1A
                    && bytes[7] == 0x0A;
            case "image/webp" -> bytes.length >= 12
                    && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                    && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
            default -> false;
        };
    }
}
