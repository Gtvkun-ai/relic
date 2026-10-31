package com.relic.payment;

import com.relic.payment.application.VnpaySigner;
import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class VnpaySignerTest {
    private final VnpaySigner signer = new VnpaySigner();
    private static final String SECRET = "sandbox-only-test-hash-secret";

    @Test void sortsAndFormEncodesExactlyOnce() {
        var data = Map.of("vnp_TxnRef", "123", "vnp_OrderInfo", "Thanh toan 1 + 2", "vnp_Amount", "10500");
        assertThat(signer.canonical(data)).isEqualTo(
                "vnp_Amount=10500&vnp_OrderInfo=Thanh+toan+1+%2B+2&vnp_TxnRef=123");
    }
    @Test void signsAndVerifiesWithoutIncludingHashField() {
        var data = new HashMap<>(Map.of("vnp_TxnRef", "123", "vnp_Amount", "10500"));
        data.put("vnp_SecureHash", signer.sign(data, SECRET));
        assertThat(signer.verify(data, SECRET)).isTrue();
        data.put("vnp_Amount", "10501");
        assertThat(signer.verify(data, SECRET)).isFalse();
    }
    @Test void rejectsWrongSecretMissingAndMalformedSignatures() {
        var data = new HashMap<>(Map.of("vnp_TxnRef", "123"));
        assertThat(signer.verify(data, SECRET)).isFalse();
        data.put("vnp_SecureHash", "malformed");
        assertThat(signer.verify(data, SECRET)).isFalse();
        data.put("vnp_SecureHash", signer.sign(data, SECRET));
        assertThat(signer.verify(data, "different-secret")).isFalse();
    }
}
