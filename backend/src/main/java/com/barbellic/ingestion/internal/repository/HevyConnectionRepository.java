package com.barbellic.ingestion.internal.repository;

import com.barbellic.ingestion.internal.domain.ConnectionStatus;
import com.barbellic.ingestion.internal.domain.HevyConnection;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HevyConnectionRepository extends JpaRepository<HevyConnection, UUID> {
    Optional<HevyConnection> findByUserId(UUID userId);
    boolean existsByUserId(UUID userId);
    List<HevyConnection> findByConnectionStatus(ConnectionStatus connectionStatus);
}
