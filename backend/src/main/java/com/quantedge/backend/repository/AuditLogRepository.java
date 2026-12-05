package com.quantedge.backend.repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.quantedge.backend.entity.AuditLog;
import com.quantedge.backend.entity.User;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID>, JpaSpecificationExecutor<AuditLog> {

    /**
     * The caller's audit entries, newest first, filtered by whichever arguments are non-null.
     *
     * <p>Built as a criteria query that only adds the filters actually given. The previous JPQL
     * form, {@code (:from is null or a.createdAt >= :from)}, failed on PostgreSQL with "could not
     * determine data type of parameter": pgjdbc sends timestamp parameters with an unspecified
     * type, and a bare {@code ? is null} gives the server nothing to infer it from. H2 accepted it,
     * so only real Postgres showed the bug (see {@code AuditLogRepositoryIT}).
     */
    default Page<AuditLog> search(
            User user, String action, String entityType, Instant from, Instant to, Pageable pageable) {
        Specification<AuditLog> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("user"), user));
            if (action != null) {
                predicates.add(cb.equal(root.get("action"), action));
            }
            if (entityType != null) {
                predicates.add(cb.equal(root.get("entityType"), entityType));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.<Instant>get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.<Instant>get("createdAt"), to));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        Pageable newestFirst = PageRequest.of(
                pageable.getPageNumber(), pageable.getPageSize(), Sort.by(Sort.Direction.DESC, "createdAt"));
        return findAll(spec, newestFirst);
    }
}
