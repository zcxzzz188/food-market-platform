package com.zcx.domain.entity.onsite;

import java.time.LocalDateTime;
import lombok.Data;

public final class OnsiteRecords {
    private OnsiteRecords() { }
    @Data public static class Policy {
        private String marketRef;
        private LocalDateTime deadlineLimitAt;
        private Long updatedByAccountId;
        private Long version;
    }
    @Data public static class Booth {
        private Long id;
        private String boothRef;
        private Long marketId;
        private String marketRef;
        private String code;
        private String label;
        private Long createdByAccountId;
        private LocalDateTime createdAt;
    }
    @Data public static class AccessibleMarket {
        private Long marketId;
        private String marketRef;
        private String displayName;
        private String venueSummary;
        private String lifecycleStatus;
        private LocalDateTime plannedStartAt;
        private LocalDateTime plannedEndAt;
        private Integer participationCount;
        private Integer checkedInCount;
        private Integer openRectificationCount;
    }
    @Data public static class AllocationCandidate {
        private String applicationRef;
        private String merchantRef;
        private String merchantName;
        private String merchantTypeCode;
        private String decisionRef;
        private String onsiteRef;
        private Long onsiteVersion;
    }
    @Data public static class Participation {
        private Allocation allocation;
        private String marketLifecycleStatus;
        private String marketDisplayName;
        private String marketVenueSummary;
        private LocalDateTime marketPlannedStartAt;
        private LocalDateTime marketPlannedEndAt;
        private String merchantName;
        private Integer openRectificationCount;
        private Integer pendingRecheckCount;
        private LocalDateTime nearestRectificationDueAt;
        private Long id;
        private String onsiteRef;
        private Long applicationId;
        private String applicationRef;
        private Long marketId;
        private String marketRef;
        private Long organizerId;
        private String merchantRef;
        private Long merchantAccountId;
        private String allocationStatus;
        private String attendanceStatus;
        private String operatingDisposition;
        private Boolean attended;
        private Boolean qualificationBlocked;
        private String basisReason;
        private Long version;
        private LocalDateTime createdAt;
    }
    @Data public static class Allocation {
        private Long id;
        private String allocationRef;
        private Long onsiteId;
        private Long marketId;
        private Long boothId;
        private String boothRef;
        private String boothCode;
        private String boothLabel;
        private String decisionRef;
        private Boolean currentMarker;
        private LocalDateTime createdAt;
    }
    @Data public static class Inspection {
        private Long id;
        private String inspectionRef;
        private Long onsiteId;
        private String onsiteRef;
        private String outcomeCode;
        private String factsSummary;
        private String factRef;
        private LocalDateTime occurredAt;
    }
    @Data public static class Rectification {
        private Long id;
        private String rectificationRef;
        private Long inspectionId;
        private String inspectionRef;
        private Long onsiteId;
        private String onsiteRef;
        private String stateCode;
        private String requirementSummary;
        private Boolean evidenceRequired;
        private LocalDateTime dueAt;
        private String latestSubmissionRef;
        private String latestReviewRef;
        private Boolean evidenceComplete;
        private Long version;
    }
    @Data public static class Fact {
        private String fileRefsJson;
        private Long id;
        private String factRef;
        private Long onsiteId;
        private Long rectificationId;
        private String typeCode;
        private String dataJson;
        private Long actorAccountId;
        private String actorAccountRef;
        private LocalDateTime occurredAt;
        private LocalDateTime recordedAt;
    }
}
