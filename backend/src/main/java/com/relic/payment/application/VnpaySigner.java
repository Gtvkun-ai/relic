package com.relic.payment.application;

import org.springframework.stereotype.Component;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.HexFormat;

/** VNPay v2.1.0: alphabetically sorted, URL-form-encoded key/value pairs, HMAC-SHA512. */
@Component
public class VnpaySigner {
    public String canonical(Map<String, String> params) {
        return new TreeMap<>(params).entrySet().stream()
                .filter(e -> e.getKey().startsWith("vnp_")
                        && !e.getKey().equals("vnp_SecureHash")
                        && !e.getKey().equals("vnp_SecureHashType")
                        && e.getValue() != null && !e.getValue().isBlank())
                .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                .collect(Collectors.joining("&"));
    }
    public String sign(Map<String, String> params, String secret) {
        return signRaw(canonical(params), secret);
    }
    // QueryDR dùng chuỗi phân tách bằng |, không dùng canonical URL của PAY/IPN.
    public String signRaw(String data, String secret) {
        if (secret == null || secret.isBlank()) throw new IllegalStateException("VNPAY_HASH_SECRET is not configured");
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Cannot calculate VNPay signature", e);
        }
    }
    public boolean verify(Map<String, String> params, String secret) {
        String supplied = params.get("vnp_SecureHash");
        if (supplied == null || !supplied.matches("[0-9a-fA-F]{128}") || secret == null || secret.isBlank()) return false;
        return MessageDigest.isEqual(sign(params, secret).getBytes(StandardCharsets.US_ASCII),
                supplied.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
    }
    public static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8); // URL-form encoding: spaces become '+'
    }
}
