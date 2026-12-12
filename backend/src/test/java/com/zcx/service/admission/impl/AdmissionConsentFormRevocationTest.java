package com.zcx.service.admission.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zcx.common.ref.ExternalRefGenerator;
import com.zcx.domain.dto.admission.AdmissionRequests;
import com.zcx.domain.entity.admission.AdmissionRecords;
import com.zcx.domain.entity.market.FoodMarket;
import com.zcx.domain.entity.market.MarketApplicationPolicy;
import com.zcx.domain.entity.merchant.MerchantEntity;
import com.zcx.domain.entity.organization.Organizer;
import com.zcx.domain.entity.organization.OrganizerCertificationCurrent;
import com.zcx.domain.vo.merchant.MerchantCertificationViews;
import com.zcx.mapper.admission.ActivityAdmissionMapper;
import com.zcx.mapper.market.FoodMarketMapper;
import com.zcx.mapper.market.MarketApplicationPolicyMapper;
import com.zcx.mapper.merchant.MerchantCertificationQueryMapper;
import com.zcx.mapper.organization.OrganizerCertificationCurrentMapper;
import com.zcx.mapper.organization.OrganizerMapper;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.IdempotencyGuard;
import com.zcx.service.ScopeGuard;
import com.zcx.service.audit.RequiredAuditService;
import com.zcx.service.closeout.MarketCloseoutService;
import com.zcx.service.identity.RoleCodes;
import com.zcx.service.merchant.MerchantCertificationService;
import com.zcx.service.notice.PostCommitSupportService;
import com.zcx.service.notice.TodoService;
import com.zcx.service.objectstorage.PrivateObjectStore;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.beans.factory.ObjectProvider;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** T136-GPT-01 回归测试：报名表单取消公开授权时同步触发单对象撤回下线。 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AdmissionConsentFormRevocationTest {

    @Mock private ActivityAdmissionMapper mapper;
    @Mock private FoodMarketMapper markets;
    @Mock private MarketApplicationPolicyMapper policies;
    @Mock private MerchantCertificationQueryMapper merchants;
    @Mock private MerchantCertificationService certifications;
    @Mock private OrganizerMapper organizers;
    @Mock private OrganizerCertificationCurrentMapper organizerCertifications;
    @Mock private ScopeGuard scope;
    @Mock private IdempotencyGuard idempotency;
    @Mock private RequiredAuditService audits;
    @Mock private TodoService todos;
    @Mock private PostCommitSupportService notifications;
    @Mock private PrivateObjectStore objects;
    @Mock private ObjectProvider<MarketCloseoutService> closeoutProvider;
    @Mock private MarketCloseoutService closeoutService;

    private ActivityAdmissionServiceImpl service;

    private static final String MARKET_REF = "mkt_11111111111111111111111111111111";
    private static final String APP_REF = "app_11111111111111111111111111111111";
    private static final String MERCHANT_REF = "mer_11111111111111111111111111111111";
    private static final SecurityPrincipal MERCHANT =
            new SecurityPrincipal(20L, "acct_20202020202020202020202020202020", "fam_m");

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
        service = new ActivityAdmissionServiceImpl(
                mapper, markets, policies, merchants, certifications, organizers, organizerCertifications,
                scope, idempotency, new ExternalRefGenerator(), audits, todos, notifications, objects,
                objectMapper, closeoutProvider);
    }

    @Test
    void materialUpdateUncheckingConsentInvokesPublicationWithdrawal() {
        FoodMarket market = new FoodMarket();
        market.setId(500L);
        market.setOrganizerId(100L);
        market.setMarketRef(MARKET_REF);
        market.setVenueSummary("金东广场");
        market.setPlannedStartAt(LocalDateTime.of(2026, 12, 20, 10, 0));
        market.setPlannedEndAt(LocalDateTime.of(2026, 12, 22, 22, 0));
        market.setLifecycleStatus("STARTED");
        market.setApplicationStatus("STOPPED");

        MarketApplicationPolicy policy = new MarketApplicationPolicy();
        policy.setPolicyVersion(1L);
        policy.setConditionCodes("[]");
        policy.setMaterialCategoryCodes("[]");

        Organizer org = new Organizer();
        org.setId(100L);
        org.setOrganizerRef("org_11111111111111111111111111111111");
        OrganizerCertificationCurrent orgCert = new OrganizerCertificationCurrent();
        orgCert.setCurrentEffectStatus("APPROVED_VALID");

        MerchantEntity mer = new MerchantEntity();
        mer.setId(300L);
        mer.setAccountId(MERCHANT.accountId());
        mer.setMerchantRef(MERCHANT_REF);
        mer.setMerchantTypeCode("FIXED_FOOD_MERCHANT");
        mer.setRegistrationStatusCode("REGISTRATION_COMPLETED");

        AdmissionRecords.Application app = new AdmissionRecords.Application();
        app.setId(11L);
        app.setApplicationRef(APP_REF);
        app.setOrganizerId(100L);
        app.setMarketId(500L);
        app.setMarketRef(MARKET_REF);
        app.setMerchantId(300L);
        app.setMerchantRef(MERCHANT_REF);
        app.setMerchantAccountId(MERCHANT.accountId());
        app.setMerchantTypeCode("FIXED_FOOD_MERCHANT");
        app.setStatusCode("DECIDED");
        app.setReassessmentCode("CLEAR");
        app.setMaterialVersion(1L);
        app.setReviewRound(1L);
        app.setReviewAccepted(true);
        app.setSpecialRequired(false);
        app.setSpecialSatisfied(false);
        app.setSubjectCursor(0L);
        app.setQualificationCursor(0L);
        app.setOrganizerCursor(0L);
        app.setReliedMaterialCodes("[]");
        app.setSubmittedAt(LocalDateTime.of(2026, 12, 7, 10, 0));
        app.setVersion(5L);

        AdmissionRecords.PublicationConsent existingConsent = new AdmissionRecords.PublicationConsent();
        existingConsent.setApplicationId(11L);
        existingConsent.setConsentGranted(true);
        existingConsent.setAllowMerchantName(true);
        existingConsent.setAllowBoothName(true);
        existingConsent.setAuthorizedMerchantDisplayName("西湖龙井茶铺");
        existingConsent.setVersion(1L);

        MerchantCertificationViews.CertificationEffectSummaryVO stageSummary =
                new MerchantCertificationViews.CertificationEffectSummaryVO(
                        "APPROVED_VALID", 1L, LocalDateTime.of(2026, 1, 1, 0, 0),
                        LocalDateTime.of(2030, 12, 31, 0, 0), List.of(), Map.of());
        MerchantCertificationViews.CertificationSummaryVO certSummary =
                new MerchantCertificationViews.CertificationSummaryVO(
                        MERCHANT_REF, "FIXED_FOOD_MERCHANT", true, stageSummary, stageSummary, true, "APPLICABLE");

        when(mapper.selectApplication(APP_REF, false)).thenReturn(app);
        when(mapper.selectApplication(APP_REF, true)).thenReturn(app);
        when(scope.resolveApprovedRole(MERCHANT.accountId()))
                .thenReturn(new ScopeGuard.RoleContext(null, RoleCodes.FOOD_MERCHANT, List.of(), List.of()));
        when(markets.selectSlice1ByRefForUpdate(MARKET_REF)).thenReturn(market);
        when(markets.selectByRef(MARKET_REF)).thenReturn(market);
        when(policies.selectByMarketRef(MARKET_REF)).thenReturn(policy);
        when(merchants.selectMerchantByAccountForUpdate(MERCHANT.accountId())).thenReturn(mer);
        when(organizers.selectById(100L)).thenReturn(org);
        when(organizerCertifications.selectByOrganizerRefForUpdate(org.getOrganizerRef())).thenReturn(orgCert);
        when(certifications.admissionSummary(MERCHANT_REF)).thenReturn(certSummary);
        when(idempotency.begin(anyString(), anyString(), any()))
                .thenReturn(new IdempotencyGuard.Decision("ADMISSION", "k".repeat(64), "f".repeat(64), false, null));
        when(mapper.insertCheck(any())).thenReturn(1);
        when(mapper.insertMaterial(any())).thenReturn(1);
        when(mapper.insertTransition(any())).thenReturn(1);
        when(mapper.updateApplication(any(), anyLong())).thenReturn(1);
        when(mapper.selectPublicationConsent(11L)).thenReturn(existingConsent);
        when(mapper.updatePublicationConsent(any(), eq(1L))).thenReturn(1);
        when(mapper.materials(eq(11L), anyLong())).thenReturn(List.of());
        when(mapper.files(11L)).thenReturn(List.of());
        when(mapper.reviews(11L)).thenReturn(List.of());
        when(mapper.specials(11L)).thenReturn(List.of());
        when(mapper.decisions(11L)).thenReturn(List.of());
        when(closeoutProvider.getIfAvailable()).thenReturn(closeoutService);

        AdmissionRequests.Submission req = new AdmissionRequests.Submission(
                5L,
                "现制桂花茶饮",
                true,
                1L,
                List.of(),
                new AdmissionRequests.PublicationConsent(false, false, false, null, false));

        var result = service.updateMaterials(MERCHANT, APP_REF, req, "idem-form-cancel-1").data();
        assertFalse(result.publicationConsent().consentGranted());
        verify(mapper).updatePublicationConsent(any(), eq(1L));
        verify(closeoutService).withdrawPublicationForConsentRevocation(
                eq(MERCHANT), eq(11L), eq("商户在提交或更新报名资料时选择不公开展示"), eq(true));
    }
}
