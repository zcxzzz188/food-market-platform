package com.zcx.domain.vo.market;

import java.time.LocalDateTime;
import java.util.List;

/** 市场授权和审核责任人资源视图。 */
public final class MarketViews {

    private MarketViews() {
    }

    public record MarketAuthorization(String authorizationRef,
                                      String marketRef,
                                      String memberRef,
                                      String scopeCode,
                                      LocalDateTime effectiveAt,
                                      LocalDateTime expiresAt,
                                      LocalDateTime revokedAt,
                                      boolean current,
                                      long version) {
    }

    public record ReviewerAssignment(String assignmentRef,
                                     String marketRef,
                                     String memberRef,
                                     LocalDateTime assignedAt,
                                     LocalDateTime endedAt,
                                     boolean current,
                                      long version) {
    }

    /** 轻量品类参考配额。 */
    public record CategoryQuota(String categoryName, Integer quotaCount) {
    }

    /** P-03 招商招摊信息与实时剩余名额视图。 */
    public record RecruitmentInfo(String feeSummary,
                                  String operatingConditions,
                                  LocalDateTime applicationOpenAt,
                                  LocalDateTime applicationDeadlineAt,
                                  String resultExpectedSummary,
                                  Integer totalBoothSlots,
                                  List<CategoryQuota> categoryQuotas,
                                  List<String> allowedMerchantTypes,
                                  String recruitmentMode,
                                  String inviteToken,
                                  int approvedCount,
                                  int allocatedCount,
                                  Integer remainingSlots,
                                  String slotMeaningNotice) {
    }

    /** 商户端在招市集与定向受邀报名落地页视图（清晰回答“受谁邀请、去哪报名、要什么、何时有结果”）。 */
    public record RecruitmentMarket(String marketRef,
                                    String organizerRef,
                                    String organizerDisplayName,
                                    String displayName,
                                    String categoryCode,
                                    String regionCode,
                                    String venueSummary,
                                    LocalDateTime plannedStartAt,
                                    LocalDateTime plannedEndAt,
                                    String lifecycleStatus,
                                    String applicationStatus,
                                    String feeSummary,
                                    String operatingConditions,
                                    LocalDateTime applicationOpenAt,
                                    LocalDateTime applicationDeadlineAt,
                                    String resultExpectedSummary,
                                    Integer totalBoothSlots,
                                    List<CategoryQuota> categoryQuotas,
                                    List<String> allowedMerchantTypes,
                                    String recruitmentMode,
                                    String inviteToken,
                                    int approvedCount,
                                    int allocatedCount,
                                    Integer remainingSlots,
                                    String slotMeaningNotice,
                                    List<String> conditionCodes,
                                    List<String> materialCategoryCodes,
                                    String existingApplicationRef,
                                    String existingApplicationStatus) {
    }

    public record RecruitmentMarketListVO(List<RecruitmentMarket> records,
                                          Long total,
                                          Integer pageNum,
                                          Integer pageSize,
                                          Integer pages) {
    }

    /** Slice 1 私有市集视图，包含三条独立状态轴及招商信息。 */
    public record Market(String marketRef,
                         String organizerRef,
                         String displayName,
                         String categoryCode,
                         String regionCode,
                         String venueSummary,
                         LocalDateTime plannedStartAt,
                         LocalDateTime plannedEndAt,
                         LocalDateTime factStartedAt,
                         LocalDateTime factEndedAt,
                         String lifecycleStatus,
                         String applicationStatus,
                         String publicStatus,
                         boolean demoDataFlag,
                         long marketVersion,
                         String reviewerAssignmentStatus,
                         ApplicationPolicy applicationPolicy,
                         RecruitmentInfo recruitment) {
    }

    /** 市集申请条件配置的只读视图。 */
    public record ApplicationPolicy(String policyRef,
                                    List<String> conditionCodes,
                                    List<String> materialCategoryCodes,
                                    long policyVersion) {
    }

    /** Slice 1 公共投影固定八字段。 */
    public record PublicMarket(String marketRef,
                               String displayName,
                               String categoryCode,
                               String regionCode,
                               String venueSummary,
                               LocalDateTime plannedStartAt,
                               LocalDateTime plannedEndAt,
                               boolean demoDataFlag) {
    }

    public record LifecycleHistory(String historyRef, String marketRef, String transitionCode,
                                   String fromLifecycleStatus, String toLifecycleStatus,
                                   String fromApplicationStatus, String toApplicationStatus,
                                   String reasonCode, String reasonText, String actorAccountRef,
                                   LocalDateTime occurredAt, Long version, String auditRef) {
    }

    public record PublicationHistory(String historyRef, String marketRef, String actionCode,
                                     String fromPublicStatus, String toPublicStatus,
                                     String reasonCode, String reasonText, String actorAccountRef,
                                     LocalDateTime occurredAt, String auditRef) {
    }

    public record LifecycleHistoryListVO(List<LifecycleHistory> records, Long total,
                                         Integer pageNum, Integer pageSize, Integer pages) {
    }

    public record PublicationHistoryListVO(List<PublicationHistory> records, Long total,
                                           Integer pageNum, Integer pageSize, Integer pages) {
    }

    public record MarketListVO(List<Market> records,
                               Long total,
                               Integer pageNum,
                               Integer pageSize,
                               Integer pages) {
    }

    public record PublicMarketListVO(List<PublicMarket> records,
                                     Long total,
                                     Integer pageNum,
                                     Integer pageSize,
                                     Integer pages) {
    }
}
