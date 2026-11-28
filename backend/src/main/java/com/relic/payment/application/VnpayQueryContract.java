package com.relic.payment.application;

import java.util.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Hợp đồng QueryDR 2.1.0: ký thứ tự cố định, không dùng chuỗi URL của IPN. */
public final class VnpayQueryContract {
    private VnpayQueryContract() {}
    static final String[] REQUEST = {"vnp_RequestId","vnp_Version","vnp_Command","vnp_TmnCode","vnp_TxnRef","vnp_TransactionDate","vnp_CreateDate","vnp_IpAddr","vnp_OrderInfo"};
    static final String[] RESPONSE = {"vnp_ResponseId","vnp_Command","vnp_ResponseCode","vnp_Message","vnp_TmnCode","vnp_TxnRef","vnp_Amount","vnp_BankCode","vnp_PayDate","vnp_TransactionNo","vnp_TransactionType","vnp_TransactionStatus","vnp_OrderInfo","vnp_PromotionCode","vnp_PromotionAmount"};
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
    public enum Decision { SUCCESS, FAILED, REVIEW }
    public static String canonical(Map<String,String> fields, String[] names) {
        return String.join("|", Arrays.stream(names).map(k -> Objects.toString(fields.get(k), "")).toList());
    }
    public static Map<String,String> request(String merchant, String ref, Instant created, Instant now, String ip, String secret, VnpaySigner signer) {
        var fields = new LinkedHashMap<String,String>();
        String[] values = {UUID.randomUUID().toString().replace("-", ""),"2.1.0","querydr",merchant,ref,DATE.format(created),DATE.format(now),ip,"RELIC query " + ref};
        for (int i=0;i<REQUEST.length;i++) fields.put(REQUEST[i], values[i]);
        fields.put("vnp_SecureHash", signer.signRaw(canonical(fields, REQUEST), secret));
        return fields;
    }
    public static Decision decide(Map<String,String> data, String merchant, String ref, long amountVnd, boolean expired, String secret, VnpaySigner signer) {
        if (data == null || secret == null || secret.isBlank()) return Decision.REVIEW;
        String hash = Objects.toString(data.get("vnp_SecureHash"), "");
        if (!hash.matches("[0-9a-fA-F]{128}") || !MessageDigest.isEqual(hash.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII), signer.signRaw(canonical(data, RESPONSE), secret).getBytes(StandardCharsets.US_ASCII))) return Decision.REVIEW;
        if (!"querydr".equals(data.get("vnp_Command")) || !"00".equals(data.get("vnp_ResponseCode")) || !merchant.equals(data.get("vnp_TmnCode")) || !ref.equals(data.get("vnp_TxnRef")) || !"01".equals(data.get("vnp_TransactionType")) || !Long.toString(Math.multiplyExact(amountVnd, 100)).equals(data.get("vnp_Amount"))) return Decision.REVIEW;
        if ("00".equals(data.get("vnp_TransactionStatus")) && Objects.toString(data.get("vnp_TransactionNo"), "").matches("[0-9]{1,15}")) return Decision.SUCCESS;
        if (expired && "02".equals(data.get("vnp_TransactionStatus"))) return Decision.FAILED;
        // 91/01/04/07, lỗi mạng, chữ ký lạ: tuyệt đối không suy đoán chưa thu tiền.
        return Decision.REVIEW;
    }
}
