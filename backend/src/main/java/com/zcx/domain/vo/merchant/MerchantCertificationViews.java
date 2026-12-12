package com.zcx.domain.vo.merchant;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import lombok.Data;

public final class MerchantCertificationViews {
    private MerchantCertificationViews() {
    }

    @Data
    public static class MerchantRegistrationVO {
        private String merchantRef;
        private String merchantTypeCode;
        private String registrationStatusCode;
        private Long version;
        private LocalDateTime registrationCompletedAt;
    }

    @Data
    public static class MerchantSummaryItemVO {
        private String merchantRef;
        private String merchantTypeCode;
        private String registrationIdentitySummary;
        private String registrationStatusCode;
        private Long registrationVersion;
        private LocalDateTime registrationCompletedAt;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
        private String subjectSubmissionRef;
        private String subjectEffectStatusCode;
        private String subjectProcessStatusCode;
        private Long subjectVersion;
        private String qualificationSubmissionRef;
        private String qualificationEffectStatusCode;
        private String qualificationProcessStatusCode;
        private Long qualificationVersion;
        private String assignedReviewerRef;
        private String assignedReviewerLogin;
    }

    public record MerchantListVO(List<MerchantSummaryItemVO> records,
                                 long total,
                                 int pageNum,
                                 int pageSize,
                                 int pages) {
    }

    public record MerchantTodoHandoverResultVO(String targetReviewerAccountRef,
                                               int transferredCount,
                                               int createdCount,
                                               List<String> sampleHandoverTodoRefs) {
    }

    public record MaterialFileVO(String fileRef,
                                 String objectMime,
                                 Long objectSizeBytes,
                                 String objectSha256) {
    }

    public record MaterialItemVO(String materialRef,
                                 String materialCode,
                                 Long materialVersion,
                                 String applicabilityCode,
                                 List<MaterialFileVO> files,
                                 Map<String, String> structuredFields) {
    }

    @Data
    public static class CertificationCurrentVO {
        private String submissionRef;
        private String certificationTypeCode;
        private Long certificationVersion;
        private String currentEffectStatusCode;
        private String processKindCode;
        private String processStatusCode;
        private String decisionCode;
        private String decisionReason;
        private String correctionScope;
        private LocalDateTime rectificationDueAt;
        private String subjectApplicabilityGateCode;
        private Boolean qualificationUsable;
        private LocalDateTime effectiveAt;
        private LocalDateTime expiresAt;
        private Long version;
        private List<MaterialItemVO> materials = List.of();
    }

    @Data
    public static class AiTaskVO {
        private String taskRef;
        private String submissionRef;
        private String taskTypeCode;
        private String taskStatusCode;
        private Long version;
        private String providerCode;
        private String candidateResultJson;
        private String uncertaintySummary;
        private String conflictSummary;
        private String riskSummary;
        private String failureReason;
        private java.math.BigDecimal confidence;
        private Boolean unverified;
        private Boolean unofficialSimulation;
        private LocalDateTime createdAt;
        private LocalDateTime completedAt;
    }

    /** 商户触发 AI 后仅可见的业务回执，不包含 AI 内部结果或风险字段。 */
    @Data
    public static class MerchantAiTaskReceiptVO {
        private String taskRef;
        private String submissionRef;
        private String taskTypeCode;
        private LocalDateTime createdAt;
        private LocalDateTime completedAt;
    }

    public record CertificationStatusVO(String merchantRef, String merchantTypeCode,
                                        String registrationIdentitySummary,
                                        String registrationStatusCode, Long registrationVersion,
                                        String disputeReasonCode,
                                        CertificationCurrentVO subject, CertificationCurrentVO qualification,
                                        boolean subjectUsable, boolean qualificationUsable) {
    }

    /** 商户入驻 OCR 预填建议字段；仅用于表单回填，不向商户暴露内部 AI 判定明细。 */
    @Data
    public static class OcrPrefilledFieldsVO {
        private String name;
        private String documentNumber;
        private String holder;
        private String address;
        private String businessScope;
        private String validFrom;
        private String validUntil;
        private Boolean longTerm;
        private String issuingAuthority;
    }

    public record OnboardingOcrPrefillVO(String fileRef,
                                         String certificateType,
                                         boolean recognized,
                                         OcrPrefilledFieldsVO prefilledFields,
                                         String notice) {
    }

    public record MerchantOnboardingSubmitVO(String merchantRef,
                                             String merchantTypeCode,
                                             String registrationStatusCode,
                                             Long registrationVersion,
                                             boolean duplicateIdentityDetected,
                                             String guidanceMessage,
                                             CertificationCurrentVO subject,
                                             CertificationCurrentVO qualification) {
    }

    public record ReviewerOptionVO(String accountRef, String loginIdentifier) {
    }

    public record FieldComparisonVO(String stage,
                                    String fieldKey,
                                    String fieldLabel,
                                    String merchantValue,
                                    String aiValue,
                                    String matchStatus,
                                    String sourceTaskRef) {
    }

    public record ReviewWorkbenchVO(String merchantRef,
                                    String merchantTypeCode,
                                    String registrationIdentitySummary,
                                    String registrationStatusCode,
                                    Long registrationVersion,
                                    String disputeReasonCode,
                                    boolean duplicateIdentitySuspected,
                                    LocalDateTime createdAt,
                                    LocalDateTime updatedAt,
                                    CertificationCurrentVO subject,
                                    CertificationCurrentVO qualification,
                                    boolean subjectUsable,
                                    boolean qualificationUsable,
                                    boolean reviewerDutyActive,
                                    String assignedReviewerRef,
                                    String assignedReviewerLogin,
                                    List<ReviewerOptionVO> availableReviewers,
                                    List<AiTaskVO> aiTasks,
                                    List<FieldComparisonVO> fieldComparisons,
                                    List<String> commonRejectionReasons) {
    }

    public record WorkbenchAssignResultVO(String merchantRef,
                                          String assignedReviewerRef,
                                          String assignedReviewerLogin,
                                          int transferredCount,
                                          int createdCount) {
    }

    /** 双认证分别投影，不包含原件引用、AI 内部明细或内部审核理由。 */
    public record CertificationSummaryVO(String merchantRef, String merchantTypeCode,
                                         boolean registrationCompleted,
                                         CertificationEffectSummaryVO subject,
                                         CertificationEffectSummaryVO qualification,
                                         boolean qualificationUsable, String qualificationApplicabilityGate) {
    }

    public record CertificationEffectSummaryVO(String currentEffectStatusCode, Long certificationVersion,
                                               LocalDateTime effectiveAt, LocalDateTime expiresAt,
                                               List<String> applicableMaterialCodes,
                                               Map<String, String> minimumStructuredSummary) {
    }

    @Data
    public static class HistoryVO {
        private String historyTypeCode;
        private String fromCode;
        private String toCode;
        private String reasonCode;
        private LocalDateTime occurredAt;
    }

    @Data
    public static class CertificationHistoryListVO {
        private List<HistoryVO> records;
        private long total;
        private int pageNum;
        private int pageSize;
        private int pages;
    }
}
