package com.zcx.controller.merchant;

import com.zcx.common.api.Result;
import com.zcx.common.exception.ApiExceptions;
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
import com.zcx.domain.dto.merchant.RegistrationCompletionRequestDTO;
import com.zcx.domain.dto.merchant.WorkbenchAssignRequestDTO;
import com.zcx.domain.dto.merchant.WorkbenchReportDisputeRequestDTO;
import com.zcx.domain.dto.merchant.WorkbenchReviewDecisionRequestDTO;
import com.zcx.domain.vo.merchant.MerchantCertificationViews;
import com.zcx.security.SecurityPrincipal;
import com.zcx.security.SecurityPrincipalSupport;
import com.zcx.service.ServiceResult;
import com.zcx.service.merchant.MerchantCertificationService;
import com.zcx.service.merchant.MerchantRegistrationGovernanceService;
import com.zcx.service.objectstorage.ObjectStoreException;
import com.zcx.service.objectstorage.PrivateObjectStore;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.MediaType;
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
    private static final String FILE_REF = "^obj_[0-9a-f]{32}$";

    @Resource
    private ObjectProvider<MerchantCertificationService> serviceProvider;

    @Resource
    private ObjectProvider<MerchantRegistrationGovernanceService> registrationGovernanceProvider;

    @Resource
    private ObjectProvider<PrivateObjectStore> objectStoreProvider;

    @GetMapping("/merchants")
    public Result<MerchantCertificationViews.MerchantListVO> listMerchants(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @Valid MerchantQueryDTO query) {
        return Result.success(service().listMerchants(SecurityPrincipalSupport.require(principal), query));
    }

    @PostMapping("/merchants/onboarding/ocr-prefill")
    public Result<MerchantCertificationViews.OnboardingOcrPrefillVO> ocrPrefillOnboarding(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @Valid @RequestBody OnboardingOcrPrefillRequestDTO request) {
        return Result.success(service().ocrPrefillOnboarding(SecurityPrincipalSupport.require(principal), request));
    }

    @PostMapping("/merchants/onboarding/submissions")
    public ResponseEntity<Result<MerchantCertificationViews.MerchantOnboardingSubmitVO>> submitOnboarding(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody MerchantOnboardingSubmitRequestDTO request) {
        ServiceResult<MerchantCertificationViews.MerchantOnboardingSubmitVO> result = service()
                .submitOnboarding(SecurityPrincipalSupport.require(principal), request, idempotencyKey);
        return write(202, result);
    }

    @GetMapping("/merchants/{merchantRef}/review-workbench")
    public Result<MerchantCertificationViews.ReviewWorkbenchVO> getReviewWorkbench(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = MERCHANT_REF) String merchantRef) {
        return Result.success(service().getReviewWorkbench(SecurityPrincipalSupport.require(principal), merchantRef));
    }

    @PostMapping("/merchants/{merchantRef}/review-workbench/decisions")
    public ResponseEntity<Result<MerchantCertificationViews.CertificationStatusVO>> decideWorkbench(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = MERCHANT_REF) String merchantRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody WorkbenchReviewDecisionRequestDTO request) {
        ServiceResult<MerchantCertificationViews.CertificationStatusVO> result = service()
                .decideWorkbench(SecurityPrincipalSupport.require(principal), merchantRef, request, idempotencyKey);
        return write(200, result);
    }

    @PostMapping("/merchants/{merchantRef}/review-workbench/assign")
    public ResponseEntity<Result<MerchantCertificationViews.WorkbenchAssignResultVO>> assignWorkbench(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = MERCHANT_REF) String merchantRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody WorkbenchAssignRequestDTO request) {
        ServiceResult<MerchantCertificationViews.WorkbenchAssignResultVO> result = service()
                .assignWorkbench(SecurityPrincipalSupport.require(principal), merchantRef, request, idempotencyKey);
        return write(200, result);
    }

    @PostMapping("/merchants/{merchantRef}/review-workbench/report-dispute")
    public ResponseEntity<Result<MerchantCertificationViews.MerchantRegistrationVO>> reportWorkbenchDispute(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = MERCHANT_REF) String merchantRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody WorkbenchReportDisputeRequestDTO request) {
        ServiceResult<MerchantCertificationViews.MerchantRegistrationVO> result = service()
                .reportWorkbenchDispute(SecurityPrincipalSupport.require(principal), merchantRef, request, idempotencyKey);
        return write(200, result);
    }

    @PostMapping("/merchants/certification-todos/handover")
    public ResponseEntity<Result<MerchantCertificationViews.MerchantTodoHandoverResultVO>> handoverPendingTodos(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody MerchantTodoHandoverRequestDTO request) {
        ServiceResult<MerchantCertificationViews.MerchantTodoHandoverResultVO> result = service()
                .handoverPendingCertificationTodos(SecurityPrincipalSupport.require(principal), request, idempotencyKey);
        return write(200, result);
    }

    @GetMapping("/merchants/{merchantRef}/certifications/files/{fileRef}")
    public ResponseEntity<InputStreamResource> readCertificationFile(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = MERCHANT_REF) String merchantRef,
            @PathVariable @Pattern(regexp = FILE_REF) String fileRef) {
        MerchantCertificationService.MaterialFileAccess access = service().authorizeCertificationFile(
                SecurityPrincipalSupport.require(principal), merchantRef, fileRef);
        PrivateObjectStore store = objectStoreProvider.getIfAvailable();
        if (store == null) {
            throw ApiExceptions.materialObjectUnavailable();
        }
        try {
            PrivateObjectStore.StoredObject object = store.read(access.objectRef());
            if (object == null || object.content() == null) {
                throw ApiExceptions.materialObjectUnavailable();
            }
            MediaType mediaType = MediaType.parseMediaType(access.mime());
            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .contentLength(access.sizeBytes())
                    .header("Cache-Control", "no-store")
                    .header("Content-Disposition", "attachment; filename=\"" + fileRef + fileExtension(access.mime()) + "\"")
                    .body(new InputStreamResource(object.content()));
        } catch (ObjectStoreException | IllegalArgumentException exception) {
            throw ApiExceptions.materialObjectUnavailable();
        }
    }

    @GetMapping("/merchants/{merchantRef}/certifications/current")
    public Result<MerchantCertificationViews.CertificationStatusVO> current(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = MERCHANT_REF) String merchantRef) {
        return Result.success(service().queryCertificationStatus(SecurityPrincipalSupport.require(principal), merchantRef));
    }

    @GetMapping("/merchants/{merchantRef}/certification-summary")
    public Result<MerchantCertificationViews.CertificationSummaryVO> summary(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = MERCHANT_REF) String merchantRef) {
        return Result.success(service().queryCertificationSummary(SecurityPrincipalSupport.require(principal), merchantRef));
    }

    @PostMapping("/merchants/{merchantRef}/registration-completion")
    public ResponseEntity<Result<MerchantCertificationViews.MerchantRegistrationVO>> completeRegistration(
            @AuthenticationPrincipal SecurityPrincipal principal,
            @PathVariable @Pattern(regexp = MERCHANT_REF) String merchantRef,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody RegistrationCompletionRequestDTO request) {
        MerchantRegistrationGovernanceService governance = registrationGovernanceProvider.getIfAvailable();
        if (governance == null) {
            throw ApiExceptions.dependencyUnavailable();
        }
        return write(200, governance.completeRegistration(SecurityPrincipalSupport.require(principal), merchantRef,
                request.expectedVersion(), request.reasonSummary(), idempotencyKey));
    }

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

    private String fileExtension(String mime) {
        if ("application/pdf".equalsIgnoreCase(mime)) {
            return ".pdf";
        }
        if ("image/png".equalsIgnoreCase(mime)) {
            return ".png";
        }
        if ("image/jpeg".equalsIgnoreCase(mime)) {
            return ".jpg";
        }
        return "";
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
