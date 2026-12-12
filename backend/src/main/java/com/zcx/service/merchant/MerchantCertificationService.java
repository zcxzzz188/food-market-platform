package com.zcx.service.merchant;

import com.zcx.domain.dto.merchant.AiAssistanceCorrectionRequestDTO;
import com.zcx.domain.dto.merchant.AiTaskCreateRequestDTO;
import com.zcx.domain.dto.merchant.CertificationRectificationRequestDTO;
import com.zcx.domain.dto.merchant.CertificationReviewRequestDTO;
import com.zcx.domain.dto.merchant.CertificationSubmissionRequestDTO;
import com.zcx.domain.dto.merchant.MerchantOnboardingSubmitRequestDTO;
import com.zcx.domain.dto.merchant.MerchantQueryDTO;
import com.zcx.domain.dto.merchant.MerchantRegistrationRequestDTO;
import com.zcx.domain.dto.merchant.MerchantTodoHandoverRequestDTO;
import com.zcx.domain.dto.merchant.OnboardingOcrPrefillRequestDTO;
import com.zcx.domain.dto.merchant.ProfileCorrectionRequestDTO;
import com.zcx.domain.dto.merchant.WorkbenchAssignRequestDTO;
import com.zcx.domain.dto.merchant.WorkbenchReportDisputeRequestDTO;
import com.zcx.domain.dto.merchant.WorkbenchReviewDecisionRequestDTO;
import com.zcx.domain.vo.merchant.MerchantCertificationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ServiceResult;

public interface MerchantCertificationService {
    /** 仅供已完成活动范围裁决的内部用例调用，不作为 HTTP 接口。 */
    MerchantCertificationViews.CertificationSummaryVO admissionSummary(String merchantRef);

    MerchantCertificationViews.MerchantListVO listMerchants(
            SecurityPrincipal principal, MerchantQueryDTO query);

    MerchantCertificationViews.OnboardingOcrPrefillVO ocrPrefillOnboarding(
            SecurityPrincipal principal, OnboardingOcrPrefillRequestDTO request);

    ServiceResult<MerchantCertificationViews.MerchantOnboardingSubmitVO> submitOnboarding(
            SecurityPrincipal principal, MerchantOnboardingSubmitRequestDTO request, String idempotencyKey);

    MerchantCertificationViews.ReviewWorkbenchVO getReviewWorkbench(
            SecurityPrincipal principal, String merchantRef);

    ServiceResult<MerchantCertificationViews.CertificationStatusVO> decideWorkbench(
            SecurityPrincipal principal, String merchantRef, WorkbenchReviewDecisionRequestDTO request, String idempotencyKey);

    ServiceResult<MerchantCertificationViews.WorkbenchAssignResultVO> assignWorkbench(
            SecurityPrincipal principal, String merchantRef, WorkbenchAssignRequestDTO request, String idempotencyKey);

    ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> reportWorkbenchDispute(
            SecurityPrincipal principal, String merchantRef, WorkbenchReportDisputeRequestDTO request, String idempotencyKey);

    ServiceResult<MerchantCertificationViews.MerchantTodoHandoverResultVO> handoverPendingCertificationTodos(
            SecurityPrincipal principal, MerchantTodoHandoverRequestDTO request, String idempotencyKey);

    MaterialFileAccess authorizeCertificationFile(
            SecurityPrincipal principal, String merchantRef, String fileRef);

    record MaterialFileAccess(String objectRef, String mime, long sizeBytes) {
    }

    ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> registerMerchant(
            SecurityPrincipal principal, MerchantRegistrationRequestDTO request, String idempotencyKey);

    ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> requestProfileCorrection(
            SecurityPrincipal principal, String merchantRef, ProfileCorrectionRequestDTO request, String idempotencyKey);

    ServiceResult<MerchantCertificationViews.CertificationCurrentVO> submitSubjectCertification(
            SecurityPrincipal principal, String merchantRef, CertificationSubmissionRequestDTO request, String idempotencyKey);

    ServiceResult<MerchantCertificationViews.CertificationCurrentVO> submitQualificationCertification(
            SecurityPrincipal principal, String merchantRef, CertificationSubmissionRequestDTO request, String idempotencyKey);

    ServiceResult<MerchantCertificationViews.AiTaskVO> createAiTask(
            SecurityPrincipal principal, String submissionRef, AiTaskCreateRequestDTO request, String idempotencyKey);

    MerchantCertificationViews.AiTaskVO readAiTask(SecurityPrincipal principal, String taskRef);

    ServiceResult<MerchantCertificationViews.CertificationCurrentVO> reviewCertification(
            SecurityPrincipal principal, String submissionRef, CertificationReviewRequestDTO request, String idempotencyKey);

    ServiceResult<MerchantCertificationViews.CertificationCurrentVO> requestRectification(
            SecurityPrincipal principal, String submissionRef, CertificationRectificationRequestDTO request,
            String idempotencyKey);

    ServiceResult<MerchantCertificationViews.AiTaskVO> correctAiAssistance(
            SecurityPrincipal principal, String taskRef, AiAssistanceCorrectionRequestDTO request, String idempotencyKey);

    MerchantCertificationViews.CertificationSummaryVO queryCertificationSummary(
            SecurityPrincipal principal, String merchantRef);

    MerchantCertificationViews.CertificationStatusVO queryCertificationStatus(
            SecurityPrincipal principal, String merchantRef);
}
