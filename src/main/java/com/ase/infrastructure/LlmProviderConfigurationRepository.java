package com.ase.infrastructure;

import com.ase.domain.LlmProviderConfiguration;
import com.ase.domain.LlmProviderType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LlmProviderConfigurationRepository
        extends JpaRepository<LlmProviderConfiguration, LlmProviderType> {

    Optional<LlmProviderConfiguration> findByActiveTrueAndEnabledTrue();

    List<LlmProviderConfiguration> findAllByOrderByProviderAsc();
}
