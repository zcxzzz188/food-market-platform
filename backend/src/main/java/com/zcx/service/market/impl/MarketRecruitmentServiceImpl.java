package com.zcx.service.market.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.PageHelper;
import com.github.pagehelper.PageInfo;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.dto.market.RecruitmentMarketQueryDTO;
import com.zcx.domain.entity.admission.AdmissionRecords;
import com.zcx.domain.entity.market.FoodMarket;
import com.zcx.domain.entity.market.MarketApplicationPolicy;
import com.zcx.domain.entity.merchant.MerchantEntity;
import com.zcx.domain.entity.organization.Organizer;
import com.zcx.domain.vo.market.MarketViews;
import com.zcx.mapper.admission.ActivityAdmissionMapper;
import com.zcx.mapper.market.FoodMarketMapper;
import com.zcx.mapper.market.MarketApplicationPolicyMapper;
import com.zcx.mapper.merchant.MerchantCertificationQueryMapper;
import com.zcx.mapper.organization.OrganizerMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ScopeGuard;
import com.zcx.service.ServiceResult;
import com.zcx.service.audit.AuditEvent;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.market.MarketLifecycleService;
import com.zcx.service.market.MarketRecruitmentService;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** P-03 招商招摊报名衔接实现：提供商户端在招市集列表、受邀定向落地页与分享令牌管理。 */
@Service
@Lazy
@RequiredArgsConstructor
public class MarketRecruitmentServiceImpl implements MarketRecruitmentService {

    private final ScopeGuard scopeGuard;
    private final FoodMarketMapper foodMarketMapper;
    private final OrganizerMapper organizerMapper;
    private final MarketApplicationPolicyMapper policyMapper;
    private final ActivityAdmissionMapper admissionMapper;
    private final MerchantCertificationQueryMapper merchantQueryMapper;
    private final MarketLifecycleService marketLifecycleService;
    private final IdempotencyGuard idempotencyGuard;
    private final RequiredAuditService requiredAuditService;
    private final ExternalRefGenerator externalRefGenerator;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(readOnly = true)
    public MarketViews.RecruitmentMarketListVO listRecruitingMarkets(SecurityPrincipal principal,
                                                                     RecruitmentMarketQueryDTO query) {
        ScopeGuard.RoleContext role = scopeGuard.resolveApprovedRole(principal.accountId());
        if (!RoleCodes.FOOD_MERCHANT.equals(role.roleCode())) {
            throw ApiExceptions.forbidden();
        }
        if (query.getStartFrom() != null && query.getStartTo() != null
                && query.getStartFrom().isAfter(query.getStartTo())) {
            throw ApiExceptions.validation("筛选开始时间不得晚于结束时间。");
        }
        MerchantEntity merchant = merchantQueryMapper.selectMerchantByAccount(principal.accountId());
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        PageHelper.startPage(query.getPageNum(), query.getPageSize());
        List<FoodMarket> rows = foodMarketMapper.listRecruitingSlice1(
                query.getRegionCode(), query.getStartFrom(), query.getStartTo(),
                query.getMinRemainingSlots(), query.getAllowedMerchantType(), now);
        PageInfo<FoodMarket> page = new PageInfo<>(rows);
        List<MarketViews.RecruitmentMarket> views = rows.stream()
                .map(market -> toRecruitmentMarket(market, merchant))
                .toList();
        return new MarketViews.RecruitmentMarketListVO(
                views, page.getTotal(), page.getPageNum(), page.getPageSize(), page.getPages());
    }

    @Override
    @Transactional(readOnly = true)
    public MarketViews.RecruitmentMarket getByInviteToken(SecurityPrincipal principal, String inviteToken) {
        FoodMarket market = foodMarketMapper.selectByInviteToken(inviteToken);
        if (market == null || market.getLifecycleStatus() == null) {
            throw ApiExceptions.notFound();
        }
        MerchantEntity merchant = null;
        if (principal != null) {
            try {
                ScopeGuard.RoleContext role = scopeGuard.resolveApprovedRole(principal.accountId());
                if (RoleCodes.FOOD_MERCHANT.equals(role.roleCode())) {
                    merchant = merchantQueryMapper.selectMerchantByAccount(principal.accountId());
                }
            } catch (RuntimeException ignored) {
                merchant = null;
            }
        }
        return toRecruitmentMarket(market, merchant);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ServiceResult<MarketViews.Market> regenerateInviteLink(SecurityPrincipal principal,
                                                                  String marketRef,
                                                                  String idempotencyKey) {
        ScopeGuard.MarketScope scope = scopeGuard.requireMarketAdmin(principal, marketRef);
        FoodMarket current = foodMarketMapper.selectSlice1ByRefForUpdate(marketRef);
        if (current == null || current.getLifecycleStatus() == null) {
            throw ApiExceptions.notFound();
        }
        IdempotencyGuard.Decision idem = idempotencyGuard.begin(
                "MARKET_INVITE_TOKEN:" + marketRef, idempotencyKey, marketRef);
        if (idem.replayed()) {
            return new ServiceResult<>(marketLifecycleService.get(principal, marketRef), true);
        }
        String token = externalRefGenerator.generate("minv");
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (foodMarketMapper.updateInviteToken(current.getId(), token, now) != 1) {
            throw ApiExceptions.concurrencyConflict();
        }
        requiredAuditService.record(new AuditEvent(
                externalRefGenerator.generate("evt"), "HUMAN", principal.accountId(), RoleCodes.ORGANIZER_ADMIN,
                scope.organizer().getId(), current.getId(), "MARKET_INVITE_LINK_GENERATED", "FOOD_MARKET",
                marketRef, "SUCCESS", "INVITE_LINK_UPDATED", "定向报名链接已更新",
                idem.scope(), idem.keyHash(), idem.requestFingerprint(), "FOOD_MARKET", marketRef, now));
        return new ServiceResult<>(marketLifecycleService.get(principal, marketRef), false);
    }

    private MarketViews.RecruitmentMarket toRecruitmentMarket(FoodMarket market, MerchantEntity merchant) {
        Organizer organizer = organizerMapper.selectById(market.getOrganizerId());
        MarketApplicationPolicy policy = policyMapper.selectByMarketRef(market.getMarketRef());
        int approved = foodMarketMapper.countCurrentApproved(market.getId());
        int allocated = foodMarketMapper.countCurrentAllocated(market.getId());
        Integer totalSlots = market.getRecruitmentTotalBoothSlots();
        Integer remaining = totalSlots == null ? null : Math.max(0, totalSlots - approved);
        AdmissionRecords.Application existing = merchant == null
                ? null
                : admissionMapper.selectCurrent(market.getId(), merchant.getId());
        return new MarketViews.RecruitmentMarket(
                market.getMarketRef(),
                organizer == null ? null : organizer.getOrganizerRef(),
                organizer == null ? null : organizer.getDisplayName(),
                market.getDisplayName(),
                market.getCategoryCode(),
                market.getRegionCode(),
                market.getVenueSummary(),
                market.getPlannedStartAt(),
                market.getPlannedEndAt(),
                market.getLifecycleStatus(),
                market.getApplicationStatus(),
                market.getRecruitmentFeeSummary(),
                market.getRecruitmentOperatingConditions(),
                market.getRecruitmentApplicationOpenAt(),
                market.getRecruitmentApplicationDeadlineAt(),
                market.getRecruitmentResultExpectedSummary(),
                totalSlots,
                readQuotas(market.getRecruitmentCategoryQuotasJson()),
                readAllowedTypes(market.getRecruitmentAllowedMerchantTypesJson()),
                market.getRecruitmentMode() == null ? "PUBLIC_AND_INVITE" : market.getRecruitmentMode(),
                market.getRecruitmentInviteToken(),
                approved,
                allocated,
                remaining,
                MarketLifecycleServiceImpl.SLOT_MEANING_NOTICE,
                policy == null ? List.of() : readStringList(policy.getConditionCodes()),
                policy == null ? List.of() : readStringList(policy.getMaterialCategoryCodes()),
                existing == null ? null : existing.getApplicationRef(),
                existing == null ? null : existing.getStatusCode());
    }

    private List<MarketViews.CategoryQuota> readQuotas(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {
            });
        } catch (JsonProcessingException e) {
            throw ApiExceptions.dependencyUnavailable();
        }
    }

    private List<String> readAllowedTypes(String json) {
        if (json == null || json.isBlank()) {
            return List.of("FIXED_FOOD_MERCHANT", "FOOD_STALL");
        }
        return readStringList(json);
    }

    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {
            });
        } catch (JsonProcessingException e) {
            throw ApiExceptions.dependencyUnavailable();
        }
    }
}
