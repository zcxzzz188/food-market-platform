package com.zcx.service.market.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.dto.market.CategoryQuotaRequest;
import com.zcx.domain.dto.market.CreateMarketRequest;
import com.zcx.domain.dto.market.MarketApplicationPolicyRequest;
import com.zcx.domain.dto.market.MarketCommandRequest;
import com.zcx.domain.dto.market.MarketQueryDTO;
import com.zcx.domain.dto.market.MarketHistoryQueryDTO;
import com.zcx.domain.dto.market.MarketPublicationRequest;
import com.zcx.domain.dto.market.PublicMarketQueryDTO;
import com.zcx.domain.dto.market.UpdateMarketRequest;
import com.zcx.domain.entity.audit.AuditLog;
import com.zcx.domain.entity.market.FoodMarket;
import com.zcx.domain.entity.market.MarketApplicationPolicy;
import com.zcx.domain.entity.market.MarketLifecycleHistory;
import com.zcx.domain.entity.market.MarketPublicationHistory;
import com.zcx.domain.entity.organization.Organizer;
import com.zcx.domain.entity.organization.OrganizerCertificationCurrent;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.mapper.audit.AuditLogMapper;
import com.zcx.mapper.market.ActivityReviewerAssignmentMapper;
import com.zcx.mapper.market.FoodMarketMapper;
import com.zcx.mapper.market.MarketApplicationPolicyMapper;
import com.zcx.mapper.market.MarketLifecycleHistoryMapper;
import com.zcx.mapper.market.MarketPublicationHistoryMapper;
import com.zcx.mapper.organization.OrganizerCertificationCurrentMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ScopeGuard;
import com.zcx.service.ServiceResult;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.notice.NoticeService;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.notice.TodoService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 市集服务；三条状态轴只接受显式命令，不运行调度器或隐式状态变更。 */
@Service
@Lazy
public class MarketLifecycleServiceImpl implements com.zcx.service.market.MarketLifecycleService {

    private final ScopeGuard scopeGuard;
    private final FoodMarketMapper foodMarketMapper;
    private final MarketApplicationPolicyMapper policyMapper;
    private final MarketLifecycleHistoryMapper lifecycleHistoryMapper;
    private final MarketPublicationHistoryMapper publicationHistoryMapper;
    private final ActivityReviewerAssignmentMapper reviewerAssignmentMapper;
    private final OrganizerCertificationCurrentMapper certificationCurrentMapper;
    private final IdempotencyGuard idempotencyGuard;
    private final RequiredAuditService requiredAuditService;
    private final AuditLogMapper auditLogMapper;
    private final TodoService todoService;
    private final PostCommitSupportService postCommitSupportService;
    private final ExternalRefGenerator externalRefGenerator;
    private final ObjectMapper objectMapper;
    private final com.zcx.service.admission.ActivityAdmissionService admissionService;

    public MarketLifecycleServiceImpl(
            ScopeGuard scopeGuard,
            FoodMarketMapper foodMarketMapper,
            MarketApplicationPolicyMapper policyMapper,
            MarketLifecycleHistoryMapper lifecycleHistoryMapper,
            MarketPublicationHistoryMapper publicationHistoryMapper,
            ActivityReviewerAssignmentMapper reviewerAssignmentMapper,
            OrganizerCertificationCurrentMapper certificationCurrentMapper,
            IdempotencyGuard idempotencyGuard,
            RequiredAuditService requiredAuditService,
            AuditLogMapper auditLogMapper,
            TodoService todoService,
            PostCommitSupportService postCommitSupportService,
            ExternalRefGenerator externalRefGenerator,
            ObjectMapper objectMapper,
            @Lazy com.zcx.service.admission.ActivityAdmissionService admissionService) {
        this.scopeGuard = scopeGuard;
        this.foodMarketMapper = foodMarketMapper;
        this.policyMapper = policyMapper;
        this.lifecycleHistoryMapper = lifecycleHistoryMapper;
        this.publicationHistoryMapper = publicationHistoryMapper;
        this.reviewerAssignmentMapper = reviewerAssignmentMapper;
        this.certificationCurrentMapper = certificationCurrentMapper;
        this.idempotencyGuard = idempotencyGuard;
        this.requiredAuditService = requiredAuditService;
        this.auditLogMapper = auditLogMapper;
        this.todoService = todoService;
        this.postCommitSupportService = postCommitSupportService;
        this.externalRefGenerator = externalRefGenerator;
        this.objectMapper = objectMapper;
        this.admissionService = admissionService;
    }

    @Override
    @Transactional(readOnly = true)
    public MarketViews.MarketListVO list(SecurityPrincipal principal, MarketQueryDTO query) {
        ScopeGuard.RoleContext role = scopeGuard.resolveRole(principal.accountId());
        if (!com.zcx.service.identity.RoleCodes.ORGANIZER_ADMIN.equals(role.roleCode())) {
            throw ApiExceptions.forbidden();
        }
        if (role.currentMembers().size() != 1) {
            throw ApiExceptions.contextUnavailable();
        }
        Long organizerId = role.currentMembers().get(0).getOrganizerId();
        String organizerRef = role.currentMembers().get(0).getOrganizerRef();
        PageHelper.startPage(query.getPageNum(), query.getPageSize());
        List<FoodMarket> rows = foodMarketMapper.listSlice1ByOrganizer(organizerId, query.getLifecycleStatus(),
                query.getApplicationStatus());
        PageInfo<FoodMarket> page = new PageInfo<>(rows);
        return new MarketViews.MarketListVO(rows.stream().map(row -> toView(row, organizerRef)).toList(),
                page.getTotal(), page.getPageNum(), page.getPageSize(), page.getPages());
    }

    @Override
    @Transactional(readOnly = true)
    public MarketViews.Market get(SecurityPrincipal principal, String marketRef) {
        ScopeGuard.MarketScope scope = scopeGuard.requireMarketAdmin(principal, marketRef);
        FoodMarket market = requireSlice1(scope.market());
        return toView(market, scope.organizer().getOrganizerRef());
    }

    @Override
    @Transactional(readOnly = true)
    public MarketViews.LifecycleHistoryListVO lifecycleHistory(SecurityPrincipal principal, String marketRef,
                                                               MarketHistoryQueryDTO query) {
        ScopeGuard.MarketScope scope = scopeGuard.requireMarketAdmin(principal, marketRef);
        requireSlice1(scope.market());
        PageHelper.startPage(query.getPageNum(), query.getPageSize());
        List<MarketLifecycleHistory> rows = lifecycleHistoryMapper.listByMarket(marketRef);
        PageInfo<MarketLifecycleHistory> page = new PageInfo<>(rows);
        return new MarketViews.LifecycleHistoryListVO(rows.stream().map(row ->
                new MarketViews.LifecycleHistory(row.getHistoryRef(), row.getMarketRef(), row.getTransitionCode(),
                        row.getFromLifecycleStatus(), row.getToLifecycleStatus(), row.getFromApplicationStatus(),
                        row.getToApplicationStatus(), row.getReasonCode(), row.getReasonText(),
                        row.getActorAccountRef(), row.getOccurredAt(), row.getVersion(),
                        row.getAuditRef())).toList(),
                page.getTotal(), page.getPageNum(), page.getPageSize(), page.getPages());
    }

    @Override
    @Transactional(readOnly = true)
    public MarketViews.PublicationHistoryListVO publicationHistory(SecurityPrincipal principal, String marketRef,
                                                               MarketHistoryQueryDTO query) {
        ScopeGuard.MarketScope scope = scopeGuard.requireMarketAdmin(principal, marketRef);
        requireSlice1(scope.market());
        PageHelper.startPage(query.getPageNum(), query.getPageSize());
        List<MarketPublicationHistory> rows = publicationHistoryMapper.listByMarket(marketRef);
        PageInfo<MarketPublicationHistory> page = new PageInfo<>(rows);
        return new MarketViews.PublicationHistoryListVO(rows.stream().map(row ->
                new MarketViews.PublicationHistory(row.getHistoryRef(), row.getMarketRef(), row.getActionCode(),
                        row.getFromPublicStatus(), row.getToPublicStatus(), row.getReasonCode(),
                        row.getReasonText(), row.getActorAccountRef(), row.getOccurredAt(),
                        row.getAuditRef())).toList(),
                page.getTotal(), page.getPageNum(), page.getPageSize(), page.getPages());
    }

    @Override
    @Transactional
    public ServiceResult<MarketViews.Market> create(SecurityPrincipal principal,
                                                     CreateMarketRequest request,
                                                     String idempotencyKey) {
        ScopeGuard.RoleContext role = scopeGuard.resolveRole(principal.accountId());
        if (!com.zcx.service.identity.RoleCodes.ORGANIZER_ADMIN.equals(role.roleCode())
                || role.currentMembers().size() != 1) {
            throw ApiExceptions.forbidden();
        }
        String organizerRef = role.currentMembers().get(0).getOrganizerRef();
        ScopeGuard.OrganizerScope scope = scopeGuard.requireOrganizerAdmin(principal, organizerRef);
        requireApprovedCertification(organizerRef);
        IdempotencyGuard.Decision idempotency = idempotencyGuard.begin(
                "MARKET_CREATE:" + organizerRef, idempotencyKey, fingerprint("CREATE", request));
        if (idempotency.replayed()) {
            String ref = idempotency.previous().getResultResourceRef();
            return new ServiceResult<>(get(principal, ref), true);
        }
        validateTimes(request.getPlannedStartAt(), request.getPlannedEndAt());
        validateRecruitment(request.getPlannedEndAt(), request.getApplicationOpenAt(),
                request.getApplicationDeadlineAt(), request.getTotalBoothSlots(),
                request.getCategoryQuotas(), request.getAllowedMerchantTypes(), request.getRecruitmentMode());
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        FoodMarket market = new FoodMarket();
        market.setMarketRef(externalRefGenerator.generate("mkt"));
        market.setOrganizerId(scope.organizer().getId());
        market.setDisplayName(request.getDisplayName());
        market.setCreatedByAccountId(principal.accountId());
        market.setVersion(0L);
        market.setCreatedAt(now);
        market.setUpdatedAt(now);
        market.setCategoryCode(request.getCategoryCode());
        market.setRegionCode(request.getRegionCode());
        market.setVenueSummary(request.getVenueSummary());
        market.setPlannedStartAt(request.getPlannedStartAt());
        market.setPlannedEndAt(request.getPlannedEndAt());
        market.setLifecycleStatus("CREATED_NOT_OPEN");
        market.setApplicationStatus("NOT_OPEN");
        market.setPublicStatus("UNPUBLISHED");
        market.setDemoDataFlag(false);
        market.setRecruitmentFeeSummary(trimOrNull(request.getFeeSummary()));
        market.setRecruitmentOperatingConditions(trimOrNull(request.getOperatingConditions()));
        market.setRecruitmentApplicationOpenAt(request.getApplicationOpenAt());
        market.setRecruitmentApplicationDeadlineAt(request.getApplicationDeadlineAt());
        market.setRecruitmentResultExpectedSummary(trimOrNull(request.getResultExpectedSummary()));
        market.setRecruitmentTotalBoothSlots(request.getTotalBoothSlots());
        market.setRecruitmentCategoryQuotasJson(toQuotasJson(request.getCategoryQuotas()));
        market.setRecruitmentAllowedMerchantTypesJson(toAllowedTypesJson(request.getAllowedMerchantTypes()));
        market.setRecruitmentMode(request.getRecruitmentMode() == null ? "PUBLIC_AND_INVITE" : request.getRecruitmentMode());
        market.setRecruitmentInviteToken(externalRefGenerator.generate("minv"));
        if (foodMarketMapper.insertSlice1(market) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
        MarketApplicationPolicy policy = newPolicy(market.getMarketRef(), request.getApplicationPolicy(),
                principal.accountRef(), now);
        if (policyMapper.insert(policy) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
        String auditRef = recordAudit(idempotency, new AuditEvent(
                externalRefGenerator.generate("evt"), "HUMAN", principal.accountId(), roleCode(principal),
                scope.organizer().getId(), market.getId(), "MARKET_CREATED", "FOOD_MARKET", market.getMarketRef(),
                "SUCCESS", "CREATED", null, idempotency.scope(), idempotency.keyHash(),
                idempotency.requestFingerprint(), "FOOD_MARKET", market.getMarketRef(), now));
        appendLifecycleHistory(market, null, "CREATED_NOT_OPEN", null, "NOT_OPEN", "MARKET_CREATED",
                null, principal.accountRef(), now, 0L, auditRef);
        String createdEventKey = market.getMarketRef() + ":CREATED:v0";
        todoService.createRequired(new TodoService.TodoCommand(principal.accountId(), scope.organizer().getId(),
                market.getId(), createdEventKey, "MARKET_REVIEW_ASSIGNMENT",
                "市集审核责任待配置", "请确认该市集的现场审核责任人和后续开市条件。", null));
        scheduleNotification(principal, scope.organizer().getId(), market.getId(), createdEventKey,
                "市集已创建", "市集已进入未开放状态。");
        return new ServiceResult<>(toView(market, organizerRef), false);
    }

    @Override
    @Transactional
    public ServiceResult<MarketViews.Market> update(SecurityPrincipal principal,
                                                     String marketRef,
                                                     UpdateMarketRequest request,
                                                     String idempotencyKey) {
        ScopeGuard.MarketScope scope = scopeGuard.requireMarketAdmin(principal, marketRef);
        FoodMarket current = requireSlice1(foodMarketMapper.selectSlice1ByRefForUpdate(marketRef));
        IdempotencyGuard.Decision idempotency = idempotencyGuard.begin(
                "MARKET_UPDATE:" + marketRef, idempotencyKey, fingerprint("UPDATE", request));
        if (idempotency.replayed()) {
            return new ServiceResult<>(toView(current, scope.organizer().getOrganizerRef()), true);
        }
        if (value(current.getVersion()) != value(request.getExpectedVersion())) {
            throw ApiExceptions.concurrencyConflict();
        }
        if (!Set.of("CREATED_NOT_OPEN", "WAITING_TO_START").contains(current.getLifecycleStatus())
                || "OPEN".equals(current.getApplicationStatus())) {
            throw ApiExceptions.businessPrecondition("MARKET_CONFIGURATION_NOT_EDITABLE");
        }
        if (request.getPlannedStartAt() != null) {
            current.setPlannedStartAt(request.getPlannedStartAt());
        }
        if (request.getPlannedEndAt() != null) {
            current.setPlannedEndAt(request.getPlannedEndAt());
        }
        validateTimes(current.getPlannedStartAt(), current.getPlannedEndAt());
        if (request.getDisplayName() != null) {
            current.setDisplayName(request.getDisplayName());
        }
        if (request.getVenueSummary() != null) {
            current.setVenueSummary(request.getVenueSummary());
        }
        if (request.getFeeSummary() != null) {
            current.setRecruitmentFeeSummary(trimOrNull(request.getFeeSummary()));
        }
        if (request.getOperatingConditions() != null) {
            current.setRecruitmentOperatingConditions(trimOrNull(request.getOperatingConditions()));
        }
        if (request.getApplicationOpenAt() != null) {
            current.setRecruitmentApplicationOpenAt(request.getApplicationOpenAt());
        }
        if (request.getApplicationDeadlineAt() != null) {
            current.setRecruitmentApplicationDeadlineAt(request.getApplicationDeadlineAt());
        }
        if (request.getResultExpectedSummary() != null) {
            current.setRecruitmentResultExpectedSummary(trimOrNull(request.getResultExpectedSummary()));
        }
        if (request.getTotalBoothSlots() != null) {
            current.setRecruitmentTotalBoothSlots(request.getTotalBoothSlots());
        }
        if (request.getCategoryQuotas() != null) {
            current.setRecruitmentCategoryQuotasJson(toQuotasJson(request.getCategoryQuotas()));
        }
        if (request.getAllowedMerchantTypes() != null) {
            current.setRecruitmentAllowedMerchantTypesJson(toAllowedTypesJson(request.getAllowedMerchantTypes()));
        }
        if (request.getRecruitmentMode() != null) {
            current.setRecruitmentMode(request.getRecruitmentMode());
        }
        if (current.getRecruitmentInviteToken() == null || current.getRecruitmentInviteToken().isBlank()) {
            current.setRecruitmentInviteToken(externalRefGenerator.generate("minv"));
        }
        validateRecruitment(current.getPlannedEndAt(), current.getRecruitmentApplicationOpenAt(),
                current.getRecruitmentApplicationDeadlineAt(), current.getRecruitmentTotalBoothSlots(),
                fromQuotasJson(current.getRecruitmentCategoryQuotasJson()).stream()
                        .map(q -> {
                            CategoryQuotaRequest item = new CategoryQuotaRequest();
                            item.setCategoryName(q.categoryName());
                            item.setQuotaCount(q.quotaCount());
                            return item;
                        }).toList(),
                fromAllowedTypesJson(current.getRecruitmentAllowedMerchantTypesJson()),
                current.getRecruitmentMode());
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        long expected = value(current.getVersion());
        current.setVersion(expected + 1);
        current.setUpdatedAt(now);
        if (foodMarketMapper.updateSlice1(current, expected) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        if (request.getApplicationPolicy() != null) {
            updatePolicy(marketRef, request.getApplicationPolicy(), principal.accountRef(), now);
        }
        admissionService.marketBasisChanged(principal, marketRef);
        recordAudit(idempotency, new AuditEvent(
                externalRefGenerator.generate("evt"), "HUMAN", principal.accountId(), roleCode(principal),
                scope.organizer().getId(), current.getId(), "MARKET_CONFIGURATION_UPDATED", "FOOD_MARKET",
                marketRef, "SUCCESS", "UPDATED", null, idempotency.scope(), idempotency.keyHash(),
                idempotency.requestFingerprint(), "FOOD_MARKET", marketRef, now));
        return new ServiceResult<>(toView(current, scope.organizer().getOrganizerRef()), false);
    }

    @Override
    @Transactional
    public ServiceResult<MarketViews.Market> command(SecurityPrincipal principal,
                                                      String marketRef,
                                                      String command,
                                                      MarketCommandRequest request,
                                                      String idempotencyKey) {
        ScopeGuard.MarketScope scope = scopeGuard.requireMarketAdmin(principal, marketRef);
        FoodMarket current = requireSlice1(foodMarketMapper.selectSlice1ByRefForUpdate(marketRef));
        IdempotencyGuard.Decision idempotency = idempotencyGuard.begin(
                "MARKET_COMMAND:" + command + ":" + marketRef, idempotencyKey, fingerprint(command, request));
        if (idempotency.replayed()) {
            return new ServiceResult<>(toView(current, scope.organizer().getOrganizerRef()), true);
        }
        if (value(current.getVersion()) != value(request.getExpectedVersion())) {
            throw ApiExceptions.concurrencyConflict();
        }
        LocalDateTime now = request.getOccurredAt() == null ? LocalDateTime.now(ZoneOffset.UTC) : request.getOccurredAt();
        String fromLifecycle = current.getLifecycleStatus();
        String fromApplication = current.getApplicationStatus();
        applyCommand(current, command, organizerRef(scope), now);
        long expected = value(current.getVersion());
        current.setVersion(expected + 1);
        current.setUpdatedAt(now);
        if (foodMarketMapper.updateSlice1(current, expected) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        String auditRef = recordAudit(idempotency, new AuditEvent(
                externalRefGenerator.generate("evt"), "HUMAN", principal.accountId(), roleCode(principal),
                scope.organizer().getId(), current.getId(), "MARKET_" + command, "FOOD_MARKET", marketRef,
                "SUCCESS", command, request.getReason(), idempotency.scope(), idempotency.keyHash(),
                idempotency.requestFingerprint(), "FOOD_MARKET", marketRef, now));
        appendLifecycleHistory(current, fromLifecycle, current.getLifecycleStatus(), fromApplication,
                current.getApplicationStatus(), command, null, principal.accountRef(), now,
                current.getVersion(), auditRef);
        String commandEventKey = marketRef + ":" + command + ":v" + current.getVersion();
        todoService.createRequired(new TodoService.TodoCommand(principal.accountId(), scope.organizer().getId(),
                current.getId(), commandEventKey, "MARKET_COMMAND_RECORDED", "市集现场命令责任待确认",
                "请确认市集命令已在现场执行并完成后续责任闭环。", null));
        scheduleNotification(principal, scope.organizer().getId(), current.getId(), commandEventKey,
                "市集状态已更新", "市集已执行人工状态命令（" + command + "）。");
        return new ServiceResult<>(toView(current, scope.organizer().getOrganizerRef()), false);
    }

    @Override
    @Transactional
    public ServiceResult<MarketViews.Market> publication(SecurityPrincipal principal,
                                                          String marketRef,
                                                          MarketPublicationRequest request,
                                                          String idempotencyKey) {
        ScopeGuard.MarketScope scope = scopeGuard.requireMarketAdmin(principal, marketRef);
        FoodMarket current = requireSlice1(foodMarketMapper.selectSlice1ByRefForUpdate(marketRef));
        IdempotencyGuard.Decision idempotency = idempotencyGuard.begin(
                "MARKET_PUBLICATION:" + marketRef, idempotencyKey, fingerprint("PUBLICATION", request));
        if (idempotency.replayed()) {
            return new ServiceResult<>(toView(current, scope.organizer().getOrganizerRef()), true);
        }
        if (value(current.getVersion()) != value(request.getExpectedVersion())) {
            throw ApiExceptions.concurrencyConflict();
        }
        String from = current.getPublicStatus();
        if ("PUBLISH".equals(request.getAction())) {
            if (!Set.of("UNPUBLISHED", "WITHDRAWN").contains(from)
                    || Set.of("CANCELED", "TERMINATED").contains(current.getLifecycleStatus())) {
                throw ApiExceptions.businessPrecondition("MARKET_PUBLICATION_NOT_ALLOWED");
            }
            if (!"FACT_ENDED".equals(current.getLifecycleStatus())) {
                requireApprovedCertification(scope.organizer().getOrganizerRef());
            }
            current.setPublicStatus("PUBLISHED");
        } else if ("WITHDRAW".equals(request.getAction())) {
            if (!"PUBLISHED".equals(from)) {
                throw ApiExceptions.businessPrecondition("MARKET_WITHDRAW_NOT_ALLOWED");
            }
            current.setPublicStatus("WITHDRAWN");
        } else {
            throw ApiExceptions.validation("公开状态命令无效。");
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        long expected = value(current.getVersion());
        current.setVersion(expected + 1);
        current.setUpdatedAt(now);
        if (foodMarketMapper.updateSlice1(current, expected) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        String auditRef = recordAudit(idempotency, new AuditEvent(
                externalRefGenerator.generate("evt"), "HUMAN", principal.accountId(), roleCode(principal),
                scope.organizer().getId(), current.getId(), "MARKET_PUBLICATION_" + request.getAction(),
                "FOOD_MARKET", marketRef, "SUCCESS", request.getAction(), request.getReason(),
                idempotency.scope(), idempotency.keyHash(), idempotency.requestFingerprint(),
                "FOOD_MARKET", marketRef, now));
        MarketPublicationHistory history = new MarketPublicationHistory();
        history.setHistoryRef(externalRefGenerator.generate("hist"));
        history.setMarketRef(marketRef);
        history.setActionCode(request.getAction());
        history.setFromPublicStatus(from);
        history.setToPublicStatus(current.getPublicStatus());
        history.setReasonText(request.getReason());
        history.setActorAccountRef(principal.accountRef());
        history.setOccurredAt(now);
        history.setAuditRef(auditRef);
        if (publicationHistoryMapper.insert(history) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return new ServiceResult<>(toView(current, scope.organizer().getOrganizerRef()), false);
    }

    @Override
    @Transactional(readOnly = true)
    public MarketViews.PublicMarketListVO publicList(PublicMarketQueryDTO query) {
        PageHelper.startPage(query.getPageNum(), query.getPageSize());
        List<FoodMarket> rows = foodMarketMapper.listPublishedSlice1(LocalDateTime.now(ZoneOffset.UTC));
        PageInfo<FoodMarket> page = new PageInfo<>(rows);
        return new MarketViews.PublicMarketListVO(rows.stream().map(this::toPublicView).toList(), page.getTotal(),
                page.getPageNum(), page.getPageSize(), page.getPages());
    }

    @Override
    @Transactional(readOnly = true)
    public MarketViews.PublicMarket publicGet(String marketRef) {
        FoodMarket market = foodMarketMapper.selectPublicSlice1(marketRef,LocalDateTime.now(ZoneOffset.UTC));
        if (market == null || !"PUBLISHED".equals(market.getPublicStatus())) {
            throw ApiExceptions.notFound();
        }
        return toPublicView(market);
    }

    private void applyCommand(FoodMarket market, String command, String organizerRef, LocalDateTime now) {
        switch (command) {
            case "APPLICATION_OPEN" -> {
                if (!"CREATED_NOT_OPEN".equals(market.getLifecycleStatus())
                        || "OPEN".equals(market.getApplicationStatus())) {
                    throw ApiExceptions.businessPrecondition("MARKET_APPLICATION_OPEN_NOT_ALLOWED");
                }
                requireApprovedCertification(organizerRef);
                if (reviewerAssignmentMapper.selectCurrentByMarket(market.getId(), market.getOrganizerId()) == null) {
                    throw ApiExceptions.reviewerNotAuthorized();
                }
                market.setApplicationStatus("OPEN");
            }
            case "APPLICATION_STOP" -> {
                if (!"CREATED_NOT_OPEN".equals(market.getLifecycleStatus())
                        || !"OPEN".equals(market.getApplicationStatus())) {
                    throw ApiExceptions.businessPrecondition("MARKET_APPLICATION_STOP_NOT_ALLOWED");
                }
                market.setApplicationStatus("STOPPED");
            }
            case "READY_TO_START" -> {
                if (!"CREATED_NOT_OPEN".equals(market.getLifecycleStatus())
                        || !"STOPPED".equals(market.getApplicationStatus())) {
                    throw ApiExceptions.businessPrecondition("MARKET_READY_TO_START_NOT_ALLOWED");
                }
                requireApprovedCertification(organizerRef);
                market.setLifecycleStatus("WAITING_TO_START");
            }
            case "START" -> {
                if (!"WAITING_TO_START".equals(market.getLifecycleStatus())) {
                    throw ApiExceptions.businessPrecondition("MARKET_START_NOT_ALLOWED");
                }
                market.setLifecycleStatus("STARTED");
                market.setFactStartedAt(now);
            }
            case "FACT_END" -> {
                if (!"STARTED".equals(market.getLifecycleStatus())) {
                    throw ApiExceptions.businessPrecondition("MARKET_FACT_END_NOT_ALLOWED");
                }
                market.setLifecycleStatus("FACT_ENDED");
                market.setFactEndedAt(now);
            }
            case "CANCEL" -> {
                if (!Set.of("CREATED_NOT_OPEN", "WAITING_TO_START").contains(market.getLifecycleStatus())) {
                    throw ApiExceptions.businessPrecondition("MARKET_CANCEL_NOT_ALLOWED");
                }
                market.setLifecycleStatus("CANCELED");
            }
            case "TERMINATE" -> {
                if (!"STARTED".equals(market.getLifecycleStatus())) {
                    throw ApiExceptions.businessPrecondition("MARKET_TERMINATE_NOT_ALLOWED");
                }
                market.setLifecycleStatus("TERMINATED");
            }
            default -> throw ApiExceptions.validation("市集命令无效。");
        }
    }

    private MarketApplicationPolicy newPolicy(String marketRef, MarketApplicationPolicyRequest request,
                                               String accountRef, LocalDateTime now) {
        validatePolicy(request);
        MarketApplicationPolicy policy = new MarketApplicationPolicy();
        policy.setPolicyRef(externalRefGenerator.generate("pol"));
        policy.setMarketRef(marketRef);
        policy.setConditionCodes(toJson(request.getConditionCodes()));
        policy.setMaterialCategoryCodes(toJson(request.getMaterialCategoryCodes()));
        policy.setPolicyVersion(0L);
        policy.setUpdatedByAccountRef(accountRef);
        policy.setUpdatedAt(now);
        return policy;
    }

    private void updatePolicy(String marketRef, MarketApplicationPolicyRequest request,
                              String accountRef, LocalDateTime now) {
        validatePolicy(request);
        MarketApplicationPolicy policy = policyMapper.selectByMarketRef(marketRef);
        if (policy == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        long expected = value(policy.getPolicyVersion());
        policy.setConditionCodes(toJson(request.getConditionCodes()));
        policy.setMaterialCategoryCodes(toJson(request.getMaterialCategoryCodes()));
        policy.setPolicyVersion(expected + 1);
        policy.setUpdatedByAccountRef(accountRef);
        policy.setUpdatedAt(now);
        if (policyMapper.update(policy, expected) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
    }

    private void appendLifecycleHistory(FoodMarket market,
                                        String fromLifecycle,
                                        String toLifecycle,
                                        String fromApplication,
                                        String toApplication,
                                        String transitionCode,
                                        String reasonCode,
                                        String actorAccountRef,
                                        LocalDateTime occurredAt,
                                        long version,
                                        String auditRef) {
        MarketLifecycleHistory history = new MarketLifecycleHistory();
        history.setHistoryRef(externalRefGenerator.generate("hist"));
        history.setMarketRef(market.getMarketRef());
        history.setTransitionCode(transitionCode);
        history.setFromLifecycleStatus(fromLifecycle);
        history.setToLifecycleStatus(toLifecycle);
        history.setFromApplicationStatus(fromApplication);
        history.setToApplicationStatus(toApplication);
        history.setReasonCode(reasonCode);
        history.setActorAccountRef(actorAccountRef);
        history.setOccurredAt(occurredAt);
        history.setVersion(version);
        history.setAuditRef(auditRef);
        if (lifecycleHistoryMapper.insert(history) != 1) {
            throw ApiExceptions.dependencyUnavailable();
        }
    }

    public static final String SLOT_MEANING_NOTICE =
            "剩余名额 = 摊位参考总数 - 当前有效获准（ALLOW）商户数；名额、品类配额与剩余量仅供报名参考，提交报名不代表保证录用，仍须通过平台双认证校验及本场人工复核决定。";

    private MarketViews.Market toView(FoodMarket market, String organizerRef) {
        MarketApplicationPolicy policy = policyMapper.selectByMarketRef(market.getMarketRef());
        var assignment = reviewerAssignmentMapper.selectCurrentByMarket(market.getId(), market.getOrganizerId());
        return new MarketViews.Market(market.getMarketRef(), organizerRef, market.getDisplayName(),
                market.getCategoryCode(), market.getRegionCode(), market.getVenueSummary(),
                market.getPlannedStartAt(), market.getPlannedEndAt(), market.getFactStartedAt(),
                market.getFactEndedAt(), market.getLifecycleStatus(), market.getApplicationStatus(),
                market.getPublicStatus(), Boolean.TRUE.equals(market.getDemoDataFlag()),
                value(market.getVersion()), assignment == null ? "UNASSIGNED" : "ASSIGNED",
                toPolicyView(policy), toRecruitmentView(market));
    }

    private MarketViews.RecruitmentInfo toRecruitmentView(FoodMarket market) {
        int approved = market.getId() == null ? 0 : foodMarketMapper.countCurrentApproved(market.getId());
        int allocated = market.getId() == null ? 0 : foodMarketMapper.countCurrentAllocated(market.getId());
        Integer totalSlots = market.getRecruitmentTotalBoothSlots();
        Integer remaining = totalSlots == null ? null : Math.max(0, totalSlots - approved);
        return new MarketViews.RecruitmentInfo(
                market.getRecruitmentFeeSummary(),
                market.getRecruitmentOperatingConditions(),
                market.getRecruitmentApplicationOpenAt(),
                market.getRecruitmentApplicationDeadlineAt(),
                market.getRecruitmentResultExpectedSummary(),
                totalSlots,
                fromQuotasJson(market.getRecruitmentCategoryQuotasJson()),
                fromAllowedTypesJson(market.getRecruitmentAllowedMerchantTypesJson()),
                market.getRecruitmentMode() == null ? "PUBLIC_AND_INVITE" : market.getRecruitmentMode(),
                market.getRecruitmentInviteToken(),
                approved,
                allocated,
                remaining,
                SLOT_MEANING_NOTICE);
    }

    private void validateRecruitment(LocalDateTime plannedEndAt,
                                     LocalDateTime applicationOpenAt,
                                     LocalDateTime applicationDeadlineAt,
                                     Integer totalBoothSlots,
                                     List<CategoryQuotaRequest> categoryQuotas,
                                     List<String> allowedMerchantTypes,
                                     String recruitmentMode) {
        if (applicationOpenAt != null && applicationDeadlineAt != null
                && !applicationOpenAt.isBefore(applicationDeadlineAt)) {
            throw ApiExceptions.validation("报名开始时间必须早于报名截止时间。");
        }
        if (applicationDeadlineAt != null && plannedEndAt != null
                && applicationDeadlineAt.isAfter(plannedEndAt)) {
            throw ApiExceptions.validation("报名截止时间不得晚于市集计划结束时间。");
        }
        if (totalBoothSlots != null && (totalBoothSlots < 1 || totalBoothSlots > 10000)) {
            throw ApiExceptions.validation("摊位总数必须在 1 至 10000 之间。");
        }
        if (categoryQuotas != null && !categoryQuotas.isEmpty()) {
            int sum = 0;
            Set<String> seen = new java.util.HashSet<>();
            for (CategoryQuotaRequest item : categoryQuotas) {
                if (item == null || item.getCategoryName() == null || item.getCategoryName().isBlank()
                        || item.getQuotaCount() == null || item.getQuotaCount() < 1) {
                    throw ApiExceptions.validation("品类配额须填写有效品类名称与正整数名额。");
                }
                String normalized = item.getCategoryName().trim();
                if (!seen.add(normalized)) {
                    throw ApiExceptions.validation("品类配额中存在重复品类：" + normalized);
                }
                sum += item.getQuotaCount();
            }
            if (totalBoothSlots != null && sum > totalBoothSlots) {
                throw ApiExceptions.validation("品类配额总和（" + sum + "）不得超过摊位总数（" + totalBoothSlots + "）。");
            }
        }
        if (allowedMerchantTypes != null) {
            if (allowedMerchantTypes.isEmpty()) {
                throw ApiExceptions.validation("允许报名的商户类型至少选择一项。");
            }
            Set<String> valid = Set.of("FIXED_FOOD_MERCHANT", "FOOD_STALL");
            for (String type : allowedMerchantTypes) {
                if (type == null || !valid.contains(type)) {
                    throw ApiExceptions.validation("允许报名的商户类型无效。");
                }
            }
        }
        if (recruitmentMode != null && !Set.of("PUBLIC_AND_INVITE", "INVITE_ONLY").contains(recruitmentMode)) {
            throw ApiExceptions.validation("招募方式无效。");
        }
    }

    private String trimOrNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String toQuotasJson(List<CategoryQuotaRequest> quotas) {
        if (quotas == null || quotas.isEmpty()) {
            return null;
        }
        List<MarketViews.CategoryQuota> normalized = quotas.stream()
                .map(q -> new MarketViews.CategoryQuota(q.getCategoryName().trim(), q.getQuotaCount()))
                .toList();
        try {
            return objectMapper.writeValueAsString(normalized);
        } catch (JsonProcessingException exception) {
            throw ApiExceptions.validation("品类配额格式无效。");
        }
    }

    private List<MarketViews.CategoryQuota> fromQuotasJson(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(value, new TypeReference<>() {
            });
        } catch (JsonProcessingException exception) {
            throw ApiExceptions.dependencyUnavailable();
        }
    }

    private String toAllowedTypesJson(List<String> types) {
        if (types == null || types.isEmpty()) {
            return toJson(List.of("FIXED_FOOD_MERCHANT", "FOOD_STALL"));
        }
        return toJson(types.stream().distinct().toList());
    }

    private List<String> fromAllowedTypesJson(String value) {
        if (value == null || value.isBlank()) {
            return List.of("FIXED_FOOD_MERCHANT", "FOOD_STALL");
        }
        return fromJson(value);
    }

    private MarketViews.PublicMarket toPublicView(FoodMarket market) {
        boolean history = Set.of("FACT_ENDED", "TERMINATED", "CANCELED").contains(market.getLifecycleStatus());
        return new MarketViews.PublicMarket(market.getMarketRef(), market.getDisplayName(),
                market.getCategoryCode(), market.getRegionCode(), history ? null : market.getVenueSummary(),
                market.getPlannedStartAt(), market.getPlannedEndAt(),
                Boolean.TRUE.equals(market.getDemoDataFlag()));
    }

    private MarketViews.ApplicationPolicy toPolicyView(MarketApplicationPolicy policy) {
        if (policy == null) {
            return null;
        }
        return new MarketViews.ApplicationPolicy(policy.getPolicyRef(), fromJson(policy.getConditionCodes()),
                fromJson(policy.getMaterialCategoryCodes()), value(policy.getPolicyVersion()));
    }

    private FoodMarket requireSlice1(FoodMarket market) {
        if (market == null || market.getLifecycleStatus() == null) {
            throw ApiExceptions.notFound();
        }
        return market;
    }

    private void requireApprovedCertification(String organizerRef) {
        OrganizerCertificationCurrent current = certificationCurrentMapper.selectByOrganizerRefForUpdate(organizerRef);
        LocalDateTime now=LocalDateTime.now(ZoneOffset.UTC);
        if (current == null || !"APPROVED_VALID".equals(current.getCurrentEffectStatus())
                || (current.getCurrentValidFrom()!=null && current.getCurrentValidFrom().isAfter(now))
                || (current.getCurrentValidUntil()!=null && !current.getCurrentValidUntil().isAfter(now))) {
            throw ApiExceptions.businessPrecondition("ORGANIZER_CERTIFICATION_NOT_APPROVED");
        }
    }

    private String organizerRef(ScopeGuard.MarketScope scope) {
        return scope.organizer().getOrganizerRef();
    }

    private void validateTimes(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null || !start.isBefore(end)) {
            throw ApiExceptions.validation("计划开始时间必须早于计划结束时间。");
        }
    }

    private void validatePolicy(MarketApplicationPolicyRequest request) {
        if (request == null || request.getConditionCodes() == null
                || request.getMaterialCategoryCodes() == null) {
            throw ApiExceptions.validation("申请策略必须包含条件代码和材料类别代码。");
        }
        if (request.getConditionCodes().stream().anyMatch(code -> code == null
                || !code.matches("[A-Z0-9_.-]{1,64}"))
                || request.getMaterialCategoryCodes().stream().anyMatch(code -> code == null
                || !code.matches("MAT-[A-Z0-9]+-[0-9]{3}"))) {
            throw ApiExceptions.validation("申请策略代码格式无效。");
        }
    }

    private String recordAudit(IdempotencyGuard.Decision idempotency, AuditEvent event) {
        requiredAuditService.record(event);
        AuditLog audit = auditLogMapper.selectRecentIdempotency(idempotency.scope(), idempotency.keyHash(),
                LocalDateTime.now(ZoneOffset.UTC).minusDays(7));
        if (audit == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return audit.getAuditRef();
    }

    private Object fingerprint(String kind, Object request) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("kind", kind);
        value.put("request", request);
        return value;
    }

    private String toJson(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values);
        } catch (JsonProcessingException exception) {
            throw ApiExceptions.validation("策略配置无效。");
        }
    }

    private List<String> fromJson(String value) {
        try {
            return objectMapper.readValue(value, new TypeReference<>() {
            });
        } catch (JsonProcessingException exception) {
            throw ApiExceptions.dependencyUnavailable();
        }
    }

    private void scheduleNotification(SecurityPrincipal principal, Long organizerId, Long marketId,
                                      String sourceEventKey, String title, String summary) {
        postCommitSupportService.schedule(new PostCommitSupportService.CommittedEvent(
                sourceEventKey,
                List.of(new NoticeService.NotificationCommand(principal.accountId(), organizerId, marketId,
                        sourceEventKey, "MARKET_STATUS_CHANGED", title, summary, principal.accountId())),
                organizerId, marketId));
    }

    private String roleCode(SecurityPrincipal principal) {
        return scopeGuard.resolveApprovedRole(principal.accountId()).roleCode();
    }

    private long value(Long value) {
        return value == null ? 0L : value;
    }
}
