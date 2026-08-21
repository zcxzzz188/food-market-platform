package com.zcx.service.merchant;

import com.zcx.domain.dto.merchant.AiAssistanceCorrectionRequestDTO;
import com.zcx.domain.dto.merchant.AiTaskCreateRequestDTO;
import com.zcx.domain.dto.merchant.CertificationRectificationRequestDTO;
import com.zcx.domain.dto.merchant.CertificationReviewRequestDTO;
import com.zcx.domain.dto.merchant.CertificationSubmissionRequestDTO;
import com.zcx.domain.dto.merchant.MerchantRegistrationRequestDTO;
import com.zcx.domain.dto.merchant.ProfileCorrectionRequestDTO;
import com.zcx.domain.vo.merchant.MerchantCertificationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.service.ServiceResult;

public interface MerchantCertificationService {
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
}
