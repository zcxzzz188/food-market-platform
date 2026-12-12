package com.zcx.service.admission.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.exception.BusinessException;
import com.zcx.common.exception.ErrorCode;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.common.ref.Sha256;
import com.zcx.domain.dto.admission.AdmissionRequests;
import com.zcx.domain.entity.admission.AdmissionRecords.*;
import com.zcx.domain.entity.file.FileMetadataEntity;
import com.zcx.domain.entity.market.FoodMarket;
import com.zcx.domain.entity.market.MarketApplicationPolicy;
import com.zcx.domain.entity.merchant.MerchantEntity;
import com.zcx.domain.entity.organization.OrganizerCertificationCurrent;
import com.zcx.domain.query.market.ReviewerAssignmentRecord;
import com.zcx.domain.vo.admission.AdmissionViews;
import com.zcx.domain.vo.merchant.MerchantCertificationViews.CertificationSummaryVO;
import com.zcx.mapper.admission.ActivityAdmissionMapper;
import com.zcx.mapper.market.ActivityReviewerAssignmentMapper;
import com.zcx.mapper.market.FoodMarketMapper;
import com.zcx.mapper.market.MarketApplicationPolicyMapper;
import com.zcx.mapper.market.MarketAuthorizationMapper;
import com.zcx.mapper.merchant.MerchantCertificationQueryMapper;
import com.zcx.mapper.organization.OrganizerCertificationCurrentMapper;
import com.zcx.mapper.organization.OrganizerMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ScopeGuard;
import com.zcx.service.ServiceResult;
import com.zcx.service.admission.ActivityAdmissionService;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.closeout.MarketCloseoutService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.merchant.MerchantCertificationService;
import com.zcx.service.notice.NoticeService;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.notice.TodoService;
import com.zcx.service.objectstorage.PrivateObjectStore;
import com.zcx.service.objectstorage.ObjectStoreException;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 活动准入只引用平台最小摘要，不持有或改写平台认证原件与结论。 */
@Service
@Lazy
@RequiredArgsConstructor
public class ActivityAdmissionServiceImpl implements ActivityAdmissionService {
    private static final Set<String> TERMINAL = Set.of("WITHDRAWN", "ENDED_ACTIVITY");
    private static final Set<String> MARKET_TERMINAL = Set.of("FACT_ENDED", "CANCELED", "TERMINATED");
    public static final String CONSENT_PURPOSE_SUMMARY =
            "用于本场美食市集公开页的活动期引流展示，仅公开商户明确勾选的商户展示名称与/或中签后分配的摊位名称，不公开证照原件、联系方式或内部审核意见。";
    public static final String CONSENT_ACTIVE_PERIOD_SUMMARY =
            "活动期引流展示：仅在中签（允许参加）、完成摊位分配且经主办方管理员预览发布后生效；商户可随时单点撤回，撤回后立即下线。";
    public static final String CONSENT_POST_EVENT_SUMMARY =
            "活动后长期展示（单独说明）：不包含在本次报名授权内；本场市集事实结束后商户与摊位公开信息立即自动下线，活动后如需继续公开，须由主办方管理员重新提案并经商户本人按新版本再次确认。";
    private final ActivityAdmissionMapper mapper;
    private final FoodMarketMapper markets;
    private final MarketApplicationPolicyMapper policies;
    private final MerchantCertificationQueryMapper merchants;
    private final MerchantCertificationService certifications;
    private final OrganizerMapper organizers;
    private final OrganizerCertificationCurrentMapper organizerCertifications;
    private final ScopeGuard scope;
    private final IdempotencyGuard idempotency;
    private final ExternalRefGenerator refs;
    private final RequiredAuditService audits;
    private final TodoService todos;
    private final PostCommitSupportService notifications;
    private final PrivateObjectStore objects;
    private final ObjectMapper json;
    private final ObjectProvider<MarketCloseoutService> closeoutServiceProvider;

    /** 仅此异常提交检查点产生的暂停事实；其他业务失败仍正常回滚。 */
    public static class GateRejected extends BusinessException {
        public GateRejected() { super(ErrorCode.ADMISSION_RECHECK_REQUIRED); }
    }

    @Override
    @Transactional(rollbackFor=Exception.class)
    public ServiceResult<AdmissionViews.Application> draft(SecurityPrincipal principal, String marketRef, String key) {
        FoodMarket market = market(marketRef);
        MerchantEntity merchant = merchant(principal);
        requireOpen(market);
        requireOrganizer(market);
        requireAllowedMerchantType(market, merchant.getMerchantTypeCode());
        IdempotencyGuard.Decision idem = idempotency.begin("ADMISSION_DRAFT:" + marketRef + ":" + principal.accountId(), key, marketRef);
        if (idem.replayed()) {
            return new ServiceResult<>(get(principal, idem.previous().getResultResourceRef()), true);
        }
        if (mapper.selectCurrent(market.getId(), merchant.getId()) != null) {
            throw ApiExceptions.conflict("CONFLICT");
        }
        Application app = new Application();
        app.setApplicationRef(refs.generate("app")); app.setOrganizerId(market.getOrganizerId());
        app.setMarketId(market.getId()); app.setMarketRef(marketRef); app.setMerchantId(merchant.getId());
        app.setMerchantRef(merchant.getMerchantRef()); app.setMerchantAccountId(merchant.getAccountId());
        app.setMerchantTypeCode(merchant.getMerchantTypeCode()); app.setCurrentMarker(true);
        app.setStatusCode("DRAFT"); app.setReassessmentCode("CLEAR"); app.setMaterialVersion(0L);
        app.setReviewRound(0L); app.setReviewAccepted(false); app.setSpecialRequired(false); app.setSpecialSatisfied(false);
        app.setSubjectCursor(mapper.subjectCursor(merchant.getId()));
        app.setQualificationCursor(mapper.qualificationCursor(merchant.getId()));
        app.setOrganizerCursor(mapper.organizerCursor(market.getOrganizerId()));
        app.setMarketBasisHash(marketHash(market)); app.setReliedMaterialCodes("[]");
        app.setCreatedAt(now()); app.setUpdatedAt(now()); app.setVersion(0L);
        inserted(mapper.insertApplication(app));
        transition(app, null, "DRAFT", "DRAFT_CREATED", "APPLICATION", null, principal);
        audit(app, principal, "ADMISSION_DRAFT_CREATED", "DRAFT_CREATED", idem);
        return result(app, false);
    }

    @Override
    @Transactional(readOnly=true)
    public AdmissionViews.Application get(SecurityPrincipal principal, String ref) {
        return view(access(principal, ref, false));
    }

    @Override
    public AdmissionViews.ApplicationList list(SecurityPrincipal principal, String marketRef, AdmissionRequests.Query query) {
        Long marketId = null;
        Long merchantId = null;
        if (marketRef == null) {
            merchantId = merchant(principal).getId();
        } else {
            marketId = scope.requireMarketAccess(principal, marketRef, "APPLICATION_REVIEW_ASSIST").market().getId();
        }
        PageHelper.startPage(query.pageNum(), query.pageSize());
        List<Application> rows = mapper.listApplications(marketId, merchantId, query.statusCode());
        PageInfo<Application> page = new PageInfo<>(rows);
        return new AdmissionViews.ApplicationList(rows.stream().map(a -> new AdmissionViews.ApplicationItem(
                a.getApplicationRef(),a.getMarketRef(),a.getMerchantRef(),a.getStatusCode(),a.getReassessmentCode(),a.getVersion())).toList(),
                page.getTotal(), page.getPageNum(), page.getPageSize(), page.getPages());
    }

    @Override
    @Transactional(readOnly=true)
    public AdmissionViews.HistoryList history(SecurityPrincipal principal, String ref, AdmissionRequests.Query query) {
        Application app = access(principal, ref, false);
        PageHelper.startPage(query.pageNum(),query.pageSize());
        List<Transition> rows = mapper.transitions(app.getId());
        PageInfo<Transition> page = new PageInfo<>(rows);
        return new AdmissionViews.HistoryList(rows.stream().map(t -> new AdmissionViews.History(t.getHistoryRef(),
                t.getStateDimensionCode(),t.getFromStateCode(),t.getToStateCode(),t.getReasonCode(),t.getAffectedScope(),t.getOccurredAt())).toList(),
                page.getTotal(),page.getPageNum(),page.getPageSize(),page.getPages());
    }

    @Override
    @Transactional(rollbackFor=Exception.class,noRollbackFor=GateRejected.class)
    public ServiceResult<AdmissionViews.Application> submit(SecurityPrincipal p, String ref, AdmissionRequests.Submission r, String key) {
        return submitMaterials(p,ref,r,key,false);
    }

    @Override
    @Transactional(rollbackFor=Exception.class,noRollbackFor=GateRejected.class)
    public ServiceResult<AdmissionViews.Application> updateMaterials(SecurityPrincipal p, String ref, AdmissionRequests.Submission r, String key) {
        return submitMaterials(p,ref,r,key,true);
    }

    private ServiceResult<AdmissionViews.Application> submitMaterials(SecurityPrincipal p, String ref, AdmissionRequests.Submission r, String key, boolean update) {
        Application app = owned(p,ref);
        IdempotencyGuard.Decision idem = begin(app,p,update?"MATERIAL_UPDATE":"SUBMIT",key,r);
        if (idem.replayed()) { return result(app,true); }
        expected(app,r.expectedVersion());
        FoodMarket market = market(app.getMarketRef());
        if (!update) {
            requireOpen(market);
            allowed(Set.of("DRAFT","CORRECTION_REQUIRED").contains(app.getStatusCode()));
        } else {
            allowed(!"DRAFT".equals(app.getStatusCode()) && !TERMINAL.contains(app.getStatusCode()));
        }
        if (!"DRAFT".equals(app.getStatusCode())) {
            reconcile(app,p,market);
            if (blocked(app)) { throw new GateRejected(); }
        }
        requireOrganizer(market);
        CertificationSummaryVO summary = certifications.admissionSummary(app.getMerchantRef());
        requireAllowedMerchantType(market, summary.merchantTypeCode());
        MarketApplicationPolicy policy = policy(market);
        if (!Boolean.TRUE.equals(r.conditionsAccepted()) || !r.policyVersion().equals(policy.getPolicyVersion())) {
            throw ApiExceptions.businessPrecondition("ADMISSION_MATERIAL_REQUIRED");
        }
        Map<String,AdmissionRequests.Material> extras = new TreeMap<>();
        for (AdmissionRequests.Material material : r.materials()) {
            if (extras.putIfAbsent(material.materialCode(),material) != null) { throw ApiExceptions.validation("材料编号重复。"); }
            boolean fixed = "FIXED_FOOD_MERCHANT".equals(summary.merchantTypeCode());
            if (("MAT-ACT-004".equals(material.materialCode()) && !fixed)
                    || ("MAT-ACT-005".equals(material.materialCode()) && fixed)
                    || (Set.of("MAT-ACT-006","MAT-ACT-007","MAT-ACT-008","MAT-ACT-009","MAT-ACT-010").contains(material.materialCode())
                    && !codes(policy.getMaterialCategoryCodes()).contains(material.materialCode()))
                    || ("MAT-ACT-006".equals(material.materialCode()) && !material.fileRefs().isEmpty())) {
                throw ApiExceptions.validation("材料未触发本活动条件或不适用于该商户；健康证明仅收最小摘要。");
            }
        }
        Set<String> present = new HashSet<>(extras.keySet()); present.addAll(Set.of("MAT-ACT-001","MAT-ACT-002","MAT-ACT-003"));
        if (!present.containsAll(codes(policy.getMaterialCategoryCodes()))) {
            throw ApiExceptions.businessPrecondition("ADMISSION_MATERIAL_REQUIRED");
        }
        String oldHash = app.getMaterialBasisHash();
        boolean first = app.getSubmittedAt()==null;
        app.setMaterialVersion(app.getMaterialVersion()+1);
        Check check = snapshot(app,p,market,summary,"SUBMISSION");
        material(app,p,"MAT-ACT-001",r.projectsSummary(),null,List.of());
        material(app,p,"MAT-ACT-002",json(codes(policy.getConditionCodes())),null,List.of());
        material(app,p,"MAT-ACT-003",check.getCheckRef(),check.getId(),List.of());
        for (AdmissionRequests.Material item : extras.values()) {
            material(app,p,item.materialCode(),item.summary(),null,item.fileRefs());
        }
        app.setAcceptedPolicyVersion(policy.getPolicyVersion()); app.setMerchantTypeCode(summary.merchantTypeCode());
        if (first || "CORRECTION_REQUIRED".equals(app.getStatusCode())) {
            change(app,"SUBMITTED","MATERIALS_SUBMITTED","APPLICATION_MATERIALS",p);
            app.setReviewAccepted(false); app.setSubmittedAt(first?now():app.getSubmittedAt());
        } else if (oldHash != null && !oldHash.equals(materialHash(app))) {
            basisChanged(app,p,"REFERENCED_MATERIALS_CHANGED");
        }
        captureCursors(app); app.setMarketBasisHash(marketHash(market));
        app.setCertificationBasisHash(Sha256.hex(json(summary)));
        app.setCorrectionDueAt(null); save(app);
        savePublicationConsent(app, p, r.publicationConsent(), idem);
        audit(app,p,update?"ADMISSION_MATERIALS_UPDATED":"ADMISSION_SUBMITTED","MATERIALS_SUBMITTED",idem);
        routeTodo(app,p); notice(app,"申请材料已提交，等待活动级人工处理。");
        return result(app,false);
    }

    @Override
    @Transactional(rollbackFor=Exception.class)
    public ServiceResult<AdmissionViews.Application> check(SecurityPrincipal p,String ref,AdmissionRequests.Command r,String key) {
        Application app = access(p,ref,true);
        IdempotencyGuard.Decision idem=begin(app,p,"CHECK",key,r);
        if (idem.replayed()) { return result(app,true); }
        expected(app,r.expectedVersion());
        FoodMarket market=market(app.getMarketRef()); reconcile(app,p,market);
        CertificationSummaryVO summary=availableSummary(app.getMerchantRef());
        if(summary!=null && app.getSubmittedAt()!=null && !TERMINAL.contains(app.getStatusCode())
                && !MARKET_TERMINAL.contains(market.getLifecycleStatus())) {
            snapshot(app,p,market,summary,"REVIEW");
        }
        save(app); routeTodo(app,p);
        audit(app,p,"ADMISSION_ELIGIBILITY_CHECKED",app.getReassessmentCode(),idem);
        return result(app,false);
    }

    @Override
    @Transactional(rollbackFor=Exception.class,noRollbackFor=GateRejected.class)
    public ServiceResult<AdmissionViews.Application> confirm(SecurityPrincipal p,String ref,AdmissionRequests.Command r,String key) {
        Application app=owned(p,ref); IdempotencyGuard.Decision idem=begin(app,p,"CONFIRM_CONTINUE",key,r);
        if(idem.replayed()) { return result(app,true); }
        expected(app,r.expectedVersion()); reconcile(app,p,market(app.getMarketRef()));
        if ("PAUSED_CERTIFICATION".equals(app.getStatusCode())) { throw new GateRejected(); }
        allowed("WAITING_MERCHANT_CONFIRMATION".equals(app.getStatusCode()));
        change(app,"WAITING_ORGANIZER_RECHECK","MERCHANT_CONFIRMED_CONTINUATION",r.reasonSummary(),p);
        app.setReassessmentCode("REVIEW_REQUIRED"); save(app);
        audit(app,p,"ADMISSION_CONTINUATION_CONFIRMED","MERCHANT_CONFIRMED_CONTINUATION",idem);
        routeTodo(app,p); return result(app,false);
    }

    @Override
    @Transactional(rollbackFor=Exception.class)
    public ServiceResult<AdmissionViews.Application> withdraw(SecurityPrincipal p,String ref,AdmissionRequests.Command r,String key) {
        Application app=owned(p,ref); IdempotencyGuard.Decision idem=begin(app,p,"WITHDRAW",key,r);
        if(idem.replayed()) { return result(app,true); }
        expected(app,r.expectedVersion()); allowed(mapper.decisions(app.getId()).isEmpty() && !TERMINAL.contains(app.getStatusCode()));
        change(app,"WITHDRAWN","MERCHANT_WITHDREW",r.reasonSummary(),p);
        app.setCurrentMarker(false); save(app); settle(app,p,"COMPLETED");
        audit(app,p,"ADMISSION_WITHDRAWN","MERCHANT_WITHDREW",idem); notice(app,"申请已由商户撤回，历史材料与处理记录保留。");
        return result(app,false);
    }

    @Override
    @Transactional(rollbackFor=Exception.class,noRollbackFor=GateRejected.class)
    public ServiceResult<AdmissionViews.Application> review(SecurityPrincipal p,String ref,AdmissionRequests.Review r,String key) {
        Application app=access(p,ref,true); ReviewerAssignmentRecord reviewer=responsible(p,app);
        IdempotencyGuard.Decision idem=begin(app,p,"REVIEW",key,r); if(idem.replayed()) { return result(app,true); }
        expected(app,r.expectedVersion()); FoodMarket market=market(app.getMarketRef());
        gate(app,p,market); allowed(!"DRAFT".equals(app.getStatusCode()) && !TERMINAL.contains(app.getStatusCode()));
        if ("DECIDED".equals(app.getStatusCode()) && "CLEAR".equals(app.getReassessmentCode())) {
            throw ApiExceptions.businessPrecondition("ADMISSION_NOT_ALLOWED");
        }
        requireConsent(app,market);
        CertificationSummaryVO summary=certifications.admissionSummary(app.getMerchantRef());
        snapshot(app,p,market,summary,"REVIEW");
        Set<String> materialCodes = new HashSet<>(mapper.materials(app.getId(),app.getMaterialVersion()).stream().map(Material::getMaterialCode).toList());
        if (!materialCodes.containsAll(r.reliedMaterialCodes())) { throw ApiExceptions.validation("复核引用了不存在的活动材料。"); }
        boolean fits="MATCH".equals(r.locationMatch()) && "MATCH".equals(r.timeMatch()) && "MATCH".equals(r.projectsMatch());
        if("FIXED_FOOD_MERCHANT".equals(summary.merchantTypeCode()) && !fits && !materialCodes.contains("MAT-ACT-004")) {
            throw ApiExceptions.businessPrecondition("ADMISSION_MATERIAL_REQUIRED");
        }
        boolean special="FOOD_STALL".equals(summary.merchantTypeCode()) && !fits;
        boolean reuse=false;
        if(r.reusableSpecialRef()!=null) {
            Special prior=currentSpecial(app);
            Check original=prior==null?null:mapper.checkBefore(app.getId(),prior.getCreatedAt());
            allowed(special && prior!=null && "ALLOW_CONTINUE".equals(prior.getConclusionCode())
                    && r.reusableSpecialRef().equals(prior.getSpecialRef()) && original!=null
                    && marketHash(read(original.getActivityBasisJson(),AdmissionViews.ActivityBasis.class)).equals(marketHash(market))
                    && Objects.equals(app.getMaterialBasisHash(),materialHash(app)));
            reuse=true;
        }
        Set<String> relied=new TreeSet<>(r.reliedMaterialCodes()); relied.addAll(Set.of("MAT-ACT-001","MAT-ACT-002"));
        relied.addAll(codes(policy(market).getMaterialCategoryCodes()));
        if(reuse) { relied.addAll(codes(app.getReliedMaterialCodes())); }
        app.setReliedMaterialCodes(json(relied)); app.setMaterialBasisHash(materialHash(app));
        app.setReviewRound(app.getReviewRound()+1); app.setReviewAccepted(true);
        app.setSpecialRequired(special); app.setSpecialSatisfied(!special || reuse); app.setReassessmentCode("CLEAR");
        app.setMerchantTypeCode(summary.merchantTypeCode()); app.setCertificationBasisHash(Sha256.hex(json(summary)));
        app.setMarketBasisHash(marketHash(market)); captureCursors(app);
        String affected=r.affectedScope()+(reuse?"；本次人工确认仍适用专项："+r.reusableSpecialRef():"");
        if(affected.length()>1000) { throw ApiExceptions.validation("含专项引用的复核范围超过长度限制。"); }
        Review record=reviewRecord(app,p,reviewer,special && !reuse?"SPECIAL_REQUIRED":"READY",affected,r.reasonSummary(),null);
        record.setLocationMatch(r.locationMatch()); record.setTimeMatch(r.timeMatch()); record.setProjectsMatch(r.projectsMatch());
        inserted(mapper.insertReview(record));
        if (!"DECIDED".equals(app.getStatusCode())) { change(app,special && !reuse?"SPECIAL_PENDING":"READY","ACTIVITY_REVIEWED",affected,p); }
        else { decisionEffect(app,p,"REVIEWING","ACTIVITY_REVIEWED",r.affectedScope()); }
        app.setCorrectionDueAt(null); save(app); audit(app,p,"ADMISSION_REVIEWED","ACTIVITY_REVIEWED",idem);
        routeTodo(app,p); return result(app,false);
    }

    @Override
    @Transactional(rollbackFor=Exception.class,noRollbackFor=GateRejected.class)
    public ServiceResult<AdmissionViews.Application> correction(SecurityPrincipal p,String ref,AdmissionRequests.Correction r,String key) {
        Application app=access(p,ref,true); ReviewerAssignmentRecord reviewer=responsible(p,app);
        IdempotencyGuard.Decision idem=begin(app,p,"CORRECTION",key,r); if(idem.replayed()) { return result(app,true); }
        expected(app,r.expectedVersion()); FoodMarket market=market(app.getMarketRef()); gate(app,p,market);
        allowed(!Set.of("DRAFT","DECIDED").contains(app.getStatusCode()) && !TERMINAL.contains(app.getStatusCode()));
        due(r.dueAt(),market);
        inserted(mapper.insertReview(reviewRecord(app,p,reviewer,"CORRECTION_REQUIRED",r.affectedScope(),r.reasonSummary(),r.dueAt())));
        change(app,"CORRECTION_REQUIRED","ACTIVITY_CORRECTION_REQUIRED",r.affectedScope(),p);
        app.setCorrectionDueAt(r.dueAt()); app.setReviewAccepted(false); save(app);
        audit(app,p,"ADMISSION_CORRECTION_REQUIRED","ACTIVITY_CORRECTION_REQUIRED",idem);
        routeTodo(app,p); notice(app,"活动材料需要补正，请查看要求及明确期限。"); return result(app,false);
    }

    @Override
    @Transactional(rollbackFor=Exception.class,noRollbackFor=GateRejected.class)
    public ServiceResult<AdmissionViews.Application> special(SecurityPrincipal p,String ref,AdmissionRequests.Special r,String key) {
        Application app=access(p,ref,true); ReviewerAssignmentRecord reviewer=responsible(p,app);
        IdempotencyGuard.Decision idem=begin(app,p,"SPECIAL",key,r); if(idem.replayed()) { return result(app,true); }
        expected(app,r.expectedVersion()); FoodMarket market=market(app.getMarketRef()); gate(app,p,market);
        allowed("FOOD_STALL".equals(app.getMerchantTypeCode()) && app.getReviewAccepted() && app.getSpecialRequired());
        if ("SUPPLEMENT_REQUIRED".equals(r.conclusionCode())) { due(r.dueAt(),market); }
        Special previous=currentSpecial(app); mapper.retireSpecial(app.getId());
        Special record=new Special(); record.setSpecialRef(refs.generate("spc")); record.setApplicationId(app.getId());
        record.setReviewRound(app.getReviewRound()); record.setMaterialVersion(app.getMaterialVersion()); record.setConclusionCode(r.conclusionCode()); record.setBasisSummary(r.basisSummary());
        record.setDueAt(r.dueAt()); record.setPreviousConfirmationId(previous==null?null:previous.getId()); record.setCurrentMarker(true);
        record.setReviewerAccountId(p.accountId()); record.setAssignmentRef(reviewer.getAssignmentRef()); record.setCreatedAt(now());
        inserted(mapper.insertSpecial(record)); app.setSpecialSatisfied("ALLOW_CONTINUE".equals(r.conclusionCode()));
        if(app.getSpecialSatisfied()) {
            Set<String> relied=new TreeSet<>(codes(app.getReliedMaterialCodes()));
            if(mapper.materials(app.getId(),app.getMaterialVersion()).stream().anyMatch(m -> "MAT-ACT-005".equals(m.getMaterialCode()))) {
                relied.add("MAT-ACT-005");
            }
            app.setReliedMaterialCodes(json(relied)); app.setMaterialBasisHash(materialHash(app));
        }
        app.setCorrectionDueAt(r.dueAt());
        if (!"DECIDED".equals(app.getStatusCode())) { change(app,app.getSpecialSatisfied()?"READY":"SPECIAL_PENDING","VENDOR_SPECIAL_CONFIRMED","VENDOR_SPECIAL",p); }
        save(app); audit(app,p,"VENDOR_SPECIAL_CONFIRMED",r.conclusionCode(),idem); routeTodo(app,p);
        return result(app,false);
    }

    @Override
    @Transactional(rollbackFor=Exception.class,noRollbackFor=GateRejected.class)
    public ServiceResult<AdmissionViews.Application> decide(SecurityPrincipal p,String ref,AdmissionRequests.Decision r,String key) {
        Application app=access(p,ref,true); ReviewerAssignmentRecord reviewer=responsible(p,app);
        IdempotencyGuard.Decision idem=begin(app,p,"DECIDE",key,r); if(idem.replayed()) { return result(app,true); }
        expected(app,r.expectedVersion()); FoodMarket market=market(app.getMarketRef()); gate(app,p,market);
        requireConsent(app,market); allowed(app.getReviewAccepted() && !TERMINAL.contains(app.getStatusCode()));
        Decision previous=currentDecision(app);
        if (previous!=null && "CURRENT".equals(previous.getEffectStatusCode())) { throw ApiExceptions.businessPrecondition("ADMISSION_NOT_ALLOWED"); }
        if ("ALLOW".equals(r.conclusionCode()) && app.getSpecialRequired() && !app.getSpecialSatisfied()) {
            throw ApiExceptions.businessPrecondition("VENDOR_SPECIAL_REQUIRED");
        }
        Check check=snapshot(app,p,market,certifications.admissionSummary(app.getMerchantRef()),"DECISION");
        mapper.retireDecision(app.getId()); Decision record=new Decision();
        record.setDecisionRef(refs.generate("dec")); record.setApplicationId(app.getId()); record.setReviewRound(app.getReviewRound()); record.setMaterialVersion(app.getMaterialVersion());
        record.setConclusionCode(r.conclusionCode()); record.setEffectStatusCode("CURRENT"); record.setReasonSummary(r.reasonSummary());
        record.setPreviousDecisionId(previous==null?null:previous.getId()); record.setCertificationCheckId(check.getId());
        record.setCurrentMarker(true); record.setReviewerAccountId(p.accountId()); record.setAssignmentRef(reviewer.getAssignmentRef()); record.setCreatedAt(now());
        inserted(mapper.insertDecision(record)); change(app,"DECIDED","PARTICIPATION_DECIDED",r.reasonSummary(),p);
        app.setReassessmentCode("CLEAR"); save(app); settle(app,p,"COMPLETED");
        audit(app,p,"PARTICIPATION_DECIDED",r.conclusionCode(),idem);
        String decisionTitle = "ALLOW".equals(r.conclusionCode()) ? "市集报名已获准" : "市集报名审核结论已出";
        String decisionSummary = "ALLOW".equals(r.conclusionCode())
                ? "您申请的市集（" + market.getDisplayName() + "）已获准参加，请留意摊位分配与活动前入场提醒。"
                : "您申请的市集（" + market.getDisplayName() + "）已形成审核结论（" + r.conclusionCode() + "），请查看详情。";
        notice(app, decisionTitle, decisionSummary, p.accountId(), null);
        return result(app,false);
    }

    @Override
    @Transactional(rollbackFor=Exception.class,noRollbackFor=GateRejected.class)
    public ServiceResult<AdmissionViews.Application> reassess(SecurityPrincipal p,String ref,AdmissionRequests.Command r,String key) {
        Application app=access(p,ref,true); responsible(p,app);
        IdempotencyGuard.Decision idem=begin(app,p,"REASSESS",key,r); if(idem.replayed()) { return result(app,true); }
        expected(app,r.expectedVersion()); allowed(!"DRAFT".equals(app.getStatusCode()) && !TERMINAL.contains(app.getStatusCode()));
        reconcile(app,p,market(app.getMarketRef())); basisChanged(app,p,r.reasonSummary()); save(app);
        audit(app,p,"ADMISSION_REASSESSMENT_REQUESTED","BASIS_CHANGED",idem); routeTodo(app,p); return result(app,false);
    }

    @Override
    @Transactional(rollbackFor=Exception.class)
    public void marketBasisChanged(SecurityPrincipal p,String marketRef) {
        scope.requireMarketAdmin(p,marketRef); FoodMarket market=market(marketRef);
        String hash=marketHash(market);
        for (String ref:mapper.selectAffectedApplications(market.getId())) {
            Application app=mapper.selectApplication(ref,true);
            if (!Objects.equals(hash,app.getMarketBasisHash())) {
                basisChanged(app,p,"ACTIVITY_LOCATION_TIME_OR_CONDITIONS_CHANGED");
                app.setMarketBasisHash(hash); save(app); routeTodo(app,p);
            }
        }
    }

    @Override
    @Transactional(rollbackFor=Exception.class)
    public byte[] file(SecurityPrincipal p,String ref,String materialRef,String fileRef) {
        Application app=access(p,ref,false);
        FileMetadataEntity metadata=mapper.materialFile(app.getId(),materialRef,fileRef);
        if(metadata==null || !app.getMerchantAccountId().equals(metadata.getOwnerAccountId())) { throw ApiExceptions.notFound(); }
        audit(app,p,"ACTIVITY_MATERIAL_READ","CONTROLLED_ACTIVITY_FILE",null);
        try(InputStream input=objects.read(fileRef).content()) {
            byte[] bytes=input.readNBytes(10*1024*1024+1);
            if(bytes.length!=metadata.getObjectSizeBytes() || !Sha256.hex(bytes).equals(metadata.getObjectSha256())) {
                throw ApiExceptions.materialObjectUnavailable();
            }
            return bytes;
        } catch(IOException | ObjectStoreException e) { throw ApiExceptions.materialObjectUnavailable(); }
    }

    private void gate(Application app,SecurityPrincipal p,FoodMarket market) {
        long version=app.getVersion();
        reconcile(app,p,market);
        if(blocked(app) || TERMINAL.contains(app.getStatusCode()) || app.getVersion()!=version) { throw new GateRejected(); }
        requireOrganizer(market);
    }

    private boolean blocked(Application app) {
        return Set.of("PAUSED_CERTIFICATION","WAITING_MERCHANT_CONFIRMATION","PAUSED_ORGANIZER").contains(app.getStatusCode())
                || "CERTIFICATION_INVALID".equals(app.getReassessmentCode()) || "ORGANIZER_INVALID".equals(app.getReassessmentCode());
    }

    private void reconcile(Application app,SecurityPrincipal p,FoodMarket market) {
        if("DRAFT".equals(app.getStatusCode()) || TERMINAL.contains(app.getStatusCode())) { return; }
        boolean decided="DECIDED".equals(app.getStatusCode());
        if(MARKET_TERMINAL.contains(market.getLifecycleStatus())) {
            if(!decided) { change(app,"ENDED_ACTIVITY","ACTIVITY_CANCELED_OR_ENDED","ACTIVITY",p); app.setCurrentMarker(false); save(app); settle(app,p,"COMPLETED"); }
            return;
        }
        CertificationSummaryVO summary=availableSummary(app.getMerchantRef());
        long subject=mapper.subjectCursor(app.getMerchantId()), qualification=mapper.qualificationCursor(app.getMerchantId());
        boolean lost=subject>app.getSubjectCursor() || qualification>app.getQualificationCursor();
        if(summary!=null && app.getCertificationBasisHash()!=null
                && !app.getCertificationBasisHash().equals(Sha256.hex(json(summary)))) {
            Check prior=mapper.latestCheck(app.getId());
            if(prior!=null) { lost |= expiredGap(read(prior.getSummaryJson(),CertificationSummaryVO.class),summary); }
        }
        if(summary==null || lost) {
            if(!"CERTIFICATION_INVALID".equals(app.getReassessmentCode())) {
                app.setResumeStatusCode(app.getStatusCode()); app.setReviewAccepted(false); app.setSpecialSatisfied(false);
                app.setReassessmentCode("CERTIFICATION_INVALID");
                if(decided) { decisionEffect(app,p,"WAITING_CERTIFICATION_REASSESSMENT","MERCHANT_CERTIFICATION_INVALID","CERTIFICATION"); }
                else { change(app,"PAUSED_CERTIFICATION","MERCHANT_CERTIFICATION_INVALID","CERTIFICATION",p); }
                app.setSubjectCursor(subject); app.setQualificationCursor(qualification); save(app); routeTodo(app,p);
            } else if(lost) {
                app.setSubjectCursor(subject); app.setQualificationCursor(qualification); save(app);
            }
            if(summary==null) { return; }
        }
        if("CERTIFICATION_INVALID".equals(app.getReassessmentCode())) {
            app.setReassessmentCode("REVIEW_REQUIRED");
            app.setCertificationBasisHash(Sha256.hex(json(summary)));
            if(!decided) { change(app,"WAITING_MERCHANT_CONFIRMATION","MERCHANT_CERTIFICATION_RECOVERED","CERTIFICATION",p); }
            save(app); routeTodo(app,p);
        }
        if(!organizerValid(market)) {
            if(!"ORGANIZER_INVALID".equals(app.getReassessmentCode())) {
                // 商户恢复确认状态独立保留，组织恢复不能抹掉该门禁。
                if(!decided && !Set.of("PAUSED_CERTIFICATION","WAITING_MERCHANT_CONFIRMATION").contains(app.getStatusCode())) {
                    app.setResumeStatusCode(app.getStatusCode()); change(app,"PAUSED_ORGANIZER","ORGANIZER_CERTIFICATION_INVALID","ORGANIZER",p);
                }
                app.setReassessmentCode("ORGANIZER_INVALID"); app.setReviewAccepted(false);
                if(decided) { decisionEffect(app,p,"WAITING_BASIS_REVIEW","ORGANIZER_CERTIFICATION_INVALID","ORGANIZER"); }
                save(app); routeTodo(app,p);
            }
            return;
        }
        long orgCursor=mapper.organizerCursor(app.getOrganizerId());
        if("ORGANIZER_INVALID".equals(app.getReassessmentCode()) || orgCursor>app.getOrganizerCursor()) {
            app.setReassessmentCode("REVIEW_REQUIRED"); app.setReviewAccepted(false); app.setOrganizerCursor(orgCursor);
            if(!decided && !Set.of("PAUSED_CERTIFICATION","WAITING_MERCHANT_CONFIRMATION").contains(app.getStatusCode())) {
                change(app,"WAITING_ORGANIZER_RECHECK","ORGANIZER_CERTIFICATION_RECOVERED","ORGANIZER",p);
            } else if(decided) { decisionEffect(app,p,"WAITING_BASIS_REVIEW","ORGANIZER_CERTIFICATION_RECOVERED","ORGANIZER"); }
            save(app); routeTodo(app,p);
        }
        boolean changed=!Objects.equals(app.getMarketBasisHash(),marketHash(market))
                || !Objects.equals(app.getCertificationBasisHash(),Sha256.hex(json(summary)))
                || (app.getMaterialBasisHash()!=null && !app.getMaterialBasisHash().equals(materialHash(app)));
        if(changed && !Set.of("PAUSED_CERTIFICATION","WAITING_MERCHANT_CONFIRMATION","WAITING_ORGANIZER_RECHECK").contains(app.getStatusCode())
                && !"BASIS_CHANGED".equals(app.getReassessmentCode())) {
            snapshot(app,p,market,summary,"REVIEW");
            basisChanged(app,p,"MATERIAL_BASIS_CHANGED"); save(app); routeTodo(app,p);
        }
    }

    private boolean expiredGap(CertificationSummaryVO old,CertificationSummaryVO current) {
        return gap(old.subject().expiresAt(),current.subject().effectiveAt()) || gap(old.qualification().expiresAt(),current.qualification().effectiveAt());
    }
    private boolean gap(LocalDateTime until,LocalDateTime effective) { return until!=null && effective!=null && until.isBefore(now()) && effective.isAfter(until); }

    private void basisChanged(Application app,SecurityPrincipal p,String reason) {
        app.setReviewAccepted(false); app.setSpecialSatisfied(false);
        if(Set.of("CERTIFICATION_INVALID","ORGANIZER_INVALID").contains(app.getReassessmentCode())) {
            transition(app,app.getStatusCode(),app.getStatusCode(),"BASIS_CHANGED",reason,null,p);
            return;
        }
        app.setReassessmentCode("BASIS_CHANGED");
        if("DECIDED".equals(app.getStatusCode())) { decisionEffect(app,p,"WAITING_BASIS_REVIEW","BASIS_CHANGED",reason); }
        else if(!Set.of("PAUSED_CERTIFICATION","WAITING_MERCHANT_CONFIRMATION","WAITING_ORGANIZER_RECHECK","PAUSED_ORGANIZER").contains(app.getStatusCode())) {
            change(app,"REVIEW_REQUIRED","BASIS_CHANGED",reason,p);
        }
    }

    private Check snapshot(Application app,SecurityPrincipal p,FoodMarket market,CertificationSummaryVO summary,String point) {
        Check check=new Check(); check.setCheckRef(refs.generate("hist")); check.setApplicationId(app.getId());
        check.setCheckpointCode(point); check.setSubjectCertificationVersion(summary.subject().certificationVersion());
        check.setQualificationCertificationVersion(summary.qualification().certificationVersion());
        check.setSummaryJson(json(summary)); check.setActivityBasisJson(json(basis(market))); check.setCheckedAt(now()); check.setCheckedByAccountId(p.accountId());
        inserted(mapper.insertCheck(check)); return check;
    }

    private void material(Application app,SecurityPrincipal p,String code,String summary,Long checkId,List<String> fileRefs) {
        Material material=new Material(); material.setMaterialRef(refs.generate("mat")); material.setApplicationId(app.getId());
        material.setMaterialCode(code); material.setMaterialVersion(app.getMaterialVersion()); material.setSummaryText(summary);
        material.setCertificationCheckId(checkId); material.setSubmittedByAccountId(p.accountId()); material.setCreatedAt(now());
        inserted(mapper.insertMaterial(material)); Set<String> unique=new HashSet<>();
        for(String ref:fileRefs) {
            if(!unique.add(ref)) { throw ApiExceptions.validation("同份材料的文件重复。"); }
            FileMetadataEntity file=mapper.freshFile(ref,app.getMerchantAccountId());
            if(file==null) { throw ApiExceptions.businessPrecondition("FILE_SCOPE_DENIED"); }
            FileLink link=new FileLink(); link.setActivityMaterialId(material.getId()); link.setFileMetadataId(file.getId()); link.setCreatedAt(now());
            inserted(mapper.insertFileLink(link)); inserted(mapper.bindFile(file.getId(),now()));
        }
    }

    private void requireConsent(Application app,FoodMarket market) {
        List<Material> materials=mapper.materials(app.getId(),app.getMaterialVersion());
        Set<String> present=new HashSet<>(materials.stream().map(Material::getMaterialCode).toList());
        MarketApplicationPolicy policy=policy(market);
        if(!present.containsAll(codes(policy.getMaterialCategoryCodes())) || materials.stream().noneMatch(m ->
                "MAT-ACT-002".equals(m.getMaterialCode()) && json(codes(policy.getConditionCodes())).equals(m.getSummaryText()))) {
            throw ApiExceptions.businessPrecondition("ADMISSION_MATERIAL_REQUIRED");
        }
    }

    private Review reviewRecord(Application app,SecurityPrincipal p,ReviewerAssignmentRecord reviewer,String conclusion,String affected,String reason,LocalDateTime dueAt) {
        Review record=new Review(); record.setReviewRef(refs.generate("review")); record.setApplicationId(app.getId());
        record.setReviewRound(app.getReviewRound()); record.setMaterialVersion(app.getMaterialVersion()); record.setReliedMaterialCodes(app.getReliedMaterialCodes()); record.setConclusionCode(conclusion); record.setAffectedScope(affected);
        record.setReasonSummary(reason); record.setDueAt(dueAt); record.setReviewerAccountId(p.accountId());
        record.setAssignmentRef(reviewer.getAssignmentRef()); record.setCreatedAt(now()); return record;
    }

    @Override
    @Transactional(rollbackFor=Exception.class)
    public AdmissionViews.Application checkBeforeExecution(SecurityPrincipal p,String ref) {
        Application app=mapper.selectApplication(ref,false);
        if(app==null) { throw ApiExceptions.notFound(); }
        scope.requireMarketAccess(p,app.getMarketRef(),"ONSITE_OPERATION_ASSIST");
        FoodMarket market=market(app.getMarketRef());
        app=mapper.selectApplication(ref,true);
        reconcile(app,p,market);
        CertificationSummaryVO summary=availableSummary(app.getMerchantRef());
        if(summary!=null && app.getSubmittedAt()!=null && !TERMINAL.contains(app.getStatusCode())) {
            snapshot(app,p,market,summary,"BEFORE_EXECUTION");
        }
        save(app); routeTodo(app,p);
        audit(app,p,"ADMISSION_BEFORE_EXECUTION_CHECKED",app.getReassessmentCode(),null);
        return view(app);
    }

    private Application access(SecurityPrincipal p,String ref,boolean lock) {
        Application app=mapper.selectApplication(ref,false); if(app==null) { throw ApiExceptions.notFound(); }
        ScopeGuard.RoleContext role=scope.resolveApprovedRole(p.accountId());
        if(RoleCodes.FOOD_MERCHANT.equals(role.roleCode())) {
            if(!p.accountId().equals(app.getMerchantAccountId())) { throw ApiExceptions.notFound(); }
        } else {
            scope.requireMarketAccess(p,app.getMarketRef(),"APPLICATION_REVIEW_ASSIST");
            if("DRAFT".equals(app.getStatusCode())) { throw ApiExceptions.notFound(); }
        }
        if(lock) { market(app.getMarketRef()); app=mapper.selectApplication(ref,true); }
        return app;
    }
    private Application owned(SecurityPrincipal p,String ref) {
        Application app=access(p,ref,true); MerchantEntity merchant=merchant(p);
        if(!merchant.getId().equals(app.getMerchantId())) { throw ApiExceptions.notFound(); }
        return app;
    }
    private MerchantEntity merchant(SecurityPrincipal p) {
        if(!RoleCodes.FOOD_MERCHANT.equals(scope.resolveApprovedRole(p.accountId()).roleCode())) { throw ApiExceptions.forbidden(); }
        MerchantEntity merchant=merchants.selectMerchantByAccountForUpdate(p.accountId());
        if(merchant==null || !"REGISTRATION_COMPLETED".equals(merchant.getRegistrationStatusCode())) { throw ApiExceptions.businessPrecondition("REGISTRATION_NOT_COMPLETED"); }
        return merchant;
    }
    private FoodMarket market(String ref) {
        FoodMarket market=markets.selectSlice1ByRefForUpdate(ref); if(market==null) { throw ApiExceptions.notFound(); } return market;
    }
    private void requireOpen(FoodMarket market) {
        allowed("OPEN".equals(market.getApplicationStatus()) && !MARKET_TERMINAL.contains(market.getLifecycleStatus()));
    }
    private void requireAllowedMerchantType(FoodMarket market, String merchantTypeCode) {
        String raw = market.getRecruitmentAllowedMerchantTypesJson();
        if (raw == null || raw.isBlank()) {
            return;
        }
        List<String> allowedTypes = codes(raw);
        if (!allowedTypes.isEmpty() && !allowedTypes.contains(merchantTypeCode)) {
            throw ApiExceptions.businessPrecondition("ACTIVITY_NOT_ELIGIBLE");
        }
    }
    private void savePublicationConsent(Application app, SecurityPrincipal p,
                                        AdmissionRequests.PublicationConsent req,
                                        IdempotencyGuard.Decision idem) {
        if (req == null) {
            return;
        }
        PublicationConsent existing = mapper.selectPublicationConsent(app.getId());
        LocalDateTime now = now();
        boolean granted = Boolean.TRUE.equals(req.consentGranted());
        if (granted) {
            boolean allowMerchant = Boolean.TRUE.equals(req.allowMerchantName());
            boolean allowBooth = Boolean.TRUE.equals(req.allowBoothName());
            if (!Boolean.TRUE.equals(req.scopeAcknowledged())) {
                throw ApiExceptions.validation("勾选活动期公开授权前，须确认已阅读展示字段、用途、活动期期限及活动后自动下线说明。");
            }
            if (!allowMerchant && !allowBooth) {
                throw ApiExceptions.validation("请至少选择一项拟公开展示字段（商户名称或摊位名称）。");
            }
            String displayName = req.merchantDisplayName() == null ? null : req.merchantDisplayName().trim();
            if (allowMerchant && (displayName == null || displayName.isEmpty())) {
                throw ApiExceptions.validation("勾选公开商户名称时，须填写确认对外展示的商户名称。");
            }
            if (!allowMerchant) {
                displayName = null;
            }
            PublicationConsent item = existing == null ? new PublicationConsent() : existing;
            long expected = existing == null ? 0L : existing.getVersion();
            item.setApplicationId(app.getId());
            item.setConsentGranted(true);
            item.setAllowMerchantName(allowMerchant);
            item.setAllowBoothName(allowBooth);
            item.setAuthorizedMerchantDisplayName(displayName);
            item.setPurposeSummary(CONSENT_PURPOSE_SUMMARY);
            item.setActivePeriodScopeSummary(CONSENT_ACTIVE_PERIOD_SUMMARY);
            item.setPostEventScopeSummary(CONSENT_POST_EVENT_SUMMARY);
            item.setConsentedAt(now);
            item.setWithdrawnAt(null);
            item.setWithdrawReason(null);
            item.setUpdatedAt(now);
            item.setVersion(existing == null ? 1L : expected + 1L);
            if (existing == null) {
                inserted(mapper.insertPublicationConsent(item));
            } else if (mapper.updatePublicationConsent(item, expected) != 1) {
                throw ApiExceptions.concurrencyConflict();
            }
            audit(app, p, "ADMISSION_PUBLICATION_CONSENT_GRANTED", "PUBLICATION_CONSENT_GRANTED", null);
        } else {
            PublicationConsent item = existing == null ? new PublicationConsent() : existing;
            long expected = existing == null ? 0L : existing.getVersion();
            boolean wasGranted = existing != null && Boolean.TRUE.equals(existing.getConsentGranted());
            item.setApplicationId(app.getId());
            item.setConsentGranted(false);
            item.setAllowMerchantName(false);
            item.setAllowBoothName(false);
            item.setAuthorizedMerchantDisplayName(null);
            item.setPurposeSummary(CONSENT_PURPOSE_SUMMARY);
            item.setActivePeriodScopeSummary(CONSENT_ACTIVE_PERIOD_SUMMARY);
            item.setPostEventScopeSummary(CONSENT_POST_EVENT_SUMMARY);
            String withdrawReason = "商户在提交或更新报名资料时选择不公开展示";
            if (wasGranted) {
                item.setWithdrawnAt(now);
                item.setWithdrawReason(withdrawReason);
            }
            item.setUpdatedAt(now);
            item.setVersion(existing == null ? 1L : expected + 1L);
            if (existing == null) {
                inserted(mapper.insertPublicationConsent(item));
            } else if (mapper.updatePublicationConsent(item, expected) != 1) {
                throw ApiExceptions.concurrencyConflict();
            }
            if (wasGranted) {
                audit(app, p, "ADMISSION_PUBLICATION_CONSENT_WITHDRAWN", "PUBLICATION_CONSENT_WITHDRAWN", null);
            }
            MarketCloseoutService closeoutService = closeoutServiceProvider == null
                    ? null : closeoutServiceProvider.getIfAvailable();
            if (closeoutService != null) {
                closeoutService.withdrawPublicationForConsentRevocation(p, app.getId(), withdrawReason, wasGranted);
            }
        }
    }
    private boolean organizerValid(FoodMarket market) {
        String ref=organizers.selectById(market.getOrganizerId()).getOrganizerRef();
        OrganizerCertificationCurrent current=organizerCertifications.selectByOrganizerRefForUpdate(ref);
        return current!=null && "APPROVED_VALID".equals(current.getCurrentEffectStatus())
                && (current.getCurrentValidFrom()==null || !current.getCurrentValidFrom().isAfter(now()))
                && (current.getCurrentValidUntil()==null || current.getCurrentValidUntil().isAfter(now()));
    }
    private void requireOrganizer(FoodMarket market) {
        if(!organizerValid(market)) { throw ApiExceptions.businessPrecondition("ORGANIZER_CERTIFICATION_NOT_APPROVED"); }
    }
    private ReviewerAssignmentRecord responsible(SecurityPrincipal p,Application app) {
        scope.requireMarketAccess(p,app.getMarketRef(),"APPLICATION_REVIEW_ASSIST");
        ReviewerAssignmentRecord current=currentReviewer(app);
        if(current==null || !p.accountId().equals(current.getAccountId())) { throw ApiExceptions.businessPrecondition("REVIEWER_NOT_CURRENT"); }
        return current;
    }
    private ReviewerAssignmentRecord currentReviewer(Application app) {
        ReviewerAssignmentRecord r=mapper.currentResponsible(app.getMarketId(),app.getOrganizerId(),now());
        if(r==null || r.getAssignedAt().isAfter(now()) || (r.getEndedAt()!=null && !r.getEndedAt().isAfter(now()))) { return null; }
        try {
            ScopeGuard.RoleContext role=scope.resolveApprovedRole(r.getAccountId());
            boolean member=role.currentMembers().stream().anyMatch(m -> m.getId().equals(r.getOrganizerMemberId()) && m.getOrganizerId().equals(app.getOrganizerId()));
            boolean permitted=RoleCodes.ORGANIZER_ADMIN.equals(role.roleCode()) || RoleCodes.ORGANIZER_STAFF.equals(role.roleCode());
            return member && permitted?r:null;
        } catch(BusinessException e) { return null; }
    }
    private MarketApplicationPolicy policy(FoodMarket market) {
        MarketApplicationPolicy p=policies.selectByMarketRef(market.getMarketRef()); if(p==null) { throw ApiExceptions.dependencyUnavailable(); } return p;
    }
    private AdmissionViews.ActivityBasis basis(FoodMarket market) {
        MarketApplicationPolicy p=policy(market);
        return new AdmissionViews.ActivityBasis(market.getVenueSummary(),market.getPlannedStartAt(),market.getPlannedEndAt(),
                p.getPolicyVersion(),codes(p.getConditionCodes()),codes(p.getMaterialCategoryCodes()));
    }
    private String marketHash(FoodMarket market) {
        return marketHash(basis(market));
    }
    private String marketHash(AdmissionViews.ActivityBasis b) {
        return Sha256.hex(json(List.of(b.venueSummary(),b.plannedStartAt().toString(),b.plannedEndAt().toString(),b.conditionCodes(),b.materialCodes())));
    }
    private String materialHash(Application app) {
        Set<String> relied=new HashSet<>(codes(app.getReliedMaterialCodes())); relied.addAll(Set.of("MAT-ACT-001","MAT-ACT-002"));
        List<FileLink> files=mapper.files(app.getId()); Map<String,String> basis=new TreeMap<>();
        for(Material m:mapper.materials(app.getId(),app.getMaterialVersion())) {
            if(relied.contains(m.getMaterialCode()) && !"MAT-ACT-003".equals(m.getMaterialCode())) {
                basis.put(m.getMaterialCode(),json(List.of(m.getSummaryText(),files.stream().filter(f -> f.getActivityMaterialId().equals(m.getId())).map(FileLink::getObjectRef).sorted().toList())));
            }
        }
        return Sha256.hex(json(basis));
    }
    private CertificationSummaryVO availableSummary(String ref) {
        try { return certifications.admissionSummary(ref); }
        catch(BusinessException e) { if(e.getErrorCode()==ErrorCode.SUMMARY_NOT_AVAILABLE || e.getErrorCode()==ErrorCode.REGISTRATION_NOT_COMPLETED) { return null; } throw e; }
    }
    private void captureCursors(Application app) {
        app.setSubjectCursor(mapper.subjectCursor(app.getMerchantId())); app.setQualificationCursor(mapper.qualificationCursor(app.getMerchantId()));
        app.setOrganizerCursor(mapper.organizerCursor(app.getOrganizerId()));
    }
    private IdempotencyGuard.Decision begin(Application app,SecurityPrincipal p,String action,String key,Object request) {
        return idempotency.begin("ADMISSION:"+action+":"+app.getApplicationRef()+":"+p.accountId(),key,request);
    }
    private void expected(Application app,Long version) { if(!app.getVersion().equals(version)) { throw ApiExceptions.concurrencyConflict(); } }
    private void save(Application app) {
        long version=app.getVersion(); app.setVersion(version+1); app.setUpdatedAt(now());
        if(mapper.updateApplication(app,version)!=1) { throw ApiExceptions.concurrencyConflict(); }
    }
    private void change(Application app,String next,String reason,String affected,SecurityPrincipal p) {
        if(!next.equals(app.getStatusCode())) { transition(app,app.getStatusCode(),next,reason,affected,null,p); app.setStatusCode(next); }
    }
    private void transition(Application app,String from,String to,String reason,String affected,Long decisionId,SecurityPrincipal p) {
        Transition t=new Transition(); t.setHistoryRef(refs.generate("hist")); t.setApplicationId(app.getId());
        t.setDecisionId(decisionId); t.setStateDimensionCode(decisionId==null?"APPLICATION":"DECISION_EFFECT");
        t.setFromStateCode(from); t.setToStateCode(to); t.setReasonCode(reason); t.setAffectedScope(affected); t.setActorAccountId(p.accountId()); t.setOccurredAt(now());
        inserted(mapper.insertTransition(t));
        audit(app,p,"ADMISSION_STATE_CHANGED",reason,null);
    }
    private void decisionEffect(Application app,SecurityPrincipal p,String effect,String reason,String affected) {
        Decision d=currentDecision(app); if(d!=null && !effect.equals(d.getEffectStatusCode())) {
            mapper.decisionEffect(app.getId(),effect); transition(app,d.getEffectStatusCode(),effect,reason,affected,d.getId(),p);
        }
    }
    private Decision currentDecision(Application app) { return mapper.decisions(app.getId()).stream().filter(d -> Boolean.TRUE.equals(d.getCurrentMarker())).findFirst().orElse(null); }
    private Special currentSpecial(Application app) { return mapper.specials(app.getId()).stream().filter(d -> Boolean.TRUE.equals(d.getCurrentMarker())).findFirst().orElse(null); }
    private void due(LocalDateTime due,FoodMarket market) {
        if(due==null || !due.isAfter(now()) || due.isAfter(market.getPlannedEndAt())) { throw ApiExceptions.validation("期限须由责任人明确设置，且不晚于该活动计划结束节点。"); }
    }
    private void audit(Application app,SecurityPrincipal p,String action,String reason,IdempotencyGuard.Decision idem) {
        audits.record(new AuditEvent(refs.generate("evt"),"HUMAN",p.accountId(),scope.resolveApprovedRole(p.accountId()).roleCode(),
                app.getOrganizerId(),app.getMarketId(),action,"ACTIVITY_APPLICATION",app.getApplicationRef(),"SUCCESS",reason,null,
                idem==null?null:idem.scope(),idem==null?null:idem.keyHash(),idem==null?null:idem.requestFingerprint(),"ACTIVITY_APPLICATION",app.getApplicationRef(),now()));
    }
    private void settle(Application app,SecurityPrincipal p,String state) { mapper.settleTodos(app.getApplicationRef(),p.accountId(),now(),state); }
    private void routeTodo(Application app,SecurityPrincipal p) {
        if("DRAFT".equals(app.getStatusCode())) { return; }
        settle(app,p,"TRANSFERRED");
        if(TERMINAL.contains(app.getStatusCode()) || ("DECIDED".equals(app.getStatusCode()) && "CLEAR".equals(app.getReassessmentCode()))) { return; }
        Special special=currentSpecial(app);
        boolean merchant=Set.of("CORRECTION_REQUIRED","WAITING_MERCHANT_CONFIRMATION").contains(app.getStatusCode())
                || (special!=null && special.getReviewRound().equals(app.getReviewRound()) && "SUPPLEMENT_REQUIRED".equals(special.getConclusionCode()));
        ReviewerAssignmentRecord reviewer=currentReviewer(app);
        Long assignee=merchant?app.getMerchantAccountId():(reviewer==null?mapper.organizerAdmin(app.getOrganizerId(),now()):reviewer.getAccountId());
        if(assignee==null) { throw ApiExceptions.requiredTodoUnavailable(); }
        todos.createRequired(new TodoService.TodoCommand(assignee,merchant?null:app.getOrganizerId(),merchant?null:app.getMarketId(),
                "ADMISSION:"+app.getApplicationRef()+":"+app.getVersion(),merchant?"ADMISSION_MERCHANT_ACTION":reviewer==null?"ADMISSION_RESPONSIBILITY_GOVERNANCE":"ADMISSION_REVIEW",
                "活动申请需要人工处理","请依据申请当前状态处理；AI 不形成活动结论。",app.getCorrectionDueAt()));
        if (!merchant) {
            String todoNoticeKey = "TODO:ADMISSION:" + app.getApplicationRef() + ":" + app.getVersion();
            notifications.schedule(new PostCommitSupportService.CommittedEvent(todoNoticeKey,
                    List.of(new NoticeService.NotificationCommand(assignee, app.getOrganizerId(), app.getMarketId(),
                            todoNoticeKey, "TODO_REVIEW_REMINDER", "待办待审提醒：活动报名待处理",
                            "有活动报名申请（" + app.getApplicationRef() + "）等待您及时核对处理。",
                            p.accountId(), "/activity-applications/" + app.getApplicationRef(), app.getCorrectionDueAt(), p.accountId())),
                    app.getOrganizerId(), app.getMarketId()));
        }
    }
    private void notice(Application app,String text) {
        notice(app, "活动申请状态已更新", text, null, app.getCorrectionDueAt());
    }
    private void notice(Application app, String title, String text, Long ownerAccountId, LocalDateTime dueAt) {
        notifications.schedule(new PostCommitSupportService.CommittedEvent("ADMISSION:"+app.getApplicationRef()+":"+app.getVersion(),
                List.of(new NoticeService.NotificationCommand(app.getMerchantAccountId(),null,null,"ADMISSION:"+app.getApplicationRef()+":"+app.getVersion(),
                        "ACTIVITY_ADMISSION",title,text,ownerAccountId,"/activity-applications/"+app.getApplicationRef(),dueAt,ownerAccountId)),null,null));
    }
    private ServiceResult<AdmissionViews.Application> result(Application app,boolean replay) { return new ServiceResult<>(view(app),replay); }
    private AdmissionViews.Application view(Application app) {
        Check check=mapper.latestCheck(app.getId());
        AdmissionViews.CertificationCheck checkView=check==null?null:new AdmissionViews.CertificationCheck(check.getCheckRef(),check.getCheckpointCode(),check.getCheckedAt(),
                read(check.getSummaryJson(),CertificationSummaryVO.class),read(check.getActivityBasisJson(),AdmissionViews.ActivityBasis.class));
        List<FileLink> files=mapper.files(app.getId());
        List<AdmissionViews.Material> materials=mapper.materials(app.getId(),app.getMaterialVersion()).stream().map(m -> new AdmissionViews.Material(m.getMaterialRef(),m.getMaterialCode(),
                m.getMaterialVersion(),m.getSummaryText(),files.stream().filter(f -> f.getActivityMaterialId().equals(m.getId())).map(FileLink::getObjectRef).toList())).toList();
        List<AdmissionViews.Review> reviews=mapper.reviews(app.getId()).stream().map(r -> new AdmissionViews.Review(r.getReviewRef(),r.getReviewRound(),r.getConclusionCode(),r.getLocationMatch(),
                r.getTimeMatch(),r.getProjectsMatch(),r.getAffectedScope(),r.getReasonSummary(),r.getDueAt(),r.getAssignmentRef(),r.getCreatedAt())).toList();
        List<AdmissionViews.Special> specials=mapper.specials(app.getId()).stream().map(s -> new AdmissionViews.Special(s.getSpecialRef(),s.getReviewRound(),s.getConclusionCode(),s.getBasisSummary(),
                s.getDueAt(),s.getAssignmentRef(),s.getCreatedAt())).toList();
        List<Decision> decisions=mapper.decisions(app.getId());
        List<AdmissionViews.Decision> decisionViews=decisions.stream().map(d -> new AdmissionViews.Decision(d.getDecisionRef(),d.getConclusionCode(),d.getEffectStatusCode(),
                decisions.stream().filter(old -> old.getId().equals(d.getPreviousDecisionId())).map(Decision::getDecisionRef).findFirst().orElse(null),d.getReasonSummary(),d.getAssignmentRef(),d.getCreatedAt())).toList();
        PublicationConsent consent = mapper.selectPublicationConsent(app.getId());
        AdmissionViews.PublicationConsent consentView = consent == null
                ? new AdmissionViews.PublicationConsent(false, false, false, null,
                        CONSENT_PURPOSE_SUMMARY, CONSENT_ACTIVE_PERIOD_SUMMARY, CONSENT_POST_EVENT_SUMMARY,
                        null, null, null, 0L)
                : new AdmissionViews.PublicationConsent(Boolean.TRUE.equals(consent.getConsentGranted()),
                        Boolean.TRUE.equals(consent.getAllowMerchantName()),
                        Boolean.TRUE.equals(consent.getAllowBoothName()),
                        consent.getAuthorizedMerchantDisplayName(),
                        consent.getPurposeSummary() != null ? consent.getPurposeSummary() : CONSENT_PURPOSE_SUMMARY,
                        consent.getActivePeriodScopeSummary() != null ? consent.getActivePeriodScopeSummary() : CONSENT_ACTIVE_PERIOD_SUMMARY,
                        consent.getPostEventScopeSummary() != null ? consent.getPostEventScopeSummary() : CONSENT_POST_EVENT_SUMMARY,
                        consent.getConsentedAt(), consent.getWithdrawnAt(), consent.getWithdrawReason(),
                        consent.getVersion() == null ? 0L : consent.getVersion());
        return new AdmissionViews.Application(app.getApplicationRef(),app.getMarketRef(),app.getMerchantRef(),app.getMerchantTypeCode(),app.getStatusCode(),app.getReassessmentCode(),app.getVersion(),app.getMaterialVersion(),
                app.getReviewRound(),app.getReviewAccepted(),app.getSpecialRequired(),app.getSpecialSatisfied(),app.getCorrectionDueAt(),app.getSubmittedAt(),
                basis(markets.selectByRef(app.getMarketRef())),checkView,materials,reviews,specials,decisionViews,consentView);
    }
    private List<String> codes(String value) {
        try { List<String> list=json.readValue(value,new TypeReference<List<String>>(){}); return list.stream().distinct().sorted().toList(); }
        catch(JsonProcessingException e) { throw ApiExceptions.dependencyUnavailable(); }
    }
    private String json(Object value) { try { return json.writeValueAsString(value); } catch(JsonProcessingException e) { throw ApiExceptions.dependencyUnavailable(); } }
    private <T>T read(String value,Class<T> type) { try { return json.readValue(value,type); } catch(JsonProcessingException e) { throw ApiExceptions.dependencyUnavailable(); } }
    private void allowed(boolean value) { if(!value) { throw ApiExceptions.businessPrecondition("ADMISSION_NOT_ALLOWED"); } }
    private void inserted(int count) { if(count!=1) { throw ApiExceptions.dependencyUnavailable(); } }
    private LocalDateTime now() { return LocalDateTime.now(ZoneOffset.UTC); }
}
