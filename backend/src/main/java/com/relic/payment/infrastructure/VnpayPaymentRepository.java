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
    Optional<VnpayPayment> findByOrderId(UUID orderId);
    Optional<VnpayPayment> findByOrderIdAndOwnerId(UUID orderId, UUID ownerId);
    java.util.List<VnpayPayment> findByStatusOrderByCreatedAtAscIdAsc(VnpayPayment.Status status, org.springframework.data.domain.Pageable page);
    Optional<VnpayPayment> findByTxnRefAndOwnerId(String txnRef, UUID ownerId);
    // Giới hạn batch và không chọn lại giao dịch đang chờ lần truy vấn tiếp theo.
    @Query("select p from VnpayPayment p where p.status = :status and p.createdAt <= :before and (p.nextCheckAt is null or p.nextCheckAt <= :now) order by p.createdAt, p.id")
    java.util.List<VnpayPayment> due(@Param("status") VnpayPayment.Status status, @Param("before") java.time.Instant before, @Param("now") java.time.Instant now, org.springframework.data.domain.Pageable page);
    @org.springframework.data.jpa.repository.Modifying
    @Query("update VnpayPayment p set p.nextCheckAt = :next where p.txnRef = :ref and p.status = :status and (p.nextCheckAt is null or p.nextCheckAt <= :now)")
    int claim(@Param("ref") String ref, @Param("status") VnpayPayment.Status status, @Param("now") java.time.Instant now, @Param("next") java.time.Instant next);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from VnpayPayment p where p.txnRef = :txnRef")
    Optional<VnpayPayment> findLockedByTxnRef(@Param("txnRef") String txnRef);
}
