package com.zcx.domain.vo.merchant;

import java.time.LocalDateTime;
import java.util.List;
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
    public static class CertificationCurrentVO {
        private String submissionRef;
        private String certificationTypeCode;
        private Long certificationVersion;
        private String currentEffectStatusCode;
        private String processKindCode;
        private String processStatusCode;
        private String decisionCode;
        private String subjectApplicabilityGateCode;
        private Boolean qualificationUsable;
        private LocalDateTime effectiveAt;
        private LocalDateTime expiresAt;
        private Long version;
    }

    @Data
    public static class AiTaskVO {
        private String taskRef;
        private String submissionRef;
        private String taskTypeCode;
        private String taskStatusCode;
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

    @Data
    public static class CertificationSummaryVO {
        private String merchantRef;
        private String merchantTypeCode;
        private Boolean registrationCompleted;
        private String subjectCurrentEffectStatusCode;
        private String qualificationCurrentEffectStatusCode;
        private Boolean qualificationUsable;
        private String qualificationApplicabilityGate;
        private Long certificationVersion;
        private LocalDateTime effectiveAt;
        private LocalDateTime expiresAt;
        private String minimumStructuredSummary;
        private String manualConclusionSummary;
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
