package com.relic.identity.infrastructure;

import com.relic.identity.domain.GoogleIdentity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface GoogleIdentityRepository extends JpaRepository<GoogleIdentity, String> {
    boolean existsByAccount_Id(UUID accountId);
}
