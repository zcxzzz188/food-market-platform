package com.zcx.controller.merchant;

import com.zcx.common.api.Result;
import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.dto.merchant.AiAssistanceCorrectionRequestDTO;
import com.zcx.domain.dto.merchant.AiTaskCreateRequestDTO;
import com.zcx.domain.dto.merchant.CertificationRectificationRequestDTO;
import com.zcx.domain.dto.merchant.CertificationReviewRequestDTO;
import com.zcx.domain.dto.merchant.CertificationSubmissionRequestDTO;
import com.zcx.domain.dto.merchant.MerchantRegistrationRequestDTO;
import com.zcx.domain.dto.merchant.ProfileCorrectionRequestDTO;
import com.zcx.domain.vo.merchant.MerchantCertificationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.ServiceResult;
import com.zcx.service.merchant.MerchantCertificationService;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 商户准入、资质认证、人工复核与 AI 辅助结果接口。 */
@RestController
@Validated
@RequestMapping("/api/v1")
public class MerchantCertificationController {

    private static final String MERCHANT_REF = "^mer_[0-9a-f]{32}$";
    private static final String SUBMISSION_REF = "^(scert|qcert)_[0-9a-f]{32}$";
    private static final String TASK_REF = "^ai_[0-9a-f]{32}$";

    @Resource
    private ObjectProvider<MerchantCertificationService> serviceProvider;

    @PostMapping("/merchants/registrations")
    public ResponseEntity<Result<MerchantCertificationViews.MerchantRegistrationVO>> register(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody MerchantRegistrationRequestDTO request) {
        ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> result = service().registerMerchant(
                SecurityPrincipalSupport.require(principal), request, idempotencyKey);
        return write(201, result);
    }

    @PostMapping("/merchants/{merchantRef}/profile-correction-requests")
    public ResponseEntity<Result<MerchantCertificationViews.MerchantRegistrationVO>> requestProfileCorrection(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = MERCHANT_REF) String merchantRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody ProfileCorrectionRequestDTO request) {
        ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> result = service().requestProfileCorrection(
                SecurityPrincipalSupport.require(principal), merchantRef, request, idempotencyKey);
        return write(200, result);
    }

    @PostMapping("/merchants/{merchantRef}/subject-certifications/submissions")
    public ResponseEntity<Result<MerchantCertificationViews.CertificationCurrentVO>> submitSubject(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = MERCHANT_REF) String merchantRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CertificationSubmissionRequestDTO request) {
        ServiceResult<MerchantCertificationViews.CertificationCurrentVO> result = service().submitSubjectCertification(
                SecurityPrincipalSupport.require(principal), merchantRef, request, idempotencyKey);
        return write(202, result);
    }

    @PostMapping("/merchants/{merchantRef}/qualification-certifications/submissions")
    public ResponseEntity<Result<MerchantCertificationViews.CertificationCurrentVO>> submitQualification(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = MERCHANT_REF) String merchantRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CertificationSubmissionRequestDTO request) {
        ServiceResult<MerchantCertificationViews.CertificationCurrentVO> result = service()
                .submitQualificationCertification(SecurityPrincipalSupport.require(principal), merchantRef,
                        request, idempotencyKey);
        return write(202, result);
    }

    @PostMapping("/certification-submissions/{submissionRef}/ai-tasks")
    public ResponseEntity<Result<MerchantCertificationViews.MerchantAiTaskReceiptVO>> createAiTask(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = SUBMISSION_REF) String submissionRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody AiTaskCreateRequestDTO request) {
        ServiceResult<MerchantCertificationViews.AiTaskVO> result = service().createAiTask(
                SecurityPrincipalSupport.require(principal), submissionRef, request, idempotencyKey);
        return ResponseEntity.status(202)
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(Result.success(toMerchantReceipt(result.data())));
    }

    @GetMapping("/ai-tasks/{taskRef}")
    public Result<MerchantCertificationViews.AiTaskVO> readAiTask(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = TASK_REF) String taskRef) {
        return Result.success(service().readAiTask(SecurityPrincipalSupport.require(principal), taskRef));
    }

    @PostMapping("/certification-submissions/{submissionRef}/reviews")
    public ResponseEntity<Result<MerchantCertificationViews.CertificationCurrentVO>> review(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = SUBMISSION_REF) String submissionRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CertificationReviewRequestDTO request) {
        ServiceResult<MerchantCertificationViews.CertificationCurrentVO> result = service().reviewCertification(
                SecurityPrincipalSupport.require(principal), submissionRef, request, idempotencyKey);
        return write(200, result);
    }

    @PostMapping("/certification-submissions/{submissionRef}/rectification-requests")
    public ResponseEntity<Result<MerchantCertificationViews.CertificationCurrentVO>> requestRectification(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = SUBMISSION_REF) String submissionRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CertificationRectificationRequestDTO request) {
        ServiceResult<MerchantCertificationViews.CertificationCurrentVO> result = service().requestRectification(
                SecurityPrincipalSupport.require(principal), submissionRef, request, idempotencyKey);
        return write(202, result);
    }

    @PostMapping("/ai-tasks/{taskRef}/assistance-corrections")
    public ResponseEntity<Result<MerchantCertificationViews.AiTaskVO>> correctAiAssistance(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = TASK_REF) String taskRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody AiAssistanceCorrectionRequestDTO request) {
        ServiceResult<MerchantCertificationViews.AiTaskVO> result = service().correctAiAssistance(
                SecurityPrincipalSupport.require(principal), taskRef, request, idempotencyKey);
        return write(200, result);
    }

    private <T> ResponseEntity<Result<T>> write(int status, ServiceResult<T> result) {
        return ResponseEntity.status(status)
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(Result.success(result.data()));
    }

    private MerchantCertificationService service() {
        MerchantCertificationService service = serviceProvider.getIfAvailable();
        if (service == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return service;
    }

    private MerchantCertificationViews.MerchantAiTaskReceiptVO toMerchantReceipt(
            MerchantCertificationViews.AiTaskVO task) {
        MerchantCertificationViews.MerchantAiTaskReceiptVO receipt =
                new MerchantCertificationViews.MerchantAiTaskReceiptVO();
        receipt.setTaskRef(task.getTaskRef());
        receipt.setSubmissionRef(task.getSubmissionRef());
        receipt.setTaskTypeCode(task.getTaskTypeCode());
        receipt.setCreatedAt(task.getCreatedAt());
        receipt.setCompletedAt(task.getCompletedAt());
        return receipt;
    }
}
