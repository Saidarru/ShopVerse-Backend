package com.shopverse.aiservice.repository;

import com.shopverse.aiservice.model.ReportScheduleConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA Repository for managing singleton report schedule configuration.
 */
@Repository
public interface ReportScheduleConfigRepository extends JpaRepository<ReportScheduleConfig, Long> {
}
