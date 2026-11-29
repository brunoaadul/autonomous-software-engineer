package com.ase.infrastructure;

import com.ase.domain.Account;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    Optional<Account> findByEmail(String email);

    boolean existsByEmail(String email);

    long countByEnabledTrue();

    List<Account> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
