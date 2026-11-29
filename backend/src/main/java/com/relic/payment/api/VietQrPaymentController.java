package com.relic.payment.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Exposes only the public bank receiver details needed to render a VietQR checkout code. */
@RestController
@RequestMapping("/api/v1/payments/vietqr")
public class VietQrPaymentController {

    private final String bankBin;
    private final String accountNumber;
    private final String accountName;

    public VietQrPaymentController(
            @Value("${relic.payment.vietqr.bank-bin:}") String bankBin,
            @Value("${relic.payment.vietqr.account-number:}") String accountNumber,
            @Value("${relic.payment.vietqr.account-name:}") String accountName
    ) {
        this.bankBin = bankBin;
        this.accountNumber = accountNumber;
        this.accountName = accountName;
    }

    @GetMapping("/config")
    public VietQrConfig config() {
        boolean configured = bankBin.matches("\\d{6}")
                && !accountNumber.isBlank()
                && !accountName.isBlank();
        return new VietQrConfig(configured, bankBin, accountNumber, accountName);
    }

    public record VietQrConfig(boolean configured, String bankBin, String accountNumber, String accountName) { }
}
