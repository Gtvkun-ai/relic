package com.relic.payment.infrastructure;

import com.relic.payment.domain.VnpayPayment;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
import java.util.UUID;

public interface VnpayPaymentRepository extends JpaRepository<VnpayPayment, UUID> {
    Optional<VnpayPayment> findByOrderIdAndOwnerId(UUID orderId, UUID ownerId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from VnpayPayment p where p.txnRef = :txnRef")
    Optional<VnpayPayment> findLockedByTxnRef(@Param("txnRef") String txnRef);
}
