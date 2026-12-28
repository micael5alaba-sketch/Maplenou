package com.maplenou.backend.fees;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface FeeSettingsRepository extends JpaRepository<FeeSettings, UUID> {

    Optional<FeeSettings> findFirstByOrderByVersionDesc();

    Page<FeeSettings> findAllByOrderByVersionDesc(Pageable pageable);
}
