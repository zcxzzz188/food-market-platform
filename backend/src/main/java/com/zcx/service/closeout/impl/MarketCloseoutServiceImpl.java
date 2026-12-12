package com.zcx.service.closeout.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.dto.closeout.CloseoutRequests;
import com.zcx.domain.entity.admission.AdmissionRecords;
import com.zcx.domain.entity.closeout.CloseoutRecords.*;
import com.zcx.domain.entity.market.FoodMarket;
import com.zcx.domain.entity.onsite.OnsiteRecords.Allocation;
import com.zcx.domain.entity.onsite.OnsiteRecords.Participation;
import com.zcx.domain.vo.admission.AdmissionViews;
import com.zcx.domain.vo.closeout.CloseoutViews;
import com.zcx.mapper.closeout.MarketCloseoutMapper;
import com.zcx.mapper.admission.ActivityAdmissionMapper;
import com.zcx.mapper.market.FoodMarketMapper;
import com.zcx.mapper.onsite.OnsiteMapper;
import com.zcx.mapper.merchant.MerchantCertificationQueryMapper;
import com.zcx.domain.entity.merchant.MerchantEntity;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ScopeGuard;
import com.zcx.service.ServiceResult;
import com.zcx.service.admission.ActivityAdmissionService;
import com.zcx.service.admission.impl.ActivityAdmissionServiceImpl;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.closeout.MarketCloseoutService;
import com.zcx.service.notice.TodoService;
import com.zcx.service.notice.NoticeService;
import com.zcx.service.notice.PostCommitSupportService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

@Service
@Lazy
@RequiredArgsConstructor
// 等待市集锁后须读取最新已提交事实，避免授权查询先建立的旧快照影响结束检查。
public class MarketCloseoutServiceImpl implements MarketCloseoutService {
    private final MarketCloseoutMapper mapper;
    private final ActivityAdmissionMapper admissions;
    private final FoodMarketMapper markets;
    private final OnsiteMapper onsite;
    private final MerchantCertificationQueryMapper merchants;
    private final ActivityAdmissionService admission;
    private final ScopeGuard scope;
    private final IdempotencyGuard idempotency;
    private final RequiredAuditService audits;
    private final TodoService todos;
    private final PostCommitSupportService notifications;
    private final ExternalRefGenerator refs;
    private final ObjectMapper json;

    @Override
    @Transactional(readOnly=true)
    public CloseoutViews.Completion completion(SecurityPrincipal p,String marketRef) {
        scope.requireMarketAdmin(p,marketRef);
        return completionView(marketRef);
    }

    @Override
    @Transactional(rollbackFor=Exception.class,isolation=Isolation.READ_COMMITTED)
    public ServiceResult<CloseoutViews.Completion> check(SecurityPrincipal p,String marketRef,CloseoutRequests.Command r,String key) {
        scope.requireMarketAdmin(p,marketRef);
        FoodMarket market=lockMarket(marketRef);
        IdempotencyGuard.Decision idem=begin(p,marketRef,"END_CHECK",key,r);
        if(idem.replayed()) { return new ServiceResult<>(completionView(marketRef),true); }
        eligibleForCheck(market);
        Completion old=mapper.completion(marketRef);
        expected(old==null?0:old.getVersion(),r.expectedVersion());
        require(old==null || "END_CHECKING".equals(old.getStateCode()),"CLOSEOUT_FINAL");
        saveCheck(p,market,old,"END_CHECKING",r.reasonSummary(),idem);
        return new ServiceResult<>(completionView(marketRef),false);
    }

    @Override
    @Transactional(rollbackFor=Exception.class,isolation=Isolation.READ_COMMITTED)
    public ServiceResult<CloseoutViews.Completion> finish(SecurityPrincipal p,String marketRef,CloseoutRequests.Command r,String key,boolean minimal) {
        scope.requireMarketAdmin(p,marketRef);
        FoodMarket market=lockMarket(marketRef);
        IdempotencyGuard.Decision idem=begin(p,marketRef,minimal?"MINIMAL_ARCHIVE":"NORMAL_COMPLETE",key,r);
        if(idem.replayed()) { return new ServiceResult<>(completionView(marketRef),true); }
        eligibleForCheck(market);
        Completion old=mapper.completion(marketRef);
        expected(old==null?0:old.getVersion(),r.expectedVersion());
        require(old!=null && "END_CHECKING".equals(old.getStateCode()),"CLOSEOUT_FINAL");
        Counts counts=mapper.counts(marketRef);
        require(minimal?counts.total()>0:counts.total()==0,"CLOSEOUT_UNRESOLVED");
        saveCheck(p,market,old,minimal?"MINIMAL_ARCHIVED":"NORMAL_COMPLETED",r.reasonSummary(),idem);
        return new ServiceResult<>(completionView(marketRef),false);
    }

    @Override
    @Transactional(readOnly=true)
    public CloseoutViews.Page<CloseoutViews.Check> history(SecurityPrincipal p,String marketRef,CloseoutRequests.Query q) {
        scope.requireMarketAdmin(p,marketRef);
        return page(q,()->mapper.checks(marketRef),this::checkView);
    }

    private void saveCheck(SecurityPrincipal p,FoodMarket market,Completion old,String state,String reason,IdempotencyGuard.Decision idem) {
        Counts counts=mapper.counts(market.getMarketRef());
        Check check=new Check(); check.setCheckRef(refs.generate("eck")); check.setMarketRef(market.getMarketRef());
        check.setOpenRectifications(counts.getOpenRectifications()); check.setUnhandledInspections(counts.getUnhandledInspections());
        check.setPendingAttendance(counts.getPendingAttendance());
        // 结束后的认证现状只留本检查点事实，不把平台后续变化倒写成现场异常或历史决定。
        check.setCertificationSnapshot(mapper.certificationSnapshot(market.getMarketRef(),now()));
        check.setResultCode(state); check.setReasonSummary(reason); check.setActorAccountId(p.accountId());
        check.setRecordedAt(now()); check.setVersion(old==null?1:old.getVersion()+1);
        changed(mapper.insertCheck(check));
        Completion item=new Completion(); item.setMarketRef(market.getMarketRef()); item.setStateCode(state);
        item.setLatestCheckRef(check.getCheckRef()); item.setVersion(check.getVersion());
        changed(old==null?mapper.insertCompletion(item):mapper.updateCompletion(item,old.getVersion()));
        audit(p,market,"MARKET_"+state,"FOOD_MARKET",market.getMarketRef(),reason,idem);
        mapper.settleCloseoutTodos(market.getMarketRef(),p.accountId());
        notify(p.accountId(),market,"CLOSEOUT:"+check.getCheckRef(),"结束检查或归档已追加人工记录；最小归档不等于异常已解决。");
        if("END_CHECKING".equals(state)) {
            todos.createRequired(new TodoService.TodoCommand(p.accountId(),market.getOrganizerId(),market.getId(),
                    check.getCheckRef(),"MARKET_CLOSEOUT_REVIEW","结束检查等待人工形成结果","检查三类异常后明确选择正常完成或最小归档。",null));
        }
    }

    private void eligibleForCheck(FoodMarket market) {
        boolean ended="FACT_ENDED".equals(market.getLifecycleStatus());
        boolean stopped=Set.of("CANCELED","TERMINATED").contains(market.getLifecycleStatus());
        require(ended || stopped && mapper.factCount(market.getMarketRef())>0,"CLOSEOUT_NOT_ALLOWED");
    }

    @Override
    @Transactional(readOnly=true)
    public CloseoutViews.Publication publication(SecurityPrincipal p,String onsiteRef) {
        Participation site=siteAccess(p,onsiteRef,false);
        Publication item=mapper.byOnsite(onsiteRef);
        if(item==null) { throw ApiExceptions.notFound(); }
        return publicationView(item,markets.selectByRef(site.getMarketRef()));
    }

    @Override
    @Transactional(rollbackFor=Exception.class,isolation=Isolation.READ_COMMITTED)
    public ServiceResult<CloseoutViews.Publication> propose(SecurityPrincipal p,String onsiteRef,CloseoutRequests.Publication r,String key) {
        Participation site=siteAccess(p,onsiteRef,true);
        FoodMarket market=lockMarket(site.getMarketRef());
        IdempotencyGuard.Decision idem=begin(p,onsiteRef,"PUBLICATION_PROPOSE",key,r);
        Publication old=mapper.byOnsite(onsiteRef);
        if(idem.replayed()) { return new ServiceResult<>(publicationView(old,market),true); }
        expected(old==null?0:old.getVersion(),r.expectedVersion());
        require(old==null || !periodMatches(old,market) || !"PUBLISHED".equals(old.getStateCode()),"PUBLICATION_CONFIRMATION_REQUIRED");
        require(r.merchantDisplayName()!=null && !r.merchantDisplayName().isBlank()
                || r.boothDisplayName()!=null && !r.boothDisplayName().isBlank(),"PUBLICATION_CONFIRMATION_REQUIRED");
        require(r.merchantDisplayName()==null || !r.merchantDisplayName().isBlank(),"PUBLICATION_CONFIRMATION_REQUIRED");
        require(r.boothDisplayName()==null || !r.boothDisplayName().isBlank(),"PUBLICATION_CONFIRMATION_REQUIRED");
        require(!"CANCELED".equals(market.getLifecycleStatus()),"PUBLICATION_CONFIRMATION_REQUIRED");
        if(!ended(market)) { activeBasis(p,site); }
        Publication item=old==null?new Publication():old;
        item.setPublicationRef(old==null?refs.generate("pub"):old.getPublicationRef()); item.setOnsiteId(site.getId());
        item.setOnsiteRef(onsiteRef); item.setMarketRef(site.getMarketRef()); item.setMerchantAccountId(site.getMerchantAccountId());
        item.setPeriodCode(ended(market)?"POST_EVENT":"ACTIVE"); item.setStateCode("PENDING");
        item.setMerchantDisplayName(r.merchantDisplayName()); item.setBoothDisplayName(r.boothDisplayName());
        item.setBasisSummary(r.basisSummary()); item.setMerchantConfirmed(false);
        item.setConsentSourceCode("MANUAL_CONFIRMATION");
        long expected=old==null?0:old.getVersion(); item.setVersion(expected+1);
        changed(old==null?mapper.insertPublication(item):mapper.updatePublication(item,expected));
        recordPublication(p,market,item,"PROPOSE",r.basisSummary(),idem);
        publicationTodo(p,market,item,item.getMerchantDisplayName()!=null);
        return new ServiceResult<>(publicationView(item,market),false);
    }

    @Override
    @Transactional(rollbackFor=Exception.class,isolation=Isolation.READ_COMMITTED)
    public ServiceResult<CloseoutViews.Publication> confirm(SecurityPrincipal p,String ref,CloseoutRequests.Command r,String key) {
        Publication first=publicationAccess(p,ref,false);
        if(!"FOOD_MERCHANT".equals(role(p)) || !first.getMerchantAccountId().equals(p.accountId())) { throw ApiExceptions.forbidden(); }
        FoodMarket market=lockMarket(first.getMarketRef()); Publication item=mapper.publication(ref);
        IdempotencyGuard.Decision idem=begin(p,ref,"PUBLICATION_MERCHANT_CONFIRM",key,r);
        if(idem.replayed()) { return new ServiceResult<>(publicationView(item,market),true); }
        expected(item.getVersion(),r.expectedVersion());
        MerchantEntity merchant=merchants.selectMerchantByAccountForUpdate(p.accountId());
        require(merchant!=null && "REGISTRATION_COMPLETED".equals(merchant.getRegistrationStatusCode()),"REGISTRATION_NOT_COMPLETED");
        require("PENDING".equals(item.getStateCode()) && item.getMerchantDisplayName()!=null && periodMatches(item,market),"PUBLICATION_CONFIRMATION_REQUIRED");
        item.setMerchantConfirmed(true); savePublication(item);
        recordPublication(p,market,item,"MERCHANT_CONFIRMED",r.reasonSummary(),idem);
        publicationTodo(p,market,item,false);
        return new ServiceResult<>(publicationView(item,market),false);
    }

    @Override
    @Transactional(rollbackFor=Exception.class,isolation=Isolation.READ_COMMITTED)
    public ServiceResult<CloseoutViews.Publication> decide(SecurityPrincipal p,String ref,CloseoutRequests.PublicationDecision r,String key) {
        Publication first=publicationAccess(p,ref,true);
        FoodMarket market=lockMarket(first.getMarketRef()); Publication item=mapper.publication(ref);
        IdempotencyGuard.Decision idem=begin(p,ref,"PUBLICATION_"+r.actionCode(),key,r);
        if(idem.replayed()) { return new ServiceResult<>(publicationView(item,market),true); }
        expected(item.getVersion(),r.expectedVersion());
        if("PUBLISH".equals(r.actionCode())) {
            require("PENDING".equals(item.getStateCode()) && periodMatches(item,market)
                    && (item.getMerchantDisplayName()==null || item.isMerchantConfirmed())
                    && "PUBLISHED".equals(market.getPublicStatus()),"PUBLICATION_CONFIRMATION_REQUIRED");
            if(!ended(market)) { activeBasis(p,onsite.participation(item.getOnsiteRef(),false)); }
            item.setStateCode("PUBLISHED");
        } else {
            require("WITHDRAW".equals(r.actionCode()) && periodMatches(item,market)
                    && Set.of("PENDING","PUBLISHED").contains(item.getStateCode()),"PUBLICATION_CONFIRMATION_REQUIRED");
            item.setStateCode("WITHDRAWN"); item.setMerchantConfirmed(false);
        }
        savePublication(item); recordPublication(p,market,item,r.actionCode(),r.reasonSummary(),idem);
        mapper.settlePublicationTodos(item.getPublicationRef(),p.accountId());
        notify(item.getMerchantAccountId(),market,"PUBLICATION:"+item.getPublicationRef()+":"+item.getVersion(),"本对象公开范围已有人工记录；事实结束后活动期公开不再适用。");
        return new ServiceResult<>(publicationView(item,market),false);
    }

    @Override
    @Transactional(readOnly=true)
    public CloseoutViews.Page<CloseoutViews.PublicationHistory> publicationHistory(SecurityPrincipal p,String ref,CloseoutRequests.Query q) {
        publicationAccess(p,ref,false);
        return page(q,()->mapper.publicationHistory(ref),h->new CloseoutViews.PublicationHistory(h.getHistoryRef(),h.getPublicationRef(),
                h.getActionCode(),h.getSnapshotJson(),h.getActorAccountRef(),h.getRecordedAt(),h.getVersion()));
    }

    @Override
    @Transactional(readOnly=true)
    public CloseoutViews.Page<CloseoutViews.PublicParticipation> publicList(String marketRef,CloseoutRequests.Query q) {
        FoodMarket market=markets.selectPublicSlice1(marketRef,now());
        if(market==null || !"PUBLISHED".equals(market.getPublicStatus())) { throw ApiExceptions.notFound(); }
        return page(q,()->mapper.publicParticipations(marketRef),Function.identity());
    }

    private static final String RECHECK_RULE_NOTICE =
            "变更后须重新核对范围：① 拟公开商户展示名称与商户报名授权名称不一致；② 市集由活动期进入活动后（POST_EVENT）；③ 商户主动撤回授权或取消公开；④ 商户双认证失效或参加决定进入待重判/重审。发生上述任一变更时，原报名授权自动失效，不得绕过重核直接公开。";

    @Override
    @Transactional(readOnly=true)
    public CloseoutViews.BatchPreview batchPreview(SecurityPrincipal p,String marketRef) {
        scope.requireMarketAdmin(p,marketRef);
        FoodMarket market=markets.selectByRef(marketRef);
        if(market==null || market.getLifecycleStatus()==null) { throw ApiExceptions.notFound(); }
        boolean marketEnded=ended(market);
        boolean marketPublished="PUBLISHED".equals(market.getPublicStatus());
        List<AllocatedPublicationCandidate> candidates=mapper.allocatedCandidates(marketRef);
        List<CloseoutViews.BatchPreviewItem> items=new ArrayList<>();
        int consented=0, unconsented=0, withdrawn=0, alreadyPublished=0, publishable=0;
        for(AllocatedPublicationCandidate c : candidates) {
            String consentStatus;
            if(Boolean.TRUE.equals(c.getConsentGranted()) && c.getWithdrawnAt()==null) {
                consentStatus="GRANTED"; consented++;
            } else if(c.getWithdrawnAt()!=null) {
                consentStatus="WITHDRAWN"; withdrawn++;
            } else {
                consentStatus="NOT_GRANTED"; unconsented++;
            }
            boolean allowMerchant=Boolean.TRUE.equals(c.getAllowMerchantName());
            boolean allowBooth=Boolean.TRUE.equals(c.getAllowBoothName());
            String previewMerchant="GRANTED".equals(consentStatus) && allowMerchant
                    ? blankToNull(c.getAuthorizedMerchantDisplayName()) : null;
            String boothDisplay=blankToNull(c.getBoothLabel())!=null ? c.getBoothLabel().trim() : blankToNull(c.getBoothCode());
            String previewBooth="GRANTED".equals(consentStatus) && allowBooth ? boothDisplay : null;

            String pubState;
            if(c.getPublicationRef()==null) {
                pubState="NONE";
            } else if(!"CANCELED".equals(market.getLifecycleStatus())
                    && Objects.equals(c.getPublicationPeriodCode(), marketEnded ? "POST_EVENT" : "ACTIVE")) {
                pubState=c.getPublicationStateCode();
            } else {
                pubState="ENDED_OFFLINE";
            }
            if("PUBLISHED".equals(pubState)) { alreadyPublished++; }

            String ineligibleReason=null;
            if(marketEnded) {
                ineligibleReason="本场市集已事实结束，活动后长期展示不可沿用报名授权，须逐对象重新提案并经商户再次确认。";
            } else if(!marketPublished) {
                ineligibleReason="本场市集尚未发布活动期公开，请先发布市集公开状态后再批量发布摊位。";
            } else if("WITHDRAWN".equals(consentStatus)) {
                ineligibleReason="商户已主动撤回公开授权，未经重新确认不得纳入公示。";
            } else if(!"GRANTED".equals(consentStatus)) {
                ineligibleReason="商户报名时未勾选公开展示授权，不得公开。";
            } else if(previewMerchant==null && previewBooth==null) {
                ineligibleReason="商户未授权可展示的商户名或摊位名字段。";
            } else if(!hasCurrentAllowDecisionReadOnly(c.getApplicationRef())) {
                ineligibleReason="该商户当前参加决定或资格状态待重审，暂停公开。";
            } else if("PUBLISHED".equals(pubState)
                    && Objects.equals(previewMerchant, c.getPublicationMerchantDisplayName())
                    && Objects.equals(previewBooth, c.getPublicationBoothDisplayName())) {
                ineligibleReason="当前已按授权字段处于活动期公开状态，无需重复发布。";
            }
            boolean eligible=ineligibleReason==null;
            if(eligible) { publishable++; }
            items.add(new CloseoutViews.BatchPreviewItem(
                    c.getOnsiteRef(), c.getApplicationRef(), c.getMerchantRef(),
                    c.getBoothCode(), c.getBoothLabel(), consentStatus,
                    allowMerchant, allowBooth, c.getAuthorizedMerchantDisplayName(),
                    c.getConsentedAt(), c.getWithdrawnAt(),
                    c.getPublicationRef(), pubState, c.getPublicationVersion(),
                    c.getPublicationConsentSourceCode(), previewMerchant, previewBooth,
                    eligible, ineligibleReason));
        }
        return new CloseoutViews.BatchPreview(
                marketRef, market.getLifecycleStatus(), market.getPublicStatus(),
                candidates.size(), consented, unconsented, withdrawn, alreadyPublished, publishable,
                ActivityAdmissionServiceImpl.CONSENT_ACTIVE_PERIOD_SUMMARY,
                ActivityAdmissionServiceImpl.CONSENT_POST_EVENT_SUMMARY,
                RECHECK_RULE_NOTICE, items);
    }

    @Override
    @Transactional(rollbackFor=Exception.class,isolation=Isolation.READ_COMMITTED)
    public ServiceResult<CloseoutViews.BatchPublishResult> batchPublish(SecurityPrincipal p,String marketRef,CloseoutRequests.BatchPublish r,String key) {
        scope.requireMarketAdmin(p,marketRef);
        FoodMarket market=lockMarket(marketRef);
        IdempotencyGuard.Decision idem=begin(p,marketRef,"PUBLICATION_BATCH_PUBLISH",key,r);
        Set<String> uniqueRefs=new LinkedHashSet<>(r.onsiteRefs());
        if(idem.replayed()) {
            List<CloseoutViews.Publication> views=new ArrayList<>();
            for(String onsiteRef : uniqueRefs) {
                Publication pub=mapper.byOnsite(onsiteRef);
                if(pub!=null) { views.add(publicationView(pub,market)); }
            }
            return new ServiceResult<>(new CloseoutViews.BatchPublishResult(marketRef,0,views.size(),views),true);
        }
        require(!ended(market) && "PUBLISHED".equals(market.getPublicStatus()),"PUBLICATION_CONFIRMATION_REQUIRED");
        List<CloseoutViews.Publication> publishedViews=new ArrayList<>();
        int publishedCount=0, skippedCount=0;
        for(String onsiteRef : uniqueRefs) {
            Participation site=onsite.participation(onsiteRef,false);
            if(site==null || !marketRef.equals(site.getMarketRef())) { throw ApiExceptions.notFound(); }
            Publication old=mapper.byOnsite(onsiteRef);
            require(old==null || !"ACTIVE".equals(old.getPeriodCode())
                    || !("WITHDRAWN".equals(old.getStateCode()) || ("MANUAL_CONFIRMATION".equals(old.getConsentSourceCode())
                    && "PENDING".equals(old.getStateCode()))),"PUBLICATION_CONFIRMATION_REQUIRED");
            activeBasis(p,site);
            Allocation alloc=onsite.currentAllocation(site.getId());
            require(alloc!=null,"PUBLICATION_CONFIRMATION_REQUIRED");
            AdmissionRecords.PublicationConsent consent=admissions.selectPublicationConsent(site.getApplicationId());
            require(consent!=null && Boolean.TRUE.equals(consent.getConsentGranted()) && consent.getWithdrawnAt()==null,
                    "PUBLICATION_CONFIRMATION_REQUIRED");
            String merchantDisplay=Boolean.TRUE.equals(consent.getAllowMerchantName())
                    ? blankToNull(consent.getAuthorizedMerchantDisplayName()) : null;
            String boothDisplay=Boolean.TRUE.equals(consent.getAllowBoothName())
                    ? (blankToNull(alloc.getBoothLabel())!=null ? alloc.getBoothLabel().trim() : blankToNull(alloc.getBoothCode()))
                    : null;
            require(merchantDisplay!=null || boothDisplay!=null,"PUBLICATION_CONFIRMATION_REQUIRED");

            if(old!=null && "ACTIVE".equals(old.getPeriodCode()) && "PUBLISHED".equals(old.getStateCode())
                    && Objects.equals(old.getMerchantDisplayName(),merchantDisplay)
                    && Objects.equals(old.getBoothDisplayName(),boothDisplay)) {
                skippedCount++;
                publishedViews.add(publicationView(old,market));
                continue;
            }
            Publication item=old==null ? new Publication() : old;
            long expected=old==null ? 0L : old.getVersion();
            item.setPublicationRef(old==null ? refs.generate("pub") : old.getPublicationRef());
            item.setOnsiteId(site.getId());
            item.setOnsiteRef(onsiteRef);
            item.setApplicationId(site.getApplicationId());
            item.setApplicationRef(site.getApplicationRef());
            item.setMarketRef(marketRef);
            item.setMerchantAccountId(site.getMerchantAccountId());
            item.setPeriodCode("ACTIVE");
            item.setStateCode("PUBLISHED");
            item.setMerchantDisplayName(merchantDisplay);
            item.setBoothDisplayName(boothDisplay);
            item.setBasisSummary(r.basisSummary().trim());
            item.setMerchantConfirmed(merchantDisplay!=null);
            item.setConsentSourceCode("APPLICATION_CONSENT");
            item.setVersion(expected+1L);
            changed(old==null ? mapper.insertPublication(item) : mapper.updatePublication(item,expected));
            recordPublication(p,market,item,"BATCH_PUBLISH",r.basisSummary().trim(),null);
            mapper.settlePublicationTodos(item.getPublicationRef(),p.accountId());
            notify(item.getMerchantAccountId(),market,"PUBLICATION:"+item.getPublicationRef()+":"+item.getVersion(),
                    "主办方已按您报名时的活动期公开授权，在本次市集公开页展示商户/摊位信息；您可随时单点撤回下线，活动事实结束后也将自动下线。");
            publishedCount++;
            publishedViews.add(publicationView(item,market));
        }
        audit(p,market,"PARTICIPATION_PUBLICATION_BATCH_PUBLISH","FOOD_MARKET",marketRef,
                r.basisSummary().trim()+"（发布 "+publishedCount+"，跳过 "+skippedCount+"）",idem);
        return new ServiceResult<>(new CloseoutViews.BatchPublishResult(marketRef,publishedCount,skippedCount,publishedViews),false);
    }

    @Override
    @Transactional(rollbackFor=Exception.class,isolation=Isolation.READ_COMMITTED)
    public ServiceResult<CloseoutViews.Publication> merchantWithdraw(SecurityPrincipal p,String ref,CloseoutRequests.Command r,String key) {
        if(!"FOOD_MERCHANT".equals(role(p))) { throw ApiExceptions.forbidden(); }
        Publication first=publicationAccess(p,ref,false);
        if(!first.getMerchantAccountId().equals(p.accountId())) { throw ApiExceptions.notFound(); }
        FoodMarket market=lockMarket(first.getMarketRef());
        Publication item=mapper.publication(ref);
        IdempotencyGuard.Decision idem=begin(p,ref,"PUBLICATION_MERCHANT_WITHDRAW",key,r);
        if(idem.replayed()) { return new ServiceResult<>(publicationView(item,market),true); }
        expected(item.getVersion(),r.expectedVersion());
        require(periodMatches(item,market) && ("PUBLISHED".equals(item.getStateCode()) || "PENDING".equals(item.getStateCode())),"PUBLICATION_CONFIRMATION_REQUIRED");
        item.setStateCode("WITHDRAWN");
        item.setMerchantConfirmed(false);
        savePublication(item);
        LocalDateTime now=now();
        if(item.getApplicationId()!=null) {
            withdrawConsentRecord(item.getApplicationId(),r.reasonSummary().trim(),now);
        }
        recordPublication(p,market,item,"MERCHANT_WITHDRAWN",r.reasonSummary().trim(),idem);
        mapper.settlePublicationTodos(item.getPublicationRef(),p.accountId());
        Long adminAccount=admissions.organizerAdmin(market.getOrganizerId(),now);
        if(adminAccount!=null) {
            notify(adminAccount,market,"PUBLICATION:"+item.getPublicationRef()+":"+item.getVersion(),
                    "商户已主动单点撤回本场摊位公开展示，公开页已立即下线；未经商户重新确认不可再公开。");
        }
        return new ServiceResult<>(publicationView(item,market),false);
    }

    @Override
    @Transactional(rollbackFor=Exception.class,isolation=Isolation.READ_COMMITTED)
    public ServiceResult<CloseoutViews.ConsentWithdrawResult> merchantWithdrawConsent(SecurityPrincipal p,String applicationRef,CloseoutRequests.ConsentWithdraw r,String key) {
        if(!"FOOD_MERCHANT".equals(role(p))) { throw ApiExceptions.forbidden(); }
        AdmissionRecords.Application app=admissions.selectApplication(applicationRef,false);
        if(app==null || !p.accountId().equals(app.getMerchantAccountId())) { throw ApiExceptions.notFound(); }
        FoodMarket market=lockMarket(app.getMarketRef());
        IdempotencyGuard.Decision idem=begin(p,applicationRef,"CONSENT_MERCHANT_WITHDRAW",key,r);
        if(idem.replayed()) {
            AdmissionRecords.PublicationConsent currentConsent=admissions.selectPublicationConsent(app.getId());
            Participation site=onsite.byApplication(app.getId());
            Publication pub=site==null ? null : mapper.byOnsite(site.getOnsiteRef());
            return new ServiceResult<>(new CloseoutViews.ConsentWithdrawResult(
                    applicationRef,
                    currentConsent!=null && Boolean.TRUE.equals(currentConsent.getConsentGranted()),
                    currentConsent==null ? null : currentConsent.getWithdrawnAt(),
                    currentConsent==null ? null : currentConsent.getWithdrawReason(),
                    pub==null ? null : pub.getPublicationRef(),
                    pub==null ? null : publicationView(pub,market).stateCode()),true);
        }
        LocalDateTime now=now();
        String reason=r.reasonSummary().trim();
        withdrawConsentRecord(app.getId(),reason,now);
        audit(p,market,"ADMISSION_PUBLICATION_CONSENT_WITHDRAWN","ACTIVITY_APPLICATION",applicationRef,reason,idem);
        Participation site=onsite.byApplication(app.getId());
        Publication pub=site==null ? null : mapper.byOnsite(site.getOnsiteRef());
        if(pub!=null && !"WITHDRAWN".equals(pub.getStateCode())) {
            pub.setStateCode("WITHDRAWN");
            pub.setMerchantConfirmed(false);
            savePublication(pub);
            recordPublication(p,market,pub,"MERCHANT_WITHDRAWN",reason,null);
            mapper.settlePublicationTodos(pub.getPublicationRef(),p.accountId());
        }
        Long adminAccount=admissions.organizerAdmin(market.getOrganizerId(),now);
        if(adminAccount!=null) {
            notify(adminAccount,market,"CONSENT_WITHDRAW:"+applicationRef+":"+now.toEpochSecond(ZoneOffset.UTC),
                    "商户已主动撤回活动期公开展示授权；对应摊位已退出批量公示候选（若已公开则已立即下线）。");
        }
        return new ServiceResult<>(new CloseoutViews.ConsentWithdrawResult(
                applicationRef,false,now,reason,
                pub==null ? null : pub.getPublicationRef(),
                pub==null ? null : publicationView(pub,market).stateCode()),false);
    }

    @Override
    @Transactional(rollbackFor=Exception.class)
    public void withdrawPublicationForConsentRevocation(SecurityPrincipal p,Long applicationId,String reasonSummary,boolean wasConsentGranted) {
        if(applicationId==null) { return; }
        Participation site=onsite.byApplication(applicationId);
        if(site==null) { return; }
        Publication pub=mapper.byOnsite(site.getOnsiteRef());
        if(pub==null || "WITHDRAWN".equals(pub.getStateCode()) || !"ACTIVE".equals(pub.getPeriodCode())) {
            return;
        }
        // 未曾勾选报名授权且当前公开来自逐对象手工确认时，保留独立手工确认规则不误触。
        if(!wasConsentGranted && !"APPLICATION_CONSENT".equals(pub.getConsentSourceCode())) {
            return;
        }
        FoodMarket market=markets.selectSlice1ByRefForUpdate(site.getMarketRef());
        if(market==null) { return; }
        String reason=reasonSummary==null || reasonSummary.isBlank()
                ? "商户在提交或更新报名资料时选择不公开展示" : reasonSummary.trim();
        pub.setStateCode("WITHDRAWN");
        pub.setMerchantConfirmed(false);
        savePublication(pub);
        recordPublication(p,market,pub,"MERCHANT_WITHDRAWN",reason,null);
        mapper.settlePublicationTodos(pub.getPublicationRef(),p.accountId());
        Long adminAccount=admissions.organizerAdmin(market.getOrganizerId(),now());
        if(adminAccount!=null) {
            notify(adminAccount,market,"PUBLICATION:"+pub.getPublicationRef()+":"+pub.getVersion(),
                    "商户已在报名资料中取消活动期公开展示授权，原已公开摊位已立即下线；未经重新确认不可再公开。");
        }
    }

    private boolean hasCurrentAllowDecisionReadOnly(String applicationRef) {
        AdmissionRecords.Application app=admissions.selectApplication(applicationRef,false);
        if(app==null || !"DECIDED".equals(app.getStatusCode()) || !"CLEAR".equals(app.getReassessmentCode())) {
            return false;
        }
        return admissions.decisions(app.getId()).stream()
                .anyMatch(d -> Boolean.TRUE.equals(d.getCurrentMarker())
                        && "ALLOW".equals(d.getConclusionCode())
                        && "CURRENT".equals(d.getEffectStatusCode()));
    }

    private void withdrawConsentRecord(Long applicationId,String reason,LocalDateTime now) {
        AdmissionRecords.PublicationConsent existing=admissions.selectPublicationConsent(applicationId);
        if(existing==null) {
            AdmissionRecords.PublicationConsent item=new AdmissionRecords.PublicationConsent();
            item.setApplicationId(applicationId);
            item.setConsentGranted(false);
            item.setAllowMerchantName(false);
            item.setAllowBoothName(false);
            item.setAuthorizedMerchantDisplayName(null);
            item.setPurposeSummary(ActivityAdmissionServiceImpl.CONSENT_PURPOSE_SUMMARY);
            item.setActivePeriodScopeSummary(ActivityAdmissionServiceImpl.CONSENT_ACTIVE_PERIOD_SUMMARY);
            item.setPostEventScopeSummary(ActivityAdmissionServiceImpl.CONSENT_POST_EVENT_SUMMARY);
            item.setConsentedAt(null);
            item.setWithdrawnAt(now);
            item.setWithdrawReason(reason);
            item.setUpdatedAt(now);
            item.setVersion(1L);
            changed(admissions.insertPublicationConsent(item));
        } else {
            changed(admissions.withdrawPublicationConsent(applicationId,reason,now));
        }
    }

    private String blankToNull(String s) {
        if(s==null) { return null; }
        String trimmed=s.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private void activeBasis(SecurityPrincipal p,Participation site) {
        require(onsite.currentAllocation(site.getId())!=null,"PUBLICATION_CONFIRMATION_REQUIRED");
        AdmissionViews.Application app=admission.checkBeforeExecution(p,site.getApplicationRef());
        require("DECIDED".equals(app.statusCode()) && "CLEAR".equals(app.reassessmentCode()) && !app.decisions().isEmpty()
                && "ALLOW".equals(app.decisions().get(0).conclusionCode()) && "CURRENT".equals(app.decisions().get(0).effectStatusCode()),"PUBLICATION_CONFIRMATION_REQUIRED");
    }
    private Participation siteAccess(SecurityPrincipal p,String ref,boolean adminOnly) {
        Participation site=onsite.participation(ref,false); if(site==null) { throw ApiExceptions.notFound(); }
        if(!adminOnly && "FOOD_MERCHANT".equals(role(p))) {
            if(!p.accountId().equals(site.getMerchantAccountId())) { throw ApiExceptions.notFound(); }
        } else { scope.requireMarketAdmin(p,site.getMarketRef()); }
        return site;
    }
    private Publication publicationAccess(SecurityPrincipal p,String ref,boolean adminOnly) {
        Publication item=mapper.publication(ref); if(item==null) { throw ApiExceptions.notFound(); }
        siteAccess(p,item.getOnsiteRef(),adminOnly); return item;
    }
    private void savePublication(Publication item) {
        long expected=item.getVersion(); item.setVersion(expected+1); changed(mapper.updatePublication(item,expected));
    }
    private void publicationTodo(SecurityPrincipal p,FoodMarket market,Publication item,boolean merchant) {
        mapper.settlePublicationTodos(item.getPublicationRef(),p.accountId());
        Long owner=merchant?item.getMerchantAccountId():admissions.organizerAdmin(market.getOrganizerId(),now());
        if(owner==null) { throw ApiExceptions.requiredTodoUnavailable(); }
        String event="PUBLICATION:"+item.getPublicationRef()+":"+item.getVersion();
        todos.createRequired(new TodoService.TodoCommand(owner,merchant?null:market.getOrganizerId(),merchant?null:market.getId(),event,
                "PARTICIPATION_PUBLICATION_REVIEW","本对象公开需要人工确认",merchant?"请核对本阶段拟公开的商户展示字段。":"请按本阶段已确认的依据决定是否公开。",null));
        notify(owner,market,event,"本对象公开需要显式人工确认；未确认前不公开。");
    }
    private void notify(Long owner,FoodMarket market,String event,String summary) {
        notifications.schedule(new PostCommitSupportService.CommittedEvent(event,List.of(
                new NoticeService.NotificationCommand(owner,null,null,event,"CLOSEOUT_PUBLICATION","完成与公开事项更新",summary,null)),market.getOrganizerId(),market.getId()));
    }
    private void recordPublication(SecurityPrincipal p,FoodMarket market,Publication item,String action,String reason,IdempotencyGuard.Decision idem) {
        PublicationHistory history=new PublicationHistory(); history.setHistoryRef(refs.generate("hist"));
        history.setPublicationRef(item.getPublicationRef()); history.setActionCode(action);
        history.setSnapshotJson(json(publicationView(item,market))); history.setActorAccountId(p.accountId());
        history.setRecordedAt(now()); history.setVersion(item.getVersion()); changed(mapper.insertPublicationHistory(history));
        audit(p,market,"PARTICIPATION_PUBLICATION_"+action,"PARTICIPATION_PUBLICATION",item.getPublicationRef(),reason,idem);
    }
    private void audit(SecurityPrincipal p,FoodMarket market,String action,String type,String ref,String reason,IdempotencyGuard.Decision idem) {
        audits.record(new AuditEvent(refs.generate("evt"),"HUMAN",p.accountId(),role(p),market.getOrganizerId(),market.getId(),action,type,ref,
                "SUCCESS",null,reason,idem==null?null:idem.scope(),idem==null?null:idem.keyHash(),idem==null?null:idem.requestFingerprint(),type,ref,now()));
    }
    private IdempotencyGuard.Decision begin(SecurityPrincipal p,String ref,String action,String key,Object body) {
        return idempotency.begin("CLOSEOUT:"+p.accountRef()+":"+action+":"+ref,key,body);
    }
    private FoodMarket lockMarket(String ref) {
        FoodMarket market=markets.selectSlice1ByRefForUpdate(ref); if(market==null) { throw ApiExceptions.notFound(); } return market;
    }
    private String role(SecurityPrincipal p) { return scope.resolveApprovedRole(p.accountId()).roleCode(); }
    private boolean ended(FoodMarket market) { return Set.of("FACT_ENDED","TERMINATED","CANCELED").contains(market.getLifecycleStatus()); }
    private boolean periodMatches(Publication item,FoodMarket market) { return !"CANCELED".equals(market.getLifecycleStatus()) && item.getPeriodCode().equals(ended(market)?"POST_EVENT":"ACTIVE"); }
    private void expected(long actual,Long expected) { if(expected==null || actual!=expected) { throw ApiExceptions.concurrencyConflict(); } }
    private void changed(int count) { if(count!=1) { throw ApiExceptions.concurrencyConflict(); } }
    private void require(boolean value,String code) { if(!value) { throw ApiExceptions.businessPrecondition(code); } }
    private LocalDateTime now() { return LocalDateTime.now(ZoneOffset.UTC); }
    private String json(Object value) { try { return json.writeValueAsString(value); } catch(JsonProcessingException e) { throw ApiExceptions.dependencyUnavailable(); } }
    private CloseoutViews.Completion completionView(String marketRef) {
        Completion item=mapper.completion(marketRef);
        return item==null?new CloseoutViews.Completion(marketRef,"PROCESSING",0L,null)
                :new CloseoutViews.Completion(marketRef,item.getStateCode(),item.getVersion(),checkView(mapper.check(item.getLatestCheckRef())));
    }
    private CloseoutViews.Check checkView(Check c) {
        return new CloseoutViews.Check(c.getCheckRef(),c.getMarketRef(),c.getOpenRectifications(),c.getUnhandledInspections(),c.getPendingAttendance(),
                c.getCertificationSnapshot(),c.getResultCode(),c.getReasonSummary(),c.getActorAccountRef(),c.getRecordedAt(),c.getVersion());
    }
    private CloseoutViews.Publication publicationView(Publication item,FoodMarket market) {
        String state=periodMatches(item,market)?item.getStateCode():"ENDED_OFFLINE";
        String source=item.getConsentSourceCode()==null?"MANUAL_CONFIRMATION":item.getConsentSourceCode();
        return new CloseoutViews.Publication(item.getPublicationRef(),item.getOnsiteRef(),item.getMarketRef(),item.getPeriodCode(),state,
                item.getMerchantDisplayName(),item.getBoothDisplayName(),item.getBasisSummary(),item.isMerchantConfirmed(),source,item.getVersion());
    }
    private <T,R> CloseoutViews.Page<R> page(CloseoutRequests.Query q,Supplier<List<T>> rows,Function<T,R> convert) {
        PageHelper.startPage(q.pageNum(),q.pageSize()); List<T> data=rows.get(); PageInfo<T> page=new PageInfo<>(data);
        return new CloseoutViews.Page<>(data.stream().map(convert).toList(),page.getTotal(),page.getPageNum(),page.getPageSize(),page.getPages());
    }
}
