package com.condor.nexussoft.timeclock.hr.infrastructure.persistence;

import com.condor.nexussoft.timeclock.hr.domain.PagedResult;
import com.condor.nexussoft.timeclock.hr.domain.VacationRequest;
import com.condor.nexussoft.timeclock.hr.domain.VacationStatus;
import com.condor.nexussoft.timeclock.hr.domain.port.out.VacationRequestRepositoryPort;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class VacationRequestPersistenceAdapter implements VacationRequestRepositoryPort {

    private static final List<VacationStatus> ACTIVE = List.of(VacationStatus.PENDING, VacationStatus.APPROVED);

    private final VacationRequestJpaRepository repository;
    private final EmployeeDirectoryQuery directory;

    @PersistenceContext
    private EntityManager em;

    public VacationRequestPersistenceAdapter(VacationRequestJpaRepository repository, EmployeeDirectoryQuery directory) {
        this.repository = repository;
        this.directory = directory;
    }

    @Override
    public boolean isTenantUser(UUID tenantId, UUID userId) {
        return directory.belongsTo(tenantId, userId);
    }

    @Override
    public PagedResult<VacationRequest> search(UUID tenantId, VacationStatus status, boolean cancellationPending,
                                               String search, UUID scope, int page, int size) {
        Map<String, Object> params = new HashMap<>();
        StringBuilder where = new StringBuilder(" where v.tenant_id = :tenant");
        params.put("tenant", tenantId);
        if (status != null) {
            where.append(" and v.status = :status");
            params.put("status", status.name());
        }
        if (cancellationPending) {
            where.append(" and v.cancel_request_status = :cancel");
            params.put("cancel", VacationRequest.CancellationStatus.PENDING.name());
        }
        if (scope != null) {
            where.append(DepartmentScopeQuery.condition("v.user_id"));
            params.put("scope", scope);
        }
        Query count = em.createNativeQuery("select count(*) from vacation_requests v" + where);
        params.forEach(count::setParameter);
        long total = ((Number) count.getSingleResult()).longValue();

        Query q = em.createNativeQuery("select v.* from vacation_requests v" + where + " order by v.created_at desc",
                VacationRequestJpaEntity.class);
        params.forEach(q::setParameter);
        q.setFirstResult(page * size);
        q.setMaxResults(size);
        @SuppressWarnings("unchecked")
        List<VacationRequestJpaEntity> rows = q.getResultList();
        return new PagedResult<>(rows.stream().map(VacationRequestPersistenceAdapter::toDomain).toList(), total, page, size);
    }

    @Override
    public List<VacationRequest> findByUser(UUID tenantId, UUID userId) {
        return repository.findByTenantIdAndUserIdOrderByStartDateDesc(tenantId, userId).stream()
                .map(VacationRequestPersistenceAdapter::toDomain).toList();
    }

    @Override
    public Optional<VacationRequest> find(UUID tenantId, UUID id) {
        return repository.findById(id)
                .filter(e -> e.getTenantId().equals(tenantId))
                .map(VacationRequestPersistenceAdapter::toDomain);
    }

    @Override
    public VacationRequest save(VacationRequest r) {
        VacationRequestJpaEntity e = repository.findById(r.id()).orElseGet(VacationRequestJpaEntity::new);
        e.setId(r.id());
        e.setTenantId(r.tenantId());
        e.setUserId(r.userId());
        e.setStartDate(r.startDate());
        e.setEndDate(r.endDate());
        e.setDays(r.days());
        e.setReason(r.reason());
        e.setStatus(r.status());
        e.setResolutionNote(r.resolutionNote());
        e.setResolvedBy(r.resolvedBy());
        e.setResolvedAt(r.resolvedAt());
        e.setCancelRequestStatus(r.cancelRequestStatus());
        e.setCancelRequestReason(r.cancelRequestReason());
        e.setCancelRequestedAt(r.cancelRequestedAt());
        e.setCancelResolvedBy(r.cancelResolvedBy());
        e.setCancelResolvedAt(r.cancelResolvedAt());
        e.setCancelResolutionNote(r.cancelResolutionNote());
        if (e.getCreatedAt() == null) {
            e.setCreatedAt(r.createdAt());
        }
        return toDomain(repository.save(e));
    }

    @Override
    public boolean overlaps(UUID tenantId, UUID userId, LocalDate start, LocalDate end) {
        return repository.overlaps(tenantId, userId, start, end, ACTIVE);
    }

    static VacationRequest toDomain(VacationRequestJpaEntity e) {
        return new VacationRequest(e.getId(), e.getTenantId(), e.getUserId(), e.getStartDate(), e.getEndDate(),
                e.getDays(), e.getReason(), e.getStatus(), e.getResolutionNote(), e.getResolvedBy(),
                e.getResolvedAt(), e.getCancelRequestStatus(), e.getCancelRequestReason(), e.getCancelRequestedAt(),
                e.getCancelResolvedBy(), e.getCancelResolvedAt(), e.getCancelResolutionNote(), e.getCreatedAt());
    }
}
