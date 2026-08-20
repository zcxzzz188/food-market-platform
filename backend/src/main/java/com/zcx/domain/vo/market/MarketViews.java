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

    /** Slice 1 私有市集视图，包含三条独立状态轴。 */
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
                         ApplicationPolicy applicationPolicy) {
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
