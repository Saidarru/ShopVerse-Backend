package com.shopverse.aiservice.repository;

import com.shopverse.aiservice.model.OperationalReport;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface OperationalReportRepository extends JpaRepository<OperationalReport, UUID> {

    Optional<OperationalReport> findByReportDateAndReportTimezone(LocalDate reportDate, String reportTimezone);

    Optional<OperationalReport> findFirstByOrderByReportDateDescGeneratedAtDesc();

    Page<OperationalReport> findAllByOrderByReportDateDescGeneratedAtDesc(Pageable pageable);
}
