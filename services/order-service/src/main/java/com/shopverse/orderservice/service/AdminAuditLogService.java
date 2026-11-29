package com.shopverse.orderservice.service;

import com.shopverse.orderservice.dto.AdminAuditLogResponse;
import com.shopverse.orderservice.dto.PagedResponse;
import com.shopverse.orderservice.entity.AdminAuditLog;
import com.shopverse.orderservice.repository.AdminAuditLogRepository;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
public class AdminAuditLogService {

    private final AdminAuditLogRepository repository;

    public AdminAuditLogService(AdminAuditLogRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void record(
            String actionType,
            String domain,
            String resourceType,
            String resourceId,
            String beforeState,
            String afterState,
            String reason) {
        ActorInfo actor = resolveActor();
        String correlationId = MDC.get("correlationId");
        AdminAuditLog entry = AdminAuditLog.create(
                actor.userId(),
                actor.email(),
                actionType,
                domain,
                resourceType,
                resourceId,
                beforeState,
                afterState,
                reason,
                correlationId
        );
        repository.save(entry);
    }

    @Transactional(readOnly = true)
    public PagedResponse<AdminAuditLogResponse> searchLogs(
            String domain,
            String actionType,
            String actorEmail,
            String q,
            LocalDateTime from,
            LocalDateTime to,
            int page,
            int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt", "id"));

        Specification<AdminAuditLog> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (domain != null && !domain.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("domain")), domain.trim().toUpperCase()));
            }
            if (actionType != null && !actionType.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("actionType")), actionType.trim().toUpperCase()));
            }
            if (actorEmail != null && !actorEmail.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("actorEmail")), "%" + actorEmail.trim().toLowerCase() + "%"));
            }
            if (q != null && !q.isBlank()) {
                String pattern = "%" + q.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("actionType")), pattern),
                        cb.like(cb.lower(root.get("actorEmail")), pattern),
                        cb.like(cb.lower(root.get("resourceId")), pattern),
                        cb.like(cb.lower(root.get("reason")), pattern)
                ));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<AdminAuditLogResponse> result = repository.findAll(spec, pageable).map(AdminAuditLogResponse::fromEntity);
        return PagedResponse.fromPage(result);
    }

    private ActorInfo resolveActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            Jwt jwt = jwtAuth.getToken();
            Long userId = parseLongSafe(jwt.getSubject());
            String email = jwt.getClaimAsString("email");
            return new ActorInfo(userId, email != null ? email : jwt.getSubject());
        }
        if (auth != null && auth.getPrincipal() instanceof Jwt jwt) {
            Long userId = parseLongSafe(jwt.getSubject());
            String email = jwt.getClaimAsString("email");
            return new ActorInfo(userId, email != null ? email : jwt.getSubject());
        }
        if (auth != null && auth.getName() != null) {
            return new ActorInfo(0L, auth.getName());
        }
        return new ActorInfo(0L, "system@shopverse.com");
    }

    private Long parseLongSafe(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0L;
        }
        try {
            return Long.valueOf(raw);
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    private record ActorInfo(Long userId, String email) {
    }
}
