package com.zcx.service.market.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.dto.market.CreateMarketRequest;
import com.zcx.domain.dto.market.MarketApplicationPolicyRequest;
import com.zcx.domain.dto.market.MarketCommandRequest;
import com.zcx.domain.dto.market.MarketQueryDTO;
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
            ObjectMapper objectMapper) {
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
        LocalDateTime now = LocalDateTime.now();
        FoodMarket market = new FoodMarket();
        market.setMarketRef(externalRefGenerator.generate("mkt"));
        market.setOrganizerId(scope.organizer().getId());
        market.setDisplayName(request.getDisplayName());
        market.setCreatedByAccountId(principal.accountId());
        market.setVersion(0L);
        market.setCreatedAt(now);
        market.setUpdatedAt(now);
        market.setSlice1DisplayName(request.getDisplayName());
        market.setSlice1CategoryCode(request.getCategoryCode());
        market.setSlice1RegionCode(request.getRegionCode());
        market.setSlice1VenueSummary(request.getVenueSummary());
        market.setSlice1PlannedStartAt(request.getPlannedStartAt());
        market.setSlice1PlannedEndAt(request.getPlannedEndAt());
        market.setSlice1LifecycleStatus("CREATED_NOT_OPEN");
        market.setSlice1ApplicationStatus("NOT_OPEN");
        market.setSlice1PublicStatus("UNPUBLISHED");
        market.setSlice1DemoDataFlag(false);
        market.setSlice1MarketVersion(0L);
        market.setSlice1CreatedByAccountRef(principal.accountRef());
        market.setSlice1CreatedAt(now);
        market.setSlice1UpdatedAt(now);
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
        todoService.createRequired(new TodoService.TodoCommand(principal.accountId(), scope.organizer().getId(),
                market.getId(), market.getMarketRef(), "MARKET_REVIEW_ASSIGNMENT",
                "市集审核责任待配置", "请确认该市集的现场审核责任人和后续开市条件。", null));
        scheduleNotification(principal, scope.organizer().getId(), market.getId(), market.getMarketRef(),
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
        if (value(current.getSlice1MarketVersion()) != value(request.getExpectedVersion())) {
            throw ApiExceptions.concurrencyConflict();
        }
        if (!Set.of("CREATED_NOT_OPEN", "WAITING_TO_START").contains(current.getSlice1LifecycleStatus())
                || "OPEN".equals(current.getSlice1ApplicationStatus())) {
            throw ApiExceptions.businessPrecondition("MARKET_CONFIGURATION_NOT_EDITABLE");
        }
        if (request.getPlannedStartAt() != null) {
            current.setSlice1PlannedStartAt(request.getPlannedStartAt());
        }
        if (request.getPlannedEndAt() != null) {
            current.setSlice1PlannedEndAt(request.getPlannedEndAt());
        }
        validateTimes(current.getSlice1PlannedStartAt(), current.getSlice1PlannedEndAt());
        if (request.getDisplayName() != null) {
            current.setSlice1DisplayName(request.getDisplayName());
        }
        if (request.getVenueSummary() != null) {
            current.setSlice1VenueSummary(request.getVenueSummary());
        }
        LocalDateTime now = LocalDateTime.now();
        long expected = value(current.getSlice1MarketVersion());
        current.setSlice1MarketVersion(expected + 1);
        current.setSlice1UpdatedAt(now);
        if (foodMarketMapper.updateSlice1(current, expected) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        if (request.getApplicationPolicy() != null) {
            updatePolicy(marketRef, request.getApplicationPolicy(), principal.accountRef(), now);
        }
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
        if (value(current.getSlice1MarketVersion()) != value(request.getExpectedVersion())) {
            throw ApiExceptions.concurrencyConflict();
        }
        LocalDateTime now = request.getOccurredAt() == null ? LocalDateTime.now() : request.getOccurredAt();
        String fromLifecycle = current.getSlice1LifecycleStatus();
        String fromApplication = current.getSlice1ApplicationStatus();
        applyCommand(current, command, organizerRef(scope), now);
        long expected = value(current.getSlice1MarketVersion());
        current.setSlice1MarketVersion(expected + 1);
        current.setSlice1UpdatedAt(now);
        if (foodMarketMapper.updateSlice1(current, expected) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        String auditRef = recordAudit(idempotency, new AuditEvent(
                externalRefGenerator.generate("evt"), "HUMAN", principal.accountId(), roleCode(principal),
                scope.organizer().getId(), current.getId(), "MARKET_" + command, "FOOD_MARKET", marketRef,
                "SUCCESS", command, request.getReason(), idempotency.scope(), idempotency.keyHash(),
                idempotency.requestFingerprint(), "FOOD_MARKET", marketRef, now));
        appendLifecycleHistory(current, fromLifecycle, current.getSlice1LifecycleStatus(), fromApplication,
                current.getSlice1ApplicationStatus(), command, null, principal.accountRef(), now,
                current.getSlice1MarketVersion(), auditRef);
        todoService.createRequired(new TodoService.TodoCommand(principal.accountId(), scope.organizer().getId(),
                current.getId(), marketRef, "MARKET_COMMAND_RECORDED", "市集现场命令责任待确认",
                "请确认市集命令已在现场执行并完成后续责任闭环。", null));
        scheduleNotification(principal, scope.organizer().getId(), current.getId(), marketRef,
                "市集状态已更新", "市集已执行人工状态命令。");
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
        if (value(current.getSlice1MarketVersion()) != value(request.getExpectedVersion())) {
            throw ApiExceptions.concurrencyConflict();
        }
        String from = current.getSlice1PublicStatus();
        if ("PUBLISH".equals(request.getAction())) {
            if (!Set.of("UNPUBLISHED", "WITHDRAWN").contains(from)
                    || Set.of("CANCELED", "TERMINATED").contains(current.getSlice1LifecycleStatus())) {
                throw ApiExceptions.businessPrecondition("MARKET_PUBLICATION_NOT_ALLOWED");
            }
            current.setSlice1PublicStatus("PUBLISHED");
        } else if ("WITHDRAW".equals(request.getAction())) {
            if (!"PUBLISHED".equals(from)) {
                throw ApiExceptions.businessPrecondition("MARKET_WITHDRAW_NOT_ALLOWED");
            }
            current.setSlice1PublicStatus("WITHDRAWN");
        } else {
            throw ApiExceptions.validation("公开状态命令无效。");
        }
        LocalDateTime now = LocalDateTime.now();
        long expected = value(current.getSlice1MarketVersion());
        current.setSlice1MarketVersion(expected + 1);
        current.setSlice1UpdatedAt(now);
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
        history.setToPublicStatus(current.getSlice1PublicStatus());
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
        List<FoodMarket> rows = foodMarketMapper.listPublishedSlice1();
        PageInfo<FoodMarket> page = new PageInfo<>(rows);
        return new MarketViews.PublicMarketListVO(rows.stream().map(this::toPublicView).toList(), page.getTotal(),
                page.getPageNum(), page.getPageSize(), page.getPages());
    }

    @Override
    @Transactional(readOnly = true)
    public MarketViews.PublicMarket publicGet(String marketRef) {
        FoodMarket market = foodMarketMapper.selectByRef(marketRef);
        if (market == null || !"PUBLISHED".equals(market.getSlice1PublicStatus())) {
            throw ApiExceptions.notFound();
        }
        return toPublicView(market);
    }

    private void applyCommand(FoodMarket market, String command, String organizerRef, LocalDateTime now) {
        switch (command) {
            case "APPLICATION_OPEN" -> {
                if (!"CREATED_NOT_OPEN".equals(market.getSlice1LifecycleStatus())
                        || "OPEN".equals(market.getSlice1ApplicationStatus())) {
                    throw ApiExceptions.businessPrecondition("MARKET_APPLICATION_OPEN_NOT_ALLOWED");
                }
                requireApprovedCertification(organizerRef);
                if (reviewerAssignmentMapper.selectCurrentByMarket(market.getId(), market.getOrganizerId()) == null) {
                    throw ApiExceptions.reviewerNotAuthorized();
                }
                market.setSlice1ApplicationStatus("OPEN");
            }
            case "APPLICATION_STOP" -> {
                if (!"CREATED_NOT_OPEN".equals(market.getSlice1LifecycleStatus())
                        || !"OPEN".equals(market.getSlice1ApplicationStatus())) {
                    throw ApiExceptions.businessPrecondition("MARKET_APPLICATION_STOP_NOT_ALLOWED");
                }
                market.setSlice1ApplicationStatus("STOPPED");
            }
            case "READY_TO_START" -> {
                if (!"CREATED_NOT_OPEN".equals(market.getSlice1LifecycleStatus())
                        || !"STOPPED".equals(market.getSlice1ApplicationStatus())) {
                    throw ApiExceptions.businessPrecondition("MARKET_READY_TO_START_NOT_ALLOWED");
                }
                requireApprovedCertification(organizerRef);
                market.setSlice1LifecycleStatus("WAITING_TO_START");
            }
            case "START" -> {
                if (!"WAITING_TO_START".equals(market.getSlice1LifecycleStatus())) {
                    throw ApiExceptions.businessPrecondition("MARKET_START_NOT_ALLOWED");
                }
                market.setSlice1LifecycleStatus("STARTED");
                market.setSlice1FactStartedAt(now);
            }
            case "FACT_END" -> {
                if (!"STARTED".equals(market.getSlice1LifecycleStatus())) {
                    throw ApiExceptions.businessPrecondition("MARKET_FACT_END_NOT_ALLOWED");
                }
                market.setSlice1LifecycleStatus("FACT_ENDED");
                market.setSlice1FactEndedAt(now);
            }
            case "CANCEL" -> {
                if (!Set.of("CREATED_NOT_OPEN", "WAITING_TO_START").contains(market.getSlice1LifecycleStatus())) {
                    throw ApiExceptions.businessPrecondition("MARKET_CANCEL_NOT_ALLOWED");
                }
                market.setSlice1LifecycleStatus("CANCELED");
            }
            case "TERMINATE" -> {
                if (!"STARTED".equals(market.getSlice1LifecycleStatus())) {
                    throw ApiExceptions.businessPrecondition("MARKET_TERMINATE_NOT_ALLOWED");
                }
                market.setSlice1LifecycleStatus("TERMINATED");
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

    private MarketViews.Market toView(FoodMarket market, String organizerRef) {
        MarketApplicationPolicy policy = policyMapper.selectByMarketRef(market.getMarketRef());
        var assignment = reviewerAssignmentMapper.selectCurrentByMarket(market.getId(), market.getOrganizerId());
        return new MarketViews.Market(market.getMarketRef(), organizerRef, market.getSlice1DisplayName(),
                market.getSlice1CategoryCode(), market.getSlice1RegionCode(), market.getSlice1VenueSummary(),
                market.getSlice1PlannedStartAt(), market.getSlice1PlannedEndAt(), market.getSlice1FactStartedAt(),
                market.getSlice1FactEndedAt(), market.getSlice1LifecycleStatus(), market.getSlice1ApplicationStatus(),
                market.getSlice1PublicStatus(), Boolean.TRUE.equals(market.getSlice1DemoDataFlag()),
                value(market.getSlice1MarketVersion()), assignment == null ? "UNASSIGNED" : "ASSIGNED",
                toPolicyView(policy));
    }

    private MarketViews.PublicMarket toPublicView(FoodMarket market) {
        return new MarketViews.PublicMarket(market.getMarketRef(), market.getSlice1DisplayName(),
                market.getSlice1CategoryCode(), market.getSlice1RegionCode(), market.getSlice1VenueSummary(),
                market.getSlice1PlannedStartAt(), market.getSlice1PlannedEndAt(),
                Boolean.TRUE.equals(market.getSlice1DemoDataFlag()));
    }

    private MarketViews.ApplicationPolicy toPolicyView(MarketApplicationPolicy policy) {
        if (policy == null) {
            return null;
        }
        return new MarketViews.ApplicationPolicy(policy.getPolicyRef(), fromJson(policy.getConditionCodes()),
                fromJson(policy.getMaterialCategoryCodes()), value(policy.getPolicyVersion()));
    }

    private FoodMarket requireSlice1(FoodMarket market) {
        if (market == null || market.getSlice1LifecycleStatus() == null) {
            throw ApiExceptions.notFound();
        }
        return market;
    }

    private void requireApprovedCertification(String organizerRef) {
        OrganizerCertificationCurrent current = certificationCurrentMapper.selectByOrganizerRef(organizerRef);
        if (current == null || !"APPROVED_VALID".equals(current.getCurrentEffectStatus())) {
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
                LocalDateTime.now().minusDays(7));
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
