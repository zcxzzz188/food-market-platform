package com.zcx.domain.entity.admission;

import java.time.LocalDateTime;
import lombok.Data;

/** 活动准入持久化记录；禁止直接作为 HTTP 返回值。 */
public final class AdmissionRecords {
    private AdmissionRecords() { }

    @Data
    public static class Application {
        private Long id;
        private String applicationRef;
        private Long organizerId;
        private Long marketId;
        private Long merchantId;
        private String marketRef;
        private String merchantRef;
        private Long merchantAccountId;
        private Boolean currentMarker;
        private String statusCode;
        private String resumeStatusCode;
        private String reassessmentCode;
        private String merchantTypeCode;
        private Long materialVersion;
        private Long reviewRound;
        private Boolean reviewAccepted;
        private Boolean specialRequired;
        private Boolean specialSatisfied;
        private Long subjectCursor;
        private Long qualificationCursor;
        private Long organizerCursor;
        private String marketBasisHash;
        private String certificationBasisHash;
        private String materialBasisHash;
        private String reliedMaterialCodes;
        private Long acceptedPolicyVersion;
        private LocalDateTime correctionDueAt;
        private LocalDateTime submittedAt;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
        private Long version;
    }

    @Data
    public static class Check {
        private Long id;
        private String checkRef;
        private Long applicationId;
        private String checkpointCode;
        private Long subjectCertificationVersion;
        private Long qualificationCertificationVersion;
        private String summaryJson;
        private String activityBasisJson;
        private LocalDateTime checkedAt;
        private Long checkedByAccountId;
    }

    @Data
    public static class Material {
        private Long id;
        private String materialRef;
        private Long applicationId;
        private String materialCode;
        private Long materialVersion;
        private String summaryText;
        private Long certificationCheckId;
        private Long submittedByAccountId;
        private LocalDateTime createdAt;
    }

    @Data
    public static class Review {
        private Long materialVersion;
        private String reliedMaterialCodes;
        private Long id;
        private String reviewRef;
        private Long applicationId;
        private Long reviewRound;
        private String conclusionCode;
        private String locationMatch;
        private String timeMatch;
        private String projectsMatch;
        private String affectedScope;
        private String reasonSummary;
        private LocalDateTime dueAt;
        private Long reviewerAccountId;
        private String assignmentRef;
        private LocalDateTime createdAt;
    }

    @Data
    public static class Special {
        private Long materialVersion;
        private Long id;
        private String specialRef;
        private Long applicationId;
        private Long reviewRound;
        private String conclusionCode;
        private String basisSummary;
        private LocalDateTime dueAt;
        private Long previousConfirmationId;
        private Boolean currentMarker;
        private Long reviewerAccountId;
        private String assignmentRef;
        private LocalDateTime createdAt;
    }

    @Data
    public static class Decision {
        private Long materialVersion;
        private Long id;
        private String decisionRef;
        private Long applicationId;
        private Long reviewRound;
        private String conclusionCode;
        private String effectStatusCode;
        private String reasonSummary;
        private Long previousDecisionId;
        private Long certificationCheckId;
        private Boolean currentMarker;
        private Long reviewerAccountId;
        private String assignmentRef;
        private LocalDateTime createdAt;
    }

    @Data
    public static class Transition {
        private Long id;
        private String historyRef;
        private Long applicationId;
        private Long decisionId;
        private String stateDimensionCode;
        private String fromStateCode;
        private String toStateCode;
        private String reasonCode;
        private String affectedScope;
        private Long actorAccountId;
        private LocalDateTime occurredAt;
    }

    @Data
    public static class FileLink {
        private Long id;
        private Long activityMaterialId;
        private Long fileMetadataId;
        private String objectRef;
        private LocalDateTime createdAt;
    }

    @Data
    public static class PublicationConsent {
        private Long id;
        private Long applicationId;
        private Boolean consentGranted;
        private Boolean allowMerchantName;
        private Boolean allowBoothName;
        private String authorizedMerchantDisplayName;
        private String purposeSummary;
        private String activePeriodScopeSummary;
        private String postEventScopeSummary;
        private LocalDateTime consentedAt;
        private LocalDateTime withdrawnAt;
        private String withdrawReason;
        private LocalDateTime updatedAt;
        private Long version;
    }
}
