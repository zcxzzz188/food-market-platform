package com.zcx.service.merchant.impl;

import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.web.RequestIdContext;
import com.zcx.domain.entity.merchant.MerchantEntity;
import com.zcx.domain.entity.merchant.MerchantRegistrationHistoryEntity;
import com.zcx.domain.vo.merchant.MerchantCertificationViews;
import com.zcx.mapper.merchant.MerchantCertificationQueryMapper;
import com.zcx.mapper.merchant.MerchantRegistrationHistoryMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ScopeGuard;
import com.zcx.service.ServiceResult;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.merchant.MerchantRegistrationGovernanceService;
import com.zcx.service.notice.TodoService;
import java.time.LocalDateTime;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 平台管理员注册状态治理实现；所有状态、历史、审计和待办在同一事务内完成。 */
@Service
@Lazy
public class MerchantRegistrationGovernanceServiceImpl implements MerchantRegistrationGovernanceService {

    private final ScopeGuard scopeGuard;
    private final IdempotencyGuard idempotencyGuard;
    private final ExternalRefGenerator refGenerator;
    private final MerchantCertificationQueryMapper queryMapper;
    private final MerchantRegistrationHistoryMapper historyMapper;
    private final RequiredAuditService requiredAuditService;
    private final TodoService todoService;

    public MerchantRegistrationGovernanceServiceImpl(ScopeGuard scopeGuard,
                                                     IdempotencyGuard idempotencyGuard,
                                                     ExternalRefGenerator refGenerator,
                                                     MerchantCertificationQueryMapper queryMapper,
                                                     MerchantRegistrationHistoryMapper historyMapper,
                                                     RequiredAuditService requiredAuditService,
                                                     TodoService todoService) {
        this.scopeGuard = scopeGuard;
        this.idempotencyGuard = idempotencyGuard;
        this.refGenerator = refGenerator;
        this.queryMapper = queryMapper;
        this.historyMapper = historyMapper;
        this.requiredAuditService = requiredAuditService;
        this.todoService = todoService;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> markDuplicateIdentity(
            SecurityPrincipal principal, String merchantRef, Long expectedVersion,
            String reasonSummary, String idempotencyKey) {
        return transition(principal, merchantRef, expectedVersion, reasonSummary, idempotencyKey,
                "IDENTITY_OWNERSHIP_DISPUTED", "DUPLICATE_IDENTITY_DETECTED");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> markOwnershipDisputed(
            SecurityPrincipal principal, String merchantRef, Long expectedVersion,
            String reasonSummary, String idempotencyKey) {
        return transition(principal, merchantRef, expectedVersion, reasonSummary, idempotencyKey,
                "IDENTITY_OWNERSHIP_DISPUTED", "OWNERSHIP_DISPUTED");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> requireMerchantTypeReview(
            SecurityPrincipal principal, String merchantRef, Long expectedVersion,
            String reasonSummary, String idempotencyKey) {
        return transition(principal, merchantRef, expectedVersion, reasonSummary, idempotencyKey,
                "MERCHANT_TYPE_REVIEW_REQUIRED", "MERCHANT_TYPE_REVIEW_REQUIRED");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> completeRegistration(
            SecurityPrincipal principal, String merchantRef, Long expectedVersion,
            String reasonSummary, String idempotencyKey) {
        return transition(principal, merchantRef, expectedVersion, reasonSummary, idempotencyKey,
                "REGISTRATION_COMPLETED", "REGISTRATION_COMPLETED");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> markNotEstablished(
            SecurityPrincipal principal, String merchantRef, Long expectedVersion,
            String reasonSummary, String idempotencyKey) {
        return transition(principal, merchantRef, expectedVersion, reasonSummary, idempotencyKey,
                "NOT_ESTABLISHED", "REGISTRATION_NOT_ESTABLISHED");
    }

    private ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> transition(
            SecurityPrincipal principal, String merchantRef, Long expectedVersion,
            String reasonSummary, String idempotencyKey, String targetStatus, String reasonCode) {
        requireAdmin(principal);
        if (merchantRef == null || !merchantRef.matches("mer_[0-9a-f]{32}")
                || expectedVersion == null || reasonSummary == null || reasonSummary.isBlank()) {
            throw ApiExceptions.validation("注册治理请求无效。");
        }
        MerchantEntity merchant = queryMapper.selectMerchantByRefForUpdate(merchantRef);
        if (merchant == null) {
            throw ApiExceptions.notFound();
        }
        IdempotencyGuard.Decision decision = idempotencyGuard.begin(
                "merchant:registration-governance:" + merchantRef + ":" + targetStatus,
                idempotencyKey, new GovernanceSemantics(expectedVersion, reasonSummary, targetStatus));
        if (decision.replayed()) {
            return new ServiceResult<>(toRegistration(merchant), true);
        }
        if (!expectedVersion.equals(merchant.getVersion())) {
            throw ApiExceptions.concurrencyConflict();
        }
        if (targetStatus.equals(merchant.getRegistrationStatusCode())) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        String previous = merchant.getRegistrationStatusCode();
        LocalDateTime now = LocalDateTime.now();
        merchant.setRegistrationStatusCode(targetStatus);
        merchant.setRegistrationCompletedAt("REGISTRATION_COMPLETED".equals(targetStatus) ? now : null);
        merchant.setDisputeReasonCode(targetStatus.equals("IDENTITY_OWNERSHIP_DISPUTED") ? reasonCode : null);
        merchant.setUpdatedAt(now);
        merchant.setVersion(merchant.getVersion() + 1);
        if (queryMapper.updateMerchant(merchant, expectedVersion) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        MerchantRegistrationHistoryEntity history = new MerchantRegistrationHistoryEntity();
        history.setMerchantId(merchant.getId());
        history.setFromStatusCode(previous);
        history.setToStatusCode(targetStatus);
        history.setEventReasonCode(reasonCode);
        history.setReasonSummary(reasonSummary.trim());
        history.setActorAccountId(principal.accountId());
        history.setRequestId(RequestIdContext.current());
        history.setRequestFingerprint(decision.requestFingerprint());
        history.setOccurredAt(now);
        if (historyMapper.insert(history) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
        if ("IDENTITY_OWNERSHIP_DISPUTED".equals(targetStatus)
                || "MERCHANT_TYPE_REVIEW_REQUIRED".equals(targetStatus)) {
            Long admin = queryMapper.selectPlatformAdminAccountId(now);
            if (admin == null) {
                throw ApiExceptions.requiredTodoUnavailable();
            }
            todoService.createRequired(new TodoService.TodoCommand(admin, null, null,
                    "MERCHANT_REGISTRATION_GOVERNANCE:" + merchantRef + ":" + targetStatus,
                    "MERCHANT_REGISTRATION_GOVERNANCE", "注册治理待跟进", reasonSummary.trim(), null));
        }
        requiredAuditService.record(new AuditEvent(refGenerator.generate("evt"), "HUMAN",
                principal.accountId(), RoleCodes.PLATFORM_ADMIN, null, null,
                "MERCHANT_REGISTRATION_GOVERNED", "MERCHANT", merchantRef, "SUCCESS", reasonCode,
                reasonSummary.trim(), decision.scope(), decision.keyHash(), decision.requestFingerprint(),
                "MERCHANT", merchantRef, now));
        return new ServiceResult<>(toRegistration(merchant), false);
    }

    private ScopeGuard.RoleContext requireAdmin(SecurityPrincipal principal) {
        if (principal == null) {
            throw ApiExceptions.unauthenticated();
        }
        ScopeGuard.RoleContext role = scopeGuard.resolveApprovedRole(principal.accountId());
        if (!RoleCodes.PLATFORM_ADMIN.equals(role.roleCode())) {
            throw ApiExceptions.forbidden();
        }
        return role;
    }

    private MerchantCertificationViews.MerchantRegistrationVO toRegistration(MerchantEntity merchant) {
        MerchantCertificationViews.MerchantRegistrationVO vo = new MerchantCertificationViews.MerchantRegistrationVO();
        vo.setMerchantRef(merchant.getMerchantRef());
        vo.setMerchantTypeCode(merchant.getMerchantTypeCode());
        vo.setRegistrationStatusCode(merchant.getRegistrationStatusCode());
        vo.setVersion(merchant.getVersion());
        vo.setRegistrationCompletedAt(merchant.getRegistrationCompletedAt());
        return vo;
    }

    private record GovernanceSemantics(Long expectedVersion, String reasonSummary, String targetStatus) {
    }
}
