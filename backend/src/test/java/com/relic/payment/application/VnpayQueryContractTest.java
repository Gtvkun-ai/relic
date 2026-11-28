package com.relic.payment.application;

import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class VnpayQueryContractTest {
    private final VnpaySigner signer = new VnpaySigner();
    private static final String SECRET = "test-only-key", MERCHANT="TEST0001", REF="ref0123";
    private Map<String,String> result(String status) {
        var result = new HashMap<>(Map.ofEntries(Map.entry("vnp_ResponseId","abc"),Map.entry("vnp_Command","querydr"),Map.entry("vnp_ResponseCode","00"),Map.entry("vnp_Message","OK"),Map.entry("vnp_TmnCode",MERCHANT),Map.entry("vnp_TxnRef",REF),Map.entry("vnp_Amount","12500"),Map.entry("vnp_TransactionType","01"),Map.entry("vnp_TransactionStatus",status),Map.entry("vnp_TransactionNo","123")));
        sign(result); return result;
    }
    private void sign(Map<String,String> result) {
        // Độc lập với thứ tự fields trong implementation.
        var data=String.join("|", result.get("vnp_ResponseId"), result.get("vnp_Command"), result.get("vnp_ResponseCode"), result.get("vnp_Message"), result.get("vnp_TmnCode"), result.get("vnp_TxnRef"), result.get("vnp_Amount"), "", "", result.get("vnp_TransactionNo"), result.get("vnp_TransactionType"), result.get("vnp_TransactionStatus"), "", "", "");
        result.put("vnp_SecureHash",signer.signRaw(data,SECRET));
    }
    private VnpayQueryContract.Decision decision(Map<String,String> result, boolean expired) { return VnpayQueryContract.decide(result,MERCHANT,REF,125,expired,SECRET,signer); }
    @Test void querySignsExactVietnamDateAndFieldOrder() {
        var created=Instant.parse("2026-11-27T17:00:00Z"); var now=created.plusSeconds(901);
        var req=VnpayQueryContract.request(MERCHANT,REF,created,now,"127.0.0.1",SECRET,signer);
        assertThat(req.get("vnp_TransactionDate")).isEqualTo("20261128000000");
        assertThat(req.get("vnp_SecureHash")).isEqualTo(signer.signRaw(req.get("vnp_RequestId")+"|2.1.0|querydr|TEST0001|ref0123|20261128000000|20261128001501|127.0.0.1|RELIC query ref0123",SECRET));
    }
    @Test void signedMatchingSuccessOnly() { assertThat(decision(result("00"),true)).isEqualTo(VnpayQueryContract.Decision.SUCCESS); }
    @Test void onlyExpiredFinalFailureCanRelease() {
        assertThat(decision(result("02"),false)).isEqualTo(VnpayQueryContract.Decision.REVIEW);
        assertThat(decision(result("02"),true)).isEqualTo(VnpayQueryContract.Decision.FAILED);
    }
    @Test void unknownReversalAndNotFoundNeverRelease() {
        for (String status: List.of("01","04","07","09")) assertThat(decision(result(status),true)).isEqualTo(VnpayQueryContract.Decision.REVIEW);
        var r=result("02"); r.put("vnp_ResponseCode","91"); sign(r);
        assertThat(decision(r,true)).isEqualTo(VnpayQueryContract.Decision.REVIEW);
    }
    @Test void wrongHashAmountMerchantReferenceOrRefundRejected() {
        for (var field: Map.of("vnp_Amount","12400","vnp_TmnCode","OTHER000","vnp_TxnRef","other-ref","vnp_TransactionType","02").entrySet()) {
            var r=result("00"); r.put(field.getKey(),field.getValue());
            assertThat(decision(r,true)).isEqualTo(VnpayQueryContract.Decision.REVIEW);
            sign(r); assertThat(decision(r,true)).isEqualTo(VnpayQueryContract.Decision.REVIEW);
        }
    }
}
