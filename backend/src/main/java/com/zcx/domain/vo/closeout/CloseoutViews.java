package com.zcx.domain.vo.closeout;

import java.time.LocalDateTime;
import java.util.List;

public final class CloseoutViews {
    private CloseoutViews() { }
    public record Check(String checkRef,String marketRef,int openRectifications,int unhandledInspections,
                        int pendingAttendance,String certificationSnapshot,String resultCode,String reasonSummary,
                        String actorAccountRef,LocalDateTime recordedAt,Long version) { }
    public record Completion(String marketRef,String stateCode,Long version,Check latestCheck) { }
    public record Publication(String publicationRef,String onsiteRef,String marketRef,String periodCode,
                              String stateCode,String merchantDisplayName,String boothDisplayName,
                              String basisSummary,boolean merchantConfirmed,String consentSourceCode,Long version) { }
    public record PublicationHistory(String historyRef,String publicationRef,String actionCode,String snapshotJson,
                                     String actorAccountRef,LocalDateTime recordedAt,Long version) { }
    /** 活动期批量公示预览单条明细。 */
    public record BatchPreviewItem(String onsiteRef,String applicationRef,String merchantRef,
                                   String boothCode,String boothLabel,String consentStatus,
                                   boolean allowMerchantName,boolean allowBoothName,
                                   String authorizedMerchantDisplayName,LocalDateTime consentedAt,
                                   LocalDateTime withdrawnAt,String publicationRef,String publicationState,
                                   Long publicationVersion,String consentSourceCode,
                                   String previewMerchantDisplayName,String previewBoothDisplayName,
                                   boolean eligibleForBatchPublish,String ineligibleReason) { }
    /** 活动期批量公示预览汇总。 */
    public record BatchPreview(String marketRef,String marketLifecycleStatus,String marketPublicStatus,
                               int totalAllocated,int consentedCount,int unconsentedCount,int withdrawnCount,
                               int alreadyPublishedCount,int publishableCount,
                               String activePeriodRuleNotice,String postEventRuleNotice,String recheckRuleNotice,
                               List<BatchPreviewItem> items) { }
    /** 活动期批量公示执行结果。 */
    public record BatchPublishResult(String marketRef,int publishedCount,int skippedCount,
                                     List<Publication> publications) { }
    /** 商户报名授权撤回结果。 */
    public record ConsentWithdrawResult(String applicationRef,boolean consentGranted,LocalDateTime withdrawnAt,
                                        String withdrawReason,String publicationRef,String publicationState) { }
    /** 游客只得到本对象经人工确认的展示字段，不连接私有历史。 */
    public record PublicParticipation(String publicationRef,String marketRef,String merchantDisplayName,
                                      String boothDisplayName,boolean demoDataFlag,String periodCode) { }
    public record Page<T>(List<T> records,long total,int pageNum,int pageSize,int pages) { }
}
