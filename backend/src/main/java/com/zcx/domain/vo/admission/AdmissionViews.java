package com.zcx.domain.vo.admission;

import com.zcx.domain.vo.merchant.MerchantCertificationViews.CertificationSummaryVO;
import java.time.LocalDateTime;
import java.util.List;

public final class AdmissionViews {
    private AdmissionViews() { }
    public record Application(String applicationRef, String marketRef, String merchantRef, String merchantTypeCode,
                              String statusCode, String reassessmentCode, Long version, Long materialVersion,
                              Long reviewRound, boolean reviewAccepted, boolean specialRequired,
                              boolean specialSatisfied, LocalDateTime correctionDueAt, LocalDateTime submittedAt,
                              ActivityBasis currentActivityBasis, CertificationCheck certificationCheck, List<Material> materials,
                              List<Review> reviews, List<Special> specialConfirmations, List<Decision> decisions,
                              PublicationConsent publicationConsent) { }
    public record PublicationConsent(boolean consentGranted, boolean allowMerchantName, boolean allowBoothName,
                                     String authorizedMerchantDisplayName, String purposeSummary,
                                     String activePeriodScopeSummary, String postEventScopeSummary,
                                     LocalDateTime consentedAt, LocalDateTime withdrawnAt, String withdrawReason,
                                     long version) { }
    public record CertificationCheck(String checkRef, String checkpointCode, LocalDateTime checkedAt,
                                     CertificationSummaryVO summary, ActivityBasis activityBasis) { }
    public record ActivityBasis(String venueSummary, LocalDateTime plannedStartAt, LocalDateTime plannedEndAt,
                                Long policyVersion, List<String> conditionCodes, List<String> materialCodes) { }
    public record Material(String materialRef, String materialCode, Long materialVersion,
                            String summary, List<String> fileRefs) { }
    public record Review(String reviewRef, Long reviewRound, String conclusionCode, String locationMatch,
                          String timeMatch, String projectsMatch, String affectedScope, String reasonSummary,
                          LocalDateTime dueAt, String assignmentRef, LocalDateTime createdAt) { }
    public record Special(String specialRef, Long reviewRound, String conclusionCode, String basisSummary,
                           LocalDateTime dueAt, String assignmentRef, LocalDateTime createdAt) { }
    public record Decision(String decisionRef, String conclusionCode, String effectStatusCode,
                            String previousDecisionRef, String reasonSummary, String assignmentRef,
                            LocalDateTime createdAt) { }
    public record History(String historyRef, String stateDimensionCode, String fromStateCode,
                           String toStateCode, String reasonCode, String affectedScope, LocalDateTime occurredAt) { }
    public record ApplicationList(List<ApplicationItem> records, long total, int pageNum, int pageSize, int pages) { }
    public record ApplicationItem(String applicationRef, String marketRef, String merchantRef,
                                  String statusCode, String reassessmentCode, Long version) { }
    public record HistoryList(List<History> records, long total, int pageNum, int pageSize, int pages) { }
}
