package com.zcx.domain.vo.onsite;

import java.time.LocalDateTime;
import java.util.List;

public final class OnsiteViews {
    private OnsiteViews() { }
    public record Policy(String marketRef, LocalDateTime deadlineLimitAt, Long version) { }
    public record Booth(String boothRef, String marketRef, String code, String label) { }
    public record AccessibleMarket(String marketRef, String displayName, String venueSummary, String lifecycleStatus,
                                   LocalDateTime plannedStartAt, LocalDateTime plannedEndAt,
                                   int participationCount, int checkedInCount, int openRectificationCount) { }
    public record AllocationCandidate(String applicationRef, String merchantRef, String merchantName,
                                      String merchantTypeCode, String decisionRef, String onsiteRef,
                                      long expectedVersion) { }
    public record Allocation(String allocationRef, String boothRef, String boothCode, String boothLabel,
                              String decisionRef, LocalDateTime createdAt) { }
    public record Participation(String onsiteRef, String applicationRef, String marketRef, String merchantRef,
                                String allocationStatus, String attendanceStatus, String operatingDisposition,
                                boolean attended, boolean qualificationBlocked, String basisReason, Long version,
                                Allocation currentAllocation,
                                String merchantName, String marketDisplayName, LocalDateTime marketPlannedEndAt,
                                int openRectificationCount, int pendingRecheckCount,
                                LocalDateTime nearestRectificationDueAt, String checkinCode,
                                LocalDateTime serverVerifiedAt) { }
    public record LookupResult(boolean matched, String matchedBy, String notice, LocalDateTime serverVerifiedAt,
                               Participation participation) { }
    public record ReminderBatchResult(String marketRef, int sentCount, int skippedCount, List<String> targetOnsiteRefs) { }
    public record DueReminderResult(String rectificationRef, String onsiteRef, LocalDateTime dueAt,
                                    long remainingMinutes, boolean overdue, String noticeSummary) { }
    public record Inspection(String inspectionRef, String onsiteRef, String outcomeCode, String factsSummary,
                             String factRef, LocalDateTime occurredAt) { }
    public record Rectification(String rectificationRef, String inspectionRef, String onsiteRef, String stateCode,
                                String requirementSummary, boolean evidenceRequired, LocalDateTime dueAt,
                                boolean overdue, String latestSubmissionRef, String latestReviewRef,
                                boolean evidenceComplete, Long version) { }
    public record Fact(String factRef, String typeCode, String dataJson, String actorAccountRef,
                       LocalDateTime occurredAt, LocalDateTime recordedAt, List<String> fileRefs) { }
    public record Page<T>(List<T> records, long total, int pageNum, int pageSize, int pages) { }
}
