/** VNPay payment orchestration; uses only public Ordering/Identity contracts. */
@org.springframework.modulith.ApplicationModule(
        displayName = "Payment", allowedDependencies = {"ordering", "identity"})
package com.relic.payment;
