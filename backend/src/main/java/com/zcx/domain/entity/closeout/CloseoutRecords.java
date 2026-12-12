package com.zcx.domain.entity.closeout;

import java.time.LocalDateTime;
import lombok.Data;

public final class CloseoutRecords {
    private CloseoutRecords() { }
    @Data public static class Counts {
        private int openRectifications;
        private int unhandledInspections;
        private int pendingAttendance;
        public int total() { return openRectifications+unhandledInspections+pendingAttendance; }
    }
    @Data public static class Completion {
        private String marketRef;
        private String stateCode;
        private String latestCheckRef;
        private Long version;
    }
    @Data public static class Check {
        private String checkRef;
        private String marketRef;
        private int openRectifications;
        private int unhandledInspections;
        private int pendingAttendance;
        private String certificationSnapshot;
        private String resultCode;
        private String reasonSummary;
        private Long actorAccountId;
        private String actorAccountRef;
        private LocalDateTime recordedAt;
        private Long version;
    }
    @Data public static class Publication {
        private String publicationRef;
        private Long onsiteId;
        private String onsiteRef;
        private Long applicationId;
        private String applicationRef;
        private String marketRef;
        private Long merchantAccountId;
        private String periodCode;
        private String stateCode;
        private String merchantDisplayName;
        private String boothDisplayName;
        private String basisSummary;
        private boolean merchantConfirmed;
        private String consentSourceCode;
        private Long version;
    }
    @Data public static class AllocatedPublicationCandidate {
        private Long onsiteId;
        private String onsiteRef;
        private Long applicationId;
        private String applicationRef;
        private String merchantRef;
        private Long merchantAccountId;
        private String boothCode;
        private String boothLabel;
        private Boolean consentGranted;
        private Boolean allowMerchantName;
        private Boolean allowBoothName;
        private String authorizedMerchantDisplayName;
        private LocalDateTime consentedAt;
        private LocalDateTime withdrawnAt;
        private String withdrawReason;
        private String publicationRef;
        private String publicationPeriodCode;
        private String publicationStateCode;
        private String publicationMerchantDisplayName;
        private String publicationBoothDisplayName;
        private String publicationConsentSourceCode;
        private Long publicationVersion;
    }
    @Data public static class PublicationHistory {
        private String historyRef;
        private String publicationRef;
        private String actionCode;
        private String snapshotJson;
        private Long actorAccountId;
        private String actorAccountRef;
        private LocalDateTime recordedAt;
        private Long version;
    }
}
