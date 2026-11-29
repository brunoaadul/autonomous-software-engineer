package com.ase.infrastructure;

import com.ase.domain.ApiSession;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface ApiSessionRepository extends JpaRepository<ApiSession, String> {

    @EntityGraph(attributePaths = "account")
    Optional<ApiSession> findByTokenHashAndExpiresAtAfter(String tokenHash, Instant now);

    void deleteAllByAccount_Id(UUID accountId);
}
