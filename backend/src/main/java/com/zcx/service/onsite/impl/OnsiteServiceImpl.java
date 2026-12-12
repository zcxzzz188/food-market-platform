package com.zcx.service.onsite.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.exception.BusinessException;
import com.zcx.common.exception.ErrorCode;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.dto.onsite.OnsiteRequests;
import com.zcx.domain.entity.admission.AdmissionRecords.Application;
import com.zcx.domain.entity.market.FoodMarket;
import com.zcx.domain.entity.onsite.OnsiteRecords.*;
import com.zcx.domain.vo.admission.AdmissionViews;
import com.zcx.domain.vo.onsite.OnsiteViews;
import com.zcx.mapper.admission.ActivityAdmissionMapper;
import com.zcx.mapper.market.FoodMarketMapper;
import com.zcx.mapper.merchant.MerchantCertificationQueryMapper;
import com.zcx.mapper.onsite.OnsiteMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ScopeGuard;
import com.zcx.service.ServiceResult;
import com.zcx.service.admission.ActivityAdmissionService;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.notice.NoticeService;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.notice.TodoService;
import com.zcx.service.objectstorage.PrivateObjectStore;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Lazy
@RequiredArgsConstructor
public class OnsiteServiceImpl implements com.zcx.service.onsite.OnsiteService {
    private static final String LOOKUP_NOTICE =
            "扫码或查找仅用于快速定位商户记录，不取代到场状态与服务端当前资格实时核对。";

    private final OnsiteMapper mapper;
    private final ActivityAdmissionMapper admissions;
    private final ActivityAdmissionService admissionService;
    private final FoodMarketMapper markets;
    private final MerchantCertificationQueryMapper merchants;
    private final ScopeGuard scope;
    private final IdempotencyGuard idempotency;
    private final ExternalRefGenerator refs;
    private final RequiredAuditService audits;
    private final TodoService todos;
    private final PostCommitSupportService notifications;
    private final ObjectProvider<PrivateObjectStore> objects;
    private final ObjectMapper json;

    public static class ExecutionRejected extends BusinessException {
        public ExecutionRejected() { super(ErrorCode.ONSITE_RECHECK_REQUIRED); }
    }

    @Override
    @Transactional(readOnly = true)
    public List<OnsiteViews.AccessibleMarket> accessibleMarkets(SecurityPrincipal p) {
        ScopeGuard.RoleContext roleCtx = scope.resolveRole(p.accountId());
        boolean organizerAdmin = RoleCodes.ORGANIZER_ADMIN.equals(roleCtx.roleCode());
        boolean organizerStaff = RoleCodes.ORGANIZER_STAFF.equals(roleCtx.roleCode());
        if (!organizerAdmin && !organizerStaff) {
            throw ApiExceptions.forbidden();
        }
        Long organizerId = roleCtx.currentMembers().get(0).getOrganizerId();
        return mapper.accessibleMarkets(organizerId, p.accountId(), organizerAdmin, now()).stream()
                .map(m -> new OnsiteViews.AccessibleMarket(
                        m.getMarketRef(),
                        m.getDisplayName(),
                        m.getVenueSummary(),
                        m.getLifecycleStatus(),
                        m.getPlannedStartAt(),
                        m.getPlannedEndAt(),
                        m.getParticipationCount() == null ? 0 : m.getParticipationCount(),
                        m.getCheckedInCount() == null ? 0 : m.getCheckedInCount(),
                        m.getOpenRectificationCount() == null ? 0 : m.getOpenRectificationCount()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<OnsiteViews.AllocationCandidate> allocationCandidates(SecurityPrincipal p, String marketRef) {
        Long marketId = scope.requireMarketAccess(p, marketRef, "ONSITE_OPERATION_ASSIST").market().getId();
        return mapper.allocationCandidates(marketId).stream()
                .map(c -> new OnsiteViews.AllocationCandidate(
                        c.getApplicationRef(),
                        c.getMerchantRef(),
                        c.getMerchantName(),
                        c.getMerchantTypeCode(),
                        c.getDecisionRef(),
                        c.getOnsiteRef(),
                        c.getOnsiteVersion() == null ? 0L : c.getOnsiteVersion()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public OnsiteViews.LookupResult lookup(SecurityPrincipal p, String marketRef, String code) {
        Long marketId = scope.requireMarketAccess(p, marketRef, "ONSITE_OPERATION_ASSIST").market().getId();
        String raw = code == null ? "" : code.trim();
        if (raw.isEmpty()) {
            throw ApiExceptions.validation("请输入摊位号、商户名或扫描入场定位码。");
        }
        String normalized = raw.toUpperCase(Locale.ROOT).startsWith("ONS:") ? raw.substring(4).trim() : raw;
        LocalDateTime verifiedAt = now();
        Participation matched = mapper.lookupParticipation(marketId, normalized, asciiOnlyOrNull(normalized));
        if (matched == null) {
            return new OnsiteViews.LookupResult(false, "NONE", LOOKUP_NOTICE, verifiedAt, null);
        }
        String matchedBy = matched.getOnsiteRef().equals(normalized) ? "CHECKIN_CODE"
                : (matched.getAllocation() != null && normalized.equalsIgnoreCase(matched.getAllocation().getBoothCode())
                ? "BOOTH_CODE" : "KEYWORD");
        return new OnsiteViews.LookupResult(true, matchedBy, LOOKUP_NOTICE, verifiedAt, view(matched, verifiedAt));
    }

    @Override
    @Transactional(readOnly = true)
    public OnsiteViews.Policy policy(SecurityPrincipal p, String marketRef) {
        scope.requireMarketAccess(p, marketRef, "ONSITE_OPERATION_ASSIST");
        Policy policy = mapper.policy(marketRef, false);
        if (policy == null) { throw ApiExceptions.notFound(); }
        return policyView(policy);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<OnsiteViews.Policy> setPolicy(SecurityPrincipal p, String marketRef, OnsiteRequests.DeadlinePolicy r, String key) {
        ScopeGuard.MarketScope access = scope.requireMarketAdmin(p, marketRef); FoodMarket market = market(marketRef);
        IdempotencyGuard.Decision idem = begin(p, marketRef, "DEADLINE_POLICY", key, r);
        Policy old = mapper.policy(marketRef, true);
        if (idem.replayed()) { return new ServiceResult<>(policyView(old), true); }
        active(market); notClosedOut(marketRef);
        expected(old == null ? 0L : old.getVersion(), r.expectedVersion());
        allowed(r.deadlineLimitAt().isAfter(now()));
        Policy item = new Policy(); item.setMarketRef(marketRef); item.setDeadlineLimitAt(r.deadlineLimitAt());
        item.setUpdatedByAccountId(p.accountId()); item.setVersion(old == null ? 0L : old.getVersion() + 1);
        changed(old == null ? mapper.insertPolicy(item) : mapper.updatePolicy(item, old.getVersion()));
        audit(p, access.market().getOrganizerId(), access.market().getId(), "ONSITE_DEADLINE_POLICY_SET", "FOOD_MARKET", marketRef,
                "previous=" + (old == null ? "none" : old.getDeadlineLimitAt()) + ";limit=" + r.deadlineLimitAt() + ";" + r.reasonSummary(), idem);
        return new ServiceResult<>(policyView(item), false);
    }

    @Override
    @Transactional(readOnly = true)
    public OnsiteViews.Page<OnsiteViews.Booth> booths(SecurityPrincipal p, String marketRef, OnsiteRequests.Query q) {
        Long id = scope.requireMarketAccess(p, marketRef, "ONSITE_OPERATION_ASSIST").market().getId();
        return page(q, () -> mapper.booths(id), this::boothView);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<OnsiteViews.Booth> createBooth(SecurityPrincipal p, String marketRef, OnsiteRequests.Booth r, String key) {
        FoodMarket market = scope.requireMarketAdmin(p, marketRef).market(); active(market(marketRef));
        IdempotencyGuard.Decision idem = begin(p, marketRef, "BOOTH_CREATE", key, r);
        if (idem.replayed()) { return new ServiceResult<>(boothView(mapper.booth(idem.previous().getResultResourceRef())), true); }
        Booth item = new Booth(); item.setBoothRef(refs.generate("bth")); item.setMarketId(market.getId()); item.setMarketRef(marketRef);
        item.setCode(r.code()); item.setLabel(r.label()); item.setCreatedByAccountId(p.accountId()); item.setCreatedAt(now()); changed(mapper.insertBooth(item));
        audit(p, market.getOrganizerId(), market.getId(), "ONSITE_BOOTH_CREATED", "ONSITE_BOOTH", item.getBoothRef(), r.label(), idem);
        return new ServiceResult<>(boothView(item), false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class, noRollbackFor = ExecutionRejected.class)
    public ServiceResult<OnsiteViews.Participation> allocate(SecurityPrincipal p, String appRef, OnsiteRequests.Allocate r, String key) {
        Application app = admissions.selectApplication(appRef, false);
        if (app == null) { throw ApiExceptions.notFound(); }
        scope.requireMarketAccess(p, app.getMarketRef(), "ONSITE_OPERATION_ASSIST"); FoodMarket market = market(app.getMarketRef()); active(market);
        IdempotencyGuard.Decision idem = begin(p, appRef, "ALLOCATE", key, r);
        Participation site = mapper.byApplication(app.getId());
        if (idem.replayed()) { return result(site, true); }
        expected(site == null ? 0L : site.getVersion(), r.expectedVersion());
        AdmissionViews.Application checked = admissionService.checkBeforeExecution(p, appRef);
        if (!executable(checked)) {
            if (site != null) { synchronize(site, p, checked); save(site); }
            throw new ExecutionRejected();
        }
        if (site == null) {
            site = new Participation(); site.setOnsiteRef(refs.generate("ons")); site.setApplicationId(app.getId());
            site.setOrganizerId(app.getOrganizerId()); site.setMarketId(app.getMarketId()); site.setCreatedAt(now()); changed(mapper.insertParticipation(site));
            site = mapper.byApplication(app.getId());
        }
        allowed(mapper.currentAllocation(site.getId()) == null);
        Booth booth = assign(site, p, r, checked);
        save(site);
        audit(site, p, "ONSITE_BOOTH_ALLOCATED", r.reasonSummary(), idem);
        notifyMerchant(site, "BOOTH:" + site.getOnsiteRef() + ":v" + site.getVersion(),
                "ONSITE_BOOTH_ALLOCATED",
                "报名获准与摊位号已分配：" + booth.getCode(),
                "您参加的市集（" + marketDisplayName(market) + "）已分配摊位 " + booth.getCode() + "（" + booth.getLabel()
                        + "），计划开市时间：" + market.getPlannedStartAt() + "，请按时到场配合核验。",
                p.accountId(), null);
        return result(site, false);
    }

    @Override
    @Transactional(readOnly = true)
    public OnsiteViews.Participation get(SecurityPrincipal p, String ref) { return view(access(p, ref, false, false)); }

    @Override
    @Transactional(readOnly = true)
    public OnsiteViews.Page<OnsiteViews.Participation> mine(SecurityPrincipal p, OnsiteRequests.Query q) {
        if (!"FOOD_MERCHANT".equals(role(p))) { throw ApiExceptions.forbidden(); }
        return page(q, () -> mapper.participationsOwned(p.accountId()), this::view);
    }

    @Override
    @Transactional(readOnly = true)
    public OnsiteViews.Page<OnsiteViews.Participation> list(SecurityPrincipal p, String marketRef, OnsiteRequests.ParticipationQuery q) {
        Long id = scope.requireMarketAccess(p, marketRef, "ONSITE_OPERATION_ASSIST").market().getId();
        String keyword = q.keyword() == null || q.keyword().isBlank() ? null : q.keyword().trim();
        String asciiKeyword = asciiOnlyOrNull(keyword);
        String stage = q.stage() == null || q.stage().isBlank() ? null : q.stage().trim();
        return page(new OnsiteRequests.Query(q.pageNum(), q.pageSize()),
                () -> mapper.participationsFiltered(id, keyword, asciiKeyword, stage), this::view);
    }

    /** 仅当输入为可打印纯 ASCII 时才匹配 ascii_bin 引用列，避免中文搜索触发 MySQL 1267 字符集冲突。 */
    private static String asciiOnlyOrNull(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < 0x20 || ch > 0x7E) {
                return null;
            }
        }
        return value;
    }

    @Override
    @Transactional(rollbackFor = Exception.class, noRollbackFor = ExecutionRejected.class)
    public ServiceResult<OnsiteViews.Participation> adjust(SecurityPrincipal p, String ref, OnsiteRequests.Allocate r, String key) {
        Participation site = access(p, ref, true, true); IdempotencyGuard.Decision idem = begin(p, ref, "ADJUST", key, r);
        if (idem.replayed()) { return result(site, true); } expected(site.getVersion(), r.expectedVersion());
        FoodMarket market = market(site.getMarketRef()); active(market);
        AdmissionViews.Application checked = guard(site, p);
        Allocation previous = mapper.currentAllocation(site.getId()); allowed(previous != null && !previous.getBoothRef().equals(r.boothRef()));
        changed(mapper.retireAllocation(site.getId()));
        Booth booth = assign(site, p, r, checked);
        fact(site, p, null, "BOOTH_ADJUSTED_FROM", Map.of("previousAllocationRef", previous.getAllocationRef(), "previousBoothRef", previous.getBoothRef()), List.of(), now());
        save(site); audit(site, p, "ONSITE_BOOTH_ADJUSTED", r.reasonSummary(), idem);
        notifyMerchant(site, "BOOTH_ADJUST:" + site.getOnsiteRef() + ":v" + site.getVersion(),
                "ONSITE_BOOTH_ALLOCATED",
                "市集摊位已调整为：" + booth.getCode(),
                "您在市集（" + marketDisplayName(market) + "）的摊位已调整为 " + booth.getCode() + "（" + booth.getLabel() + "），请注意查看最新位置。",
                p.accountId(), null);
        return result(site, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<OnsiteViews.Participation> release(SecurityPrincipal p, String ref, OnsiteRequests.Command r, String key) {
        Participation site = access(p, ref, true, true); IdempotencyGuard.Decision idem = begin(p, ref, "RELEASE", key, r);
        if (idem.replayed()) { return result(site, true); } expected(site.getVersion(), r.expectedVersion()); active(market(site.getMarketRef()));
        allowed(!Boolean.TRUE.equals(site.getAttended()));
        Allocation allocation = mapper.currentAllocation(site.getId()); allowed(allocation != null);
        changed(mapper.retireAllocation(site.getId())); site.setAllocationStatus("RELEASED");
        fact(site, p, null, "BOOTH_RELEASED", Map.of("allocationRef", allocation.getAllocationRef(), "reasonSummary", r.reasonSummary()), List.of(), now());
        save(site); audit(site, p, "ONSITE_BOOTH_RELEASED", r.reasonSummary(), idem); return result(site, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<OnsiteViews.Participation> check(SecurityPrincipal p, String ref, OnsiteRequests.Command r, String key) {
        Participation site = access(p, ref, true, true); IdempotencyGuard.Decision idem = begin(p, ref, "CHECK", key, r);
        if (idem.replayed()) { return result(site, true); } expected(site.getVersion(), r.expectedVersion());
        active(market(site.getMarketRef())); notClosedOut(site.getMarketRef());
        AdmissionViews.Application checked = admissionService.checkBeforeExecution(p, site.getApplicationRef()); synchronize(site, p, checked);
        if (executable(checked) && mapper.currentAllocation(site.getId()) != null) {
            site.setAllocationStatus("ASSIGNED");
            if ("PAUSED_QUALIFICATION".equals(site.getAttendanceStatus())) { site.setAttendanceStatus("NOT_CHECKED"); }
        }
        fact(site, p, null, "ELIGIBILITY_RECHECKED", Map.of("reasonSummary", r.reasonSummary(), "basisReason", site.getBasisReason()), List.of(), now());
        save(site); audit(site, p, "ONSITE_ELIGIBILITY_RECHECKED", r.reasonSummary(), idem); return result(site, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class, noRollbackFor = ExecutionRejected.class)
    public ServiceResult<OnsiteViews.Participation> attend(SecurityPrincipal p, String ref, OnsiteRequests.Attendance r, String key) {
        Participation site = access(p, ref, true, true); IdempotencyGuard.Decision idem = begin(p, ref, "ATTEND", key, r);
        if (idem.replayed()) { return result(site, true); } expected(site.getVersion(), r.expectedVersion());
        FoodMarket market = market(site.getMarketRef()); started(market);
        allowed(!site.getAttended() && Set.of("NOT_CHECKED", "EXCEPTION", "PAUSED_QUALIFICATION").contains(site.getAttendanceStatus()));
        allowed(!"PAUSED_QUALIFICATION".equals(site.getAttendanceStatus())
                || !Set.of("MANUAL_MISSING", "OFFLINE_PENDING").contains(r.kindCode()));
        Allocation allocation = mapper.currentAllocation(site.getId()); allowed(allocation != null); past(r.occurredAt());
        if (!Set.of("MANUAL_MISSING", "OFFLINE_PENDING").contains(r.kindCode())) { guard(site, p); }
        if ("NO_SHOW".equals(r.kindCode())) { allowed(!now().isBefore(market.getPlannedEndAt())); }
        String state = switch (r.kindCode()) {
            case "NORMAL" -> "CHECKED_IN"; case "MANUAL_MISSING" -> "MANUAL_PENDING";
            case "OFFLINE_PENDING" -> "OFFLINE_PENDING"; case "LATE_PENDING" -> "LATE_PENDING"; default -> "NO_SHOW";
        };
        site.setAttendanceStatus(state); site.setAttended("CHECKED_IN".equals(state));
        fact(site, p, null, "ATTENDANCE_RECORDED", Map.of("kindCode", r.kindCode(), "basisSummary", r.basisSummary(), "stateCode", state,
                "allocationRef", allocation.getAllocationRef(), "listDecisionRef", allocation.getDecisionRef()), List.of(), r.occurredAt());
        if ("MANUAL_PENDING".equals(state) || "OFFLINE_PENDING".equals(state) || "LATE_PENDING".equals(state)) {
            hostTodo(site, p, "ATTENDANCE", site.getVersion() + 1, "到场事实等待核对；未确认前不放行经营", null);
        }
        save(site); audit(site, p, "ONSITE_ATTENDANCE_RECORDED", r.basisSummary(), idem); return result(site, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class, noRollbackFor = ExecutionRejected.class)
    public ServiceResult<OnsiteViews.Participation> confirmAttendance(SecurityPrincipal p, String ref, OnsiteRequests.AttendanceConfirmation r, String key) {
        Participation site = access(p, ref, true, true);
        if ("MANUAL_PENDING".equals(site.getAttendanceStatus())) { scope.requireMarketAdmin(p, site.getMarketRef()); }
        IdempotencyGuard.Decision idem = begin(p, ref, "ATTEND_CONFIRM", key, r);
        if (idem.replayed()) { return result(site, true); } expected(site.getVersion(), r.expectedVersion()); started(market(site.getMarketRef()));
        allowed(Set.of("MANUAL_PENDING", "OFFLINE_PENDING", "LATE_PENDING").contains(site.getAttendanceStatus()));
        String previous = site.getAttendanceStatus();
        if ("CONFIRM".equals(r.conclusionCode())) { guard(site, p); allowed(mapper.currentAllocation(site.getId()) != null); site.setAttendanceStatus("MANUAL_PENDING".equals(previous) ? "MANUAL_CONFIRMED" : "CHECKED_IN"); site.setAttended(true); }
        else { site.setAttendanceStatus("EXCEPTION"); }
        fact(site, p, null, "ATTENDANCE_CONFIRMED", Map.of("previousState", previous, "conclusionCode", r.conclusionCode(), "reasonSummary", r.reasonSummary()), List.of(), now());
        mapper.settleTodos("ONSITE:" + site.getOnsiteRef() + ":ATTENDANCE:", p.accountId());
        save(site); audit(site, p, "ONSITE_ATTENDANCE_CONFIRMED", r.reasonSummary(), idem); return result(site, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<OnsiteViews.Participation> disposition(SecurityPrincipal p, String ref, OnsiteRequests.Disposition r, String key) {
        Participation site = access(p, ref, true, true); IdempotencyGuard.Decision idem = begin(p, ref, "DISPOSITION", key, r);
        if (idem.replayed()) { return result(site, true); } expected(site.getVersion(), r.expectedVersion());
        allowed(site.getAttended()); started(market(site.getMarketRef()));
        AdmissionViews.Application checked = admissionService.checkBeforeExecution(p, site.getApplicationRef()); synchronize(site, p, checked);
        if ("CONTINUE".equals(r.conclusionCode())) {
            allowed(currentDecision(checked) != null && "ALLOW".equals(currentDecision(checked).conclusionCode()));
            if (Set.of("PAUSE", "CANNOT_CONTINUE").contains(site.getOperatingDisposition())) { allowed(executable(checked)); }
        }
        site.setOperatingDisposition(r.conclusionCode());
        fact(site, p, null, "HUMAN_ONSITE_DISPOSITION", Map.of("conclusionCode", r.conclusionCode(), "reasonSummary", r.reasonSummary(), "basisReason", site.getBasisReason(), "qualificationBlocked", site.getQualificationBlocked()), List.of(), now());
        save(site); audit(site, p, "ONSITE_HUMAN_DISPOSITION", r.reasonSummary(), idem); return result(site, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<OnsiteViews.Inspection> inspect(SecurityPrincipal p, String ref, OnsiteRequests.Inspection r, String key) {
        Participation site = access(p, ref, true, true); IdempotencyGuard.Decision idem = begin(p, ref, "INSPECT", key, r);
        if (idem.replayed()) { return new ServiceResult<>(inspectionView(mapper.inspection(idem.previous().getResultResourceRef())), true); }
        expected(site.getVersion(), r.expectedVersion()); allowed(site.getAttended()); started(market(site.getMarketRef())); past(r.occurredAt());
        // 已签到的客观事实仍可记录；资格异常绝不自动停业或抹掉原决定。
        synchronize(site, p, admissionService.checkBeforeExecution(p, site.getApplicationRef()));
        Fact fact = fact(site, p, null, "INSPECTION_RECORDED", r, r.fileRefs(), r.occurredAt());
        Inspection item = new Inspection(); item.setInspectionRef(refs.generate("insp")); item.setOnsiteId(site.getId()); item.setOnsiteRef(ref);
        item.setOutcomeCode(r.outcomeCode()); item.setFactsSummary(r.factsSummary()); item.setFactRef(fact.getFactRef()); item.setOccurredAt(r.occurredAt()); changed(mapper.insertInspection(item));
        save(site); audit(p, site.getOrganizerId(), site.getMarketId(), "ONSITE_INSPECTION_RECORDED", "ONSITE_INSPECTION", item.getInspectionRef(), r.outcomeCode(), idem);
        return new ServiceResult<>(inspectionView(item), false);
    }

    @Override
    @Transactional(readOnly = true)
    public OnsiteViews.Page<OnsiteViews.Inspection> inspections(SecurityPrincipal p, String ref, OnsiteRequests.Query q) {
        Participation site = access(p, ref, false, false); return page(q, () -> mapper.inspections(site.getId()), this::inspectionView);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<OnsiteViews.Rectification> rectify(SecurityPrincipal p, String inspectionRef, OnsiteRequests.Rectification r, String key) {
        Inspection inspection = mapper.inspection(inspectionRef); if (inspection == null) { throw ApiExceptions.notFound(); }
        Participation site = access(p, inspection.getOnsiteRef(), true, true); IdempotencyGuard.Decision idem = begin(p, inspectionRef, "RECTIFY", key, r);
        if (idem.replayed()) { return new ServiceResult<>(rectificationView(mapper.rectification(idem.previous().getResultResourceRef(), false)), true); }
        rectificationAllowed(site.getMarketRef());
        expected(site.getVersion(), r.expectedVersion()); allowed("ABNORMAL".equals(inspection.getOutcomeCode()));
        String boundarySource = due(site, r.dueAt());
        Rectification item = new Rectification(); item.setRectificationRef(refs.generate("rect")); item.setInspectionId(inspection.getId());
        item.setInspectionRef(inspectionRef); item.setOnsiteId(site.getId()); item.setOnsiteRef(site.getOnsiteRef()); item.setRequirementSummary(r.requirementSummary());
        item.setEvidenceRequired(r.evidenceRequired()); item.setDueAt(r.dueAt()); changed(mapper.insertRectification(item));
        item = mapper.rectification(item.getRectificationRef(), true);
        Map<String, Object> factPayload = new LinkedHashMap<>();
        factPayload.put("requirementSummary", r.requirementSummary());
        factPayload.put("evidenceRequired", r.evidenceRequired());
        factPayload.put("dueAt", r.dueAt().toString());
        factPayload.put("deadlineBoundarySource", boundarySource);
        if (r.relativePresetCode() != null) {
            factPayload.put("relativePresetCode", r.relativePresetCode());
        }
        fact(site, p, item, "RECTIFICATION_REQUIRED", factPayload, List.of(), now());
        save(site);
        audit(p, site.getOrganizerId(), site.getMarketId(), "ONSITE_RECTIFICATION_REQUIRED", "ONSITE_RECTIFICATION", item.getRectificationRef(), r.requirementSummary(), idem);
        merchantTodo(site, item, p); return new ServiceResult<>(rectificationView(item), false);
    }

    @Override
    @Transactional(readOnly = true)
    public OnsiteViews.Rectification rectification(SecurityPrincipal p, String ref) {
        Rectification item = caseRecord(ref); access(p, item.getOnsiteRef(), false, false); return rectificationView(item);
    }

    @Override
    @Transactional(readOnly = true)
    public OnsiteViews.Page<OnsiteViews.Rectification> rectifications(SecurityPrincipal p, String ref, OnsiteRequests.Query q) {
        Participation site = access(p, ref, false, false); return page(q, () -> mapper.rectifications(site.getId()), this::rectificationView);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<OnsiteViews.Rectification> submit(SecurityPrincipal p, String ref, OnsiteRequests.Submission r, String key) {
        Rectification found = caseRecord(ref); Participation site = access(p, found.getOnsiteRef(), true, false);
        if (!"FOOD_MERCHANT".equals(role(p)) || !site.getMerchantAccountId().equals(p.accountId())) { throw ApiExceptions.forbidden(); }
        var merchant = merchants.selectMerchantByAccountForUpdate(p.accountId());
        allowed(merchant != null && "REGISTRATION_COMPLETED".equals(merchant.getRegistrationStatusCode()));
        Rectification item = mapper.rectification(ref, true); IdempotencyGuard.Decision idem = begin(p, ref, "SUBMIT", key, r);
        if (idem.replayed()) { return new ServiceResult<>(rectificationView(item), true); } expected(item.getVersion(), r.expectedVersion()); open(item);
        rectificationAllowed(site.getMarketRef());
        if (!Set.of("WAITING_MERCHANT", "CONTINUE_RECTIFICATION").contains(item.getStateCode())
                && !("WAITING_RECHECK".equals(item.getStateCode()) && !Boolean.TRUE.equals(item.getEvidenceComplete())
                && r.fileRefs() != null && !r.fileRefs().isEmpty())) {
            throw ApiExceptions.businessPrecondition("RECTIFICATION_NOT_ALLOWED");
        }
        Fact fact = fact(site, p, item, "MERCHANT_RECTIFICATION_SUBMITTED", r, r.fileRefs(), now());
        item.setLatestSubmissionRef(fact.getFactRef()); item.setEvidenceComplete(!item.getEvidenceRequired() || !r.fileRefs().isEmpty()); item.setStateCode("WAITING_RECHECK");
        save(item); settle(item, p); hostTodo(site, p, ref, item.getVersion(), "整改说明已提交，须人工复查；缺证据仍保留等待复查", item.getDueAt());
        audit(p, site.getOrganizerId(), site.getMarketId(), "ONSITE_RECTIFICATION_SUBMITTED", "ONSITE_RECTIFICATION", ref, r.explanation(), idem);
        return new ServiceResult<>(rectificationView(item), false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<OnsiteViews.Rectification> review(SecurityPrincipal p, String ref, OnsiteRequests.Review r, String key) {
        Rectification found = caseRecord(ref); Participation site = access(p, found.getOnsiteRef(), true, true); Rectification item = mapper.rectification(ref, true);
        IdempotencyGuard.Decision idem = begin(p, ref, "REVIEW", key, r);
        if (idem.replayed()) { return new ServiceResult<>(rectificationView(item), true); } expected(item.getVersion(), r.expectedVersion());
        rectificationAllowed(site.getMarketRef());
        allowed("WAITING_RECHECK".equals(item.getStateCode()) && item.getLatestSubmissionRef() != null);
        String effective = !item.getEvidenceComplete() ? "WAITING_EVIDENCE" : r.conclusionCode();
        Fact fact = fact(site, p, item, "RECTIFICATION_REVIEWED", Map.of("requestedConclusion", r.conclusionCode(), "effectiveConclusion", effective,
                "submissionRef", item.getLatestSubmissionRef(), "reasonSummary", r.reasonSummary()), List.of(), now());
        item.setLatestReviewRef(fact.getFactRef());
        if (item.getEvidenceComplete()) { item.setStateCode("CLOSE".equals(effective) ? "CLOSED" : "CONTINUE_RECTIFICATION"); }
        save(item); settle(item, p);
        if ("CONTINUE_RECTIFICATION".equals(item.getStateCode())) { merchantTodo(site, item, p); }
        else if (!"CLOSED".equals(item.getStateCode())) { hostTodo(site, p, ref, item.getVersion(), "必要证据尚缺，继续等待人工复查", item.getDueAt()); }
        audit(p, site.getOrganizerId(), site.getMarketId(), "ONSITE_RECTIFICATION_REVIEWED", "ONSITE_RECTIFICATION", ref, effective + ":" + r.reasonSummary(), idem);
        String reviewTitle = "CLOSED".equals(item.getStateCode()) ? "现场整改复查通过并已关闭" : "现场整改复查结果已更新";
        String reviewMsg = "CLOSED".equals(item.getStateCode())
                ? "您的现场整改（" + ref + "）经人工复查已通过并关闭；原巡查事实留档保留。"
                : "您的现场整改（" + ref + "）复查结果：" + r.reasonSummary() + "，请按要求继续完善。";
        notifyMerchant(site, item.getRectificationRef() + ":REVIEW:" + item.getVersion(),
                "ONSITE_RECTIFICATION_REVIEWED", reviewTitle, reviewMsg, p.accountId(),
                "CLOSED".equals(item.getStateCode()) ? null : item.getDueAt());
        return new ServiceResult<>(rectificationView(item), false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<OnsiteViews.Rectification> deadline(SecurityPrincipal p, String ref, OnsiteRequests.Deadline r, String key) {
        Rectification found = caseRecord(ref); Participation site = access(p, found.getOnsiteRef(), true, true); Rectification item = mapper.rectification(ref, true);
        IdempotencyGuard.Decision idem = begin(p, ref, "DEADLINE", key, r);
        if (idem.replayed()) { return new ServiceResult<>(rectificationView(item), true); } expected(item.getVersion(), r.expectedVersion()); open(item);
        rectificationAllowed(site.getMarketRef());
        String boundarySource = due(site, r.dueAt());
        fact(site, p, item, "RECTIFICATION_DEADLINE_CHANGED", Map.of("previousDueAt", item.getDueAt(), "dueAt", r.dueAt(),
                "reasonSummary", r.reasonSummary(), "deadlineBoundarySource", boundarySource), List.of(), now());
        item.setDueAt(r.dueAt()); save(item); settle(item, p);
        if ("WAITING_RECHECK".equals(item.getStateCode())) { hostTodo(site, p, ref, item.getVersion(), "整改等待复查，期限已由有权人员调整", item.getDueAt()); }
        else { merchantTodo(site, item, p); }
        audit(p, site.getOrganizerId(), site.getMarketId(), "ONSITE_RECTIFICATION_DEADLINE_CHANGED", "ONSITE_RECTIFICATION", ref, r.reasonSummary(), idem);
        return new ServiceResult<>(rectificationView(item), false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<OnsiteViews.ReminderBatchResult> sendEntryReminders(SecurityPrincipal p,
                                                                             String marketRef,
                                                                             OnsiteRequests.ReminderRequest r,
                                                                             String key) {
        ScopeGuard.MarketScope access = scope.requireMarketAccess(p, marketRef, "ONSITE_OPERATION_ASSIST");
        FoodMarket market = market(marketRef);
        active(market);
        IdempotencyGuard.Decision idem = begin(p, marketRef, "ENTRY_REMINDER", key, r == null ? "" : r);
        List<Participation> list = mapper.participations(access.market().getId());
        List<String> targets = new ArrayList<>();
        int skipped = 0;
        for (Participation site : list) {
            if (site.getAllocation() != null && !Boolean.TRUE.equals(site.getAttended()) && !Boolean.TRUE.equals(site.getQualificationBlocked())) {
                targets.add(site.getOnsiteRef());
            } else {
                skipped++;
            }
        }
        if (idem.replayed()) {
            return new ServiceResult<>(new OnsiteViews.ReminderBatchResult(marketRef, targets.size(), skipped, targets), true);
        }
        String extra = r == null || r.note() == null || r.note().isBlank() ? "" : " 补充提示：" + r.note().trim();
        String batchToken = idem.keyHash().substring(0, 12);
        for (Participation site : list) {
            if (site.getAllocation() != null && !Boolean.TRUE.equals(site.getAttended()) && !Boolean.TRUE.equals(site.getQualificationBlocked())) {
                String boothDesc = site.getAllocation().getBoothCode() + "（" + site.getAllocation().getBoothLabel() + "）";
                String summary = "市集「" + marketDisplayName(market) + "」即将开市，您的摊位为 " + boothDesc
                        + "，地点：" + market.getVenueSummary()
                        + "，计划开市：" + market.getPlannedStartAt() + "，请按时到场核验签到。" + extra;
                notifyMerchant(site, "ENTRY:" + site.getOnsiteRef() + ":" + batchToken,
                        "PRE_EVENT_ENTRY_REMINDER",
                        "活动前入场提醒：" + marketDisplayName(market),
                        summary, p.accountId(), market.getPlannedStartAt());
            }
        }
        audit(p, access.market().getOrganizerId(), access.market().getId(),
                "ONSITE_ENTRY_REMINDERS_SENT", "FOOD_MARKET", marketRef,
                "sent=" + targets.size() + ";skipped=" + skipped, idem);
        return new ServiceResult<>(new OnsiteViews.ReminderBatchResult(marketRef, targets.size(), skipped, targets), false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<OnsiteViews.DueReminderResult> sendDueReminder(SecurityPrincipal p,
                                                                        String rectificationRef,
                                                                        OnsiteRequests.ReminderRequest r,
                                                                        String key) {
        Rectification found = caseRecord(rectificationRef);
        Participation site = access(p, found.getOnsiteRef(), true, true);
        Rectification item = mapper.rectification(rectificationRef, true);
        open(item);
        IdempotencyGuard.Decision idem = begin(p, rectificationRef, "DUE_REMINDER", key, r == null ? "" : r);
        LocalDateTime current = now();
        long remainingMinutes = Duration.between(current, item.getDueAt()).toMinutes();
        boolean overdue = current.isAfter(item.getDueAt());
        String boothCode = site.getAllocation() == null ? "当前摊位" : site.getAllocation().getBoothCode();
        String timeDesc = overdue
                ? "已超过原定截止时间 " + Math.abs(remainingMinutes) + " 分钟（仍可立即补交说明与照片）"
                : "距整改截止仅剩约 " + Math.max(1, remainingMinutes) + " 分钟";
        String extra = r == null || r.note() == null || r.note().isBlank() ? "" : "；现场说明：" + r.note().trim();
        String summary = "摊位 " + boothCode + " 整改事项（" + item.getRequirementSummary() + "）" + timeDesc
                + "，截止时间（UTC）：" + item.getDueAt() + extra;
        if (idem.replayed()) {
            return new ServiceResult<>(new OnsiteViews.DueReminderResult(
                    rectificationRef, site.getOnsiteRef(), item.getDueAt(), remainingMinutes, overdue, summary), true);
        }
        rectificationAllowed(site.getMarketRef());
        String token = idem.keyHash().substring(0, 12);
        notifyMerchant(site, "DUE:" + rectificationRef + ":" + token,
                "ONSITE_RECTIFICATION_DUE_SOON",
                overdue ? "整改逾期催办提醒（请尽快回传）" : "整改临期倒计时提醒",
                summary, p.accountId(), item.getDueAt());
        audit(p, site.getOrganizerId(), site.getMarketId(),
                "ONSITE_RECTIFICATION_DUE_REMINDER_SENT", "ONSITE_RECTIFICATION", rectificationRef, summary, idem);
        return new ServiceResult<>(new OnsiteViews.DueReminderResult(
                rectificationRef, site.getOnsiteRef(), item.getDueAt(), remainingMinutes, overdue, summary), false);
    }

    @Override
    @Transactional(readOnly = true)
    public OnsiteViews.Page<OnsiteViews.Fact> history(SecurityPrincipal p, String ref, OnsiteRequests.Query q) {
        Participation site = access(p, ref, false, false); return page(q, () -> mapper.facts(site.getId()),
                f -> new OnsiteViews.Fact(f.getFactRef(), f.getTypeCode(), f.getDataJson(), f.getActorAccountRef(), f.getOccurredAt(), f.getRecordedAt(), fileRefs(f.getFileRefsJson())));
    }

    @Override
    @Transactional(rollbackFor = Exception.class, noRollbackFor = BusinessException.class)
    public byte[] evidence(SecurityPrincipal p, String ref, String factRef, String fileRef) {
        Participation site = access(p, ref, false, false); var file = mapper.evidence(site.getId(), factRef, fileRef);
        if (file == null) { throw ApiExceptions.notFound(); }
        audit(p, site.getOrganizerId(), site.getMarketId(), "ONSITE_EVIDENCE_READ", "ONSITE_EVIDENCE", fileRef, factRef, null);
        PrivateObjectStore store = objects.getIfAvailable(); if (store == null) { throw ApiExceptions.materialObjectUnavailable(); }
        try (var input = store.read(file.getObjectRef()).content()) { return input.readAllBytes(); }
        catch (Exception e) { throw ApiExceptions.materialObjectUnavailable(); }
    }

    private Participation access(SecurityPrincipal p, String ref, boolean lock, boolean hostOnly) {
        Participation site = mapper.participation(ref, false); if (site == null) { throw ApiExceptions.notFound(); }
        String role = role(p);
        if ("FOOD_MERCHANT".equals(role) && !hostOnly) {
            if (!p.accountId().equals(site.getMerchantAccountId())) { throw ApiExceptions.notFound(); }
        } else { scope.requireMarketAccess(p, site.getMarketRef(), "ONSITE_OPERATION_ASSIST"); }
        if (lock) { market(site.getMarketRef()); site = mapper.participation(ref, true); }
        return site;
    }
    private AdmissionViews.Application guard(Participation site, SecurityPrincipal p) {
        AdmissionViews.Application checked = admissionService.checkBeforeExecution(p, site.getApplicationRef()); synchronize(site, p, checked);
        if (!executable(checked)) { save(site); throw new ExecutionRejected(); }
        if (mapper.currentAllocation(site.getId()) != null) { site.setAllocationStatus("ASSIGNED"); }
        return checked;
    }
    private boolean executable(AdmissionViews.Application app) {
        AdmissionViews.Decision decision = currentDecision(app);
        return decision != null && "ALLOW".equals(decision.conclusionCode()) && "CURRENT".equals(decision.effectStatusCode())
                && "CLEAR".equals(app.reassessmentCode()) && "DECIDED".equals(app.statusCode());
    }
    private AdmissionViews.Decision currentDecision(AdmissionViews.Application app) { return app.decisions().isEmpty() ? null : app.decisions().get(0); }
    private void synchronize(Participation site, SecurityPrincipal p, AdmissionViews.Application checked) {
        boolean blocked = !executable(checked);
        String reason = blocked ? checked.reassessmentCode() : "CLEAR";
        if (blocked && "CLEAR".equals(reason)) { reason = "NO_ALLOW_DECISION"; }
        if (blocked && (!site.getQualificationBlocked() || !reason.equals(site.getBasisReason()))) {
            fact(site, p, null, "EXECUTION_PAUSED", Map.of("basisReason", reason, "alreadyAttended", site.getAttended()), List.of(), now());
            if (mapper.currentAllocation(site.getId()) != null) {
                AdmissionViews.Decision decision = currentDecision(checked);
                site.setAllocationStatus(decision != null && "DENY".equals(decision.conclusionCode()) ? "NEEDS_ADJUSTMENT" : "PAUSED_QUALIFICATION");
            }
            if (!site.getAttended() && "NOT_CHECKED".equals(site.getAttendanceStatus())) { site.setAttendanceStatus("PAUSED_QUALIFICATION"); }
            audit(site, p, "ONSITE_EXECUTION_PAUSED", reason, null);
        }
        site.setQualificationBlocked(blocked); site.setBasisReason(reason);
    }
    private Booth assign(Participation site, SecurityPrincipal p, OnsiteRequests.Allocate r, AdmissionViews.Application checked) {
        Booth booth = mapper.booth(r.boothRef()); if (booth == null || !site.getMarketId().equals(booth.getMarketId())) { throw ApiExceptions.notFound(); }
        Allocation allocation = new Allocation(); allocation.setAllocationRef(refs.generate("alc")); allocation.setOnsiteId(site.getId()); allocation.setMarketId(site.getMarketId());
        allocation.setBoothId(booth.getId()); allocation.setDecisionRef(currentDecision(checked).decisionRef()); allocation.setCreatedAt(now()); changed(mapper.insertAllocation(allocation));
        site.setAllocationStatus("ASSIGNED"); site.setQualificationBlocked(false); site.setBasisReason("CLEAR");
        fact(site, p, null, "BOOTH_ALLOCATED", Map.of("allocationRef", allocation.getAllocationRef(), "boothRef", booth.getBoothRef(), "decisionRef", allocation.getDecisionRef(), "reasonSummary", r.reasonSummary()), List.of(), now());
        return booth;
    }
    private Fact fact(Participation site, SecurityPrincipal p, Rectification item, String type, Object data, List<String> files, LocalDateTime occurredAt) {
        Fact fact = new Fact(); fact.setFactRef(refs.generate("hist")); fact.setOnsiteId(site.getId()); fact.setRectificationId(item == null ? null : item.getId());
        fact.setTypeCode(type); fact.setDataJson(json(data)); fact.setActorAccountId(p.accountId()); fact.setOccurredAt(occurredAt); fact.setRecordedAt(now()); changed(mapper.insertFact(fact));
        if (new HashSet<>(files).size() != files.size()) { throw ApiExceptions.validation("证据文件引用重复。"); }
        for (String fileRef : files) {
            var file = mapper.freshFile(fileRef, p.accountId()); if (file == null) { throw ApiExceptions.businessPrecondition("FILE_SCOPE_DENIED"); }
            changed(mapper.insertEvidence(fact.getId(), file.getId())); changed(mapper.bindFile(file.getId()));
        }
        return fact;
    }
    private void merchantTodo(Participation site, Rectification item, SecurityPrincipal p) {
        settle(item, p);
        todos.createRequired(new TodoService.TodoCommand(site.getMerchantAccountId(), null, null, "ONSITE:" + item.getRectificationRef() + ":" + item.getVersion(),
                "ONSITE_RECTIFICATION_SUBMIT", "请提交整改说明与必要证据", item.getRequirementSummary(), item.getDueAt()));
        String boothDesc = site.getAllocation() == null ? "当前摊位" : site.getAllocation().getBoothCode() + "（" + site.getAllocation().getBoothLabel() + "）";
        notifyMerchant(site, item.getRectificationRef() + ":TODO:" + item.getVersion(),
                "ONSITE_RECTIFICATION_ISSUED",
                "收到现场整改通知：" + boothDesc,
                "整改要求：" + item.getRequirementSummary() + "；请在截止时间前提交说明与照片（逾期或通知失败不代表拒绝整改）。",
                p.accountId(), item.getDueAt());
    }
    private void hostTodo(Participation site, SecurityPrincipal p, String resource, long version, String summary, LocalDateTime dueAt) {
        LocalDateTime current = now();
        Long admin = admissions.organizerAdmin(site.getOrganizerId(), current); if (admin == null) { throw ApiExceptions.requiredTodoUnavailable(); }
        String key = "ONSITE:" + ("ATTENDANCE".equals(resource) ? site.getOnsiteRef() + ":ATTENDANCE" : resource) + ":" + version;
        todos.createRequired(new TodoService.TodoCommand(admin, site.getOrganizerId(), site.getMarketId(), key,
                "ONSITE_MANUAL_REVIEW", "现场事项等待主办方人工核对", summary, dueAt));
        String typeCode = "ATTENDANCE".equals(resource) ? "TODO_REVIEW_REMINDER" : "ONSITE_RECTIFICATION_SUBMITTED";
        String title = "ATTENDANCE".equals(resource) ? "待办待审提醒：现场到场事实待人工核对" : "待办待审提醒：商户已提交整改待复查";
        LinkedHashSet<Long> recipients = new LinkedHashSet<>();
        List<Long> scopedHosts = mapper.onsiteHostRecipients(site.getOrganizerId(), site.getMarketId(), current);
        if (scopedHosts != null) {
            recipients.addAll(scopedHosts);
        }
        recipients.add(admin);
        List<NoticeService.NotificationCommand> cmds = recipients.stream()
                .map(recipientId -> new NoticeService.NotificationCommand(recipientId, site.getOrganizerId(), site.getMarketId(),
                        "HOST:" + key, typeCode, title, summary, p.accountId(),
                        "/onsite-participations/" + site.getOnsiteRef(), dueAt, p.accountId()))
                .toList();
        notifications.schedule(new PostCommitSupportService.CommittedEvent("HOST:" + key, cmds,
                site.getOrganizerId(), site.getMarketId()));
    }
    private void settle(Rectification item, SecurityPrincipal p) { mapper.settleTodos("ONSITE:" + item.getRectificationRef() + ":", p.accountId()); }
    private void notifyMerchant(Participation site, String event, String typeCode, String title, String message, Long ownerAccountId, LocalDateTime dueAt) {
        String key = "ONSITE:" + event;
        String safeSummary = message == null ? null : (message.length() <= 500 ? message : message.substring(0, 500));
        notifications.schedule(new PostCommitSupportService.CommittedEvent(key,
                List.of(new NoticeService.NotificationCommand(site.getMerchantAccountId(), null, null, key,
                        typeCode, title, safeSummary, ownerAccountId,
                        "/onsite-participations/" + site.getOnsiteRef(), dueAt, ownerAccountId)),
                null, null));
    }

    /**
     * 校验整改期限边界：
     * 1) 若主办方管理员已显式设置本场 onsite_deadline_policy，则必须严格不超过管理员边界；
     * 2) 若未设置全局 onsite_deadline_policy，不再前置阻断现场下达整改，改以本场计划结束时间（或 24 小时现场窗口）作为自然上界，
     *    仍须由责任人明确选择或输入具体截止时刻，严禁硬编码自动默认提交。
     */
    private String due(Participation site, LocalDateTime dueAt) {
        LocalDateTime current = now();
        if (dueAt == null || !dueAt.isAfter(current)) {
            throw ApiExceptions.businessPrecondition("ONSITE_DEADLINE_REQUIRED");
        }
        Policy policy = mapper.policy(site.getMarketRef(), true);
        if (policy != null) {
            if (dueAt.isAfter(policy.getDeadlineLimitAt())) {
                throw ApiExceptions.businessPrecondition("ONSITE_DEADLINE_REQUIRED");
            }
            return "ADMIN_POLICY_BOUNDED";
        }
        FoodMarket market = markets.selectByRef(site.getMarketRef());
        if (market != null && market.getPlannedEndAt() != null && market.getPlannedEndAt().isAfter(current)) {
            if (dueAt.isAfter(market.getPlannedEndAt())) {
                throw ApiExceptions.businessPrecondition("ONSITE_DEADLINE_REQUIRED");
            }
            return "MARKET_END_BOUNDED";
        }
        if (dueAt.isAfter(current.plusHours(24))) {
            throw ApiExceptions.businessPrecondition("ONSITE_DEADLINE_REQUIRED");
        }
        return "ONSITE_RELATIVE_BOUNDED";
    }

    private String marketDisplayName(FoodMarket market) {
        if (market == null) { return "当前市集"; }
        return market.getDisplayName() != null && !market.getDisplayName().isBlank()
                ? market.getDisplayName() : market.getDisplayName();
    }
    private FoodMarket market(String ref) { FoodMarket market = markets.selectSlice1ByRefForUpdate(ref); if (market == null) { throw ApiExceptions.notFound(); } return market; }
    private void active(FoodMarket market) { allowed(!Set.of("FACT_ENDED", "CANCELED", "TERMINATED").contains(market.getLifecycleStatus())); }
    private void started(FoodMarket market) { allowed("STARTED".equals(market.getLifecycleStatus())); }
    private void notClosedOut(String marketRef) {
        String state = mapper.closeoutState(marketRef);
        allowed(!"NORMAL_COMPLETED".equals(state) && !"MINIMAL_ARCHIVED".equals(state));
    }
    private void rectificationAllowed(String marketRef) {
        allowed(!"CANCELED".equals(market(marketRef).getLifecycleStatus())); notClosedOut(marketRef);
    }
    private void past(LocalDateTime time) { allowed(!time.isAfter(now())); }
    private String role(SecurityPrincipal p) { return scope.resolveApprovedRole(p.accountId()).roleCode(); }
    private Rectification caseRecord(String ref) { Rectification item = mapper.rectification(ref, false); if (item == null) { throw ApiExceptions.notFound(); } return item; }
    private void open(Rectification item) { if ("CLOSED".equals(item.getStateCode())) { throw ApiExceptions.businessPrecondition("RECTIFICATION_NOT_ALLOWED"); } }
    private void expected(Long actual, Long expected) { if (!Objects.equals(actual, expected)) { throw ApiExceptions.concurrencyConflict(); } }
    private void allowed(boolean allowed) { if (!allowed) { throw ApiExceptions.businessPrecondition("ONSITE_NOT_ALLOWED"); } }
    private void changed(int count) { if (count != 1) { throw ApiExceptions.dependencyUnavailable(); } }
    private void save(Participation site) { Long old = site.getVersion(); site.setVersion(old + 1); changed(mapper.updateParticipation(site, old)); }
    private void save(Rectification item) { Long old = item.getVersion(); item.setVersion(old + 1); changed(mapper.updateRectification(item, old)); }
    private IdempotencyGuard.Decision begin(SecurityPrincipal p, String ref, String action, String key, Object body) { return idempotency.begin("onsite:" + ref + ":" + action + ":" + p.accountId(), key, body); }
    private void audit(Participation site, SecurityPrincipal p, String action, String reason, IdempotencyGuard.Decision idem) { audit(p, site.getOrganizerId(), site.getMarketId(), action, "ONSITE_PARTICIPATION", site.getOnsiteRef(), reason, idem); }
    private void audit(SecurityPrincipal p, Long org, Long market, String action, String type, String ref, String reason, IdempotencyGuard.Decision idem) {
        audits.record(new AuditEvent(refs.generate("evt"), "HUMAN", p.accountId(), role(p), org, market, action, type, ref, "SUCCESS", action,
                reason == null ? null : reason.substring(0, Math.min(1000, reason.length())), idem == null ? null : idem.scope(), idem == null ? null : idem.keyHash(), idem == null ? null : idem.requestFingerprint(), type, ref, now()));
    }
    private List<String> fileRefs(String value) {
        try { return json.readValue(value, json.getTypeFactory().constructCollectionType(List.class, String.class)); }
        catch (JsonProcessingException e) { throw ApiExceptions.dependencyUnavailable(); }
    }
    private String json(Object value) { try { return json.writeValueAsString(value); } catch (JsonProcessingException e) { throw ApiExceptions.validation("现场事实无法序列化。"); } }
    private LocalDateTime now() { return LocalDateTime.now(ZoneOffset.UTC); }
    private OnsiteViews.Policy policyView(Policy p) { return new OnsiteViews.Policy(p.getMarketRef(), p.getDeadlineLimitAt(), p.getVersion()); }
    private OnsiteViews.Booth boothView(Booth b) { return new OnsiteViews.Booth(b.getBoothRef(), b.getMarketRef(), b.getCode(), b.getLabel()); }
    private OnsiteViews.Inspection inspectionView(Inspection i) { return new OnsiteViews.Inspection(i.getInspectionRef(), i.getOnsiteRef(), i.getOutcomeCode(), i.getFactsSummary(), i.getFactRef(), i.getOccurredAt()); }
    private OnsiteViews.Rectification rectificationView(Rectification r) { return new OnsiteViews.Rectification(r.getRectificationRef(), r.getInspectionRef(), r.getOnsiteRef(), r.getStateCode(), r.getRequirementSummary(), r.getEvidenceRequired(), r.getDueAt(), !"CLOSED".equals(r.getStateCode()) && now().isAfter(r.getDueAt()), r.getLatestSubmissionRef(), r.getLatestReviewRef(), r.getEvidenceComplete(), r.getVersion()); }
    private OnsiteViews.Participation view(Participation s) { return view(s, now()); }
    private OnsiteViews.Participation view(Participation s, LocalDateTime verifiedAt) {
        Allocation a = s.getAllocation();
        OnsiteViews.Allocation allocation = a == null ? null : new OnsiteViews.Allocation(a.getAllocationRef(), a.getBoothRef(), a.getBoothCode(), a.getBoothLabel(), a.getDecisionRef(), a.getCreatedAt());
        String allocationStatus = s.getMarketLifecycleStatus() != null
                && Set.of("FACT_ENDED", "CANCELED", "TERMINATED").contains(s.getMarketLifecycleStatus())
                ? "ENDED_READ_ONLY" : s.getAllocationStatus();
        return new OnsiteViews.Participation(
                s.getOnsiteRef(), s.getApplicationRef(), s.getMarketRef(), s.getMerchantRef(),
                allocationStatus, s.getAttendanceStatus(), s.getOperatingDisposition(),
                Boolean.TRUE.equals(s.getAttended()), Boolean.TRUE.equals(s.getQualificationBlocked()),
                s.getBasisReason(), s.getVersion(), allocation,
                s.getMerchantName() != null ? s.getMerchantName() : s.getMerchantRef(),
                s.getMarketDisplayName(),
                s.getMarketPlannedEndAt(),
                s.getOpenRectificationCount() == null ? 0 : s.getOpenRectificationCount(),
                s.getPendingRecheckCount() == null ? 0 : s.getPendingRecheckCount(),
                s.getNearestRectificationDueAt(),
                "ONS:" + s.getOnsiteRef(),
                verifiedAt);
    }
    private ServiceResult<OnsiteViews.Participation> result(Participation s, boolean replay) { return new ServiceResult<>(view(mapper.participation(s.getOnsiteRef(), false)), replay); }
    private <E, V> OnsiteViews.Page<V> page(OnsiteRequests.Query q, Supplier<List<E>> read, Function<E, V> convert) {
        PageHelper.startPage(q.pageNum(), q.pageSize()); List<E> rows = read.get(); PageInfo<E> page = new PageInfo<>(rows);
        return new OnsiteViews.Page<>(rows.stream().map(convert).toList(), page.getTotal(), page.getPageNum(), page.getPageSize(), page.getPages());
    }
}
