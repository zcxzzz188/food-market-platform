package com.zcx.mapper.identity;

import com.zcx.domain.entity.market.ActivityReviewerAssignment;
import com.zcx.domain.entity.market.MarketAuthorization;
import com.zcx.domain.entity.notice.TodoItem;
import com.zcx.domain.entity.notice.Notification;
import com.zcx.domain.entity.organization.OrganizerMember;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 受控撤权用例的责任交接与依赖关系查询，不提供外部写入口。 */
@Mapper
public interface RevocationCascadeMapper {
    Long serializeAccessChanges();
    List<Long> accountOrganizations(@Param("account") Long account);
    List<Long> organizationMarkets(@Param("organizer") Long organizer);
    List<Long> currentOrganizationMarkets(@Param("organizer") Long organizer);
    Long lockMarket(@Param("market") Long market);
    Long lockOrganizer(@Param("organizer") Long organizer);
    List<OrganizerMember> membersForUpdate(@Param("account") Long account);
    List<MarketAuthorization> authorizationsForUpdate(@Param("member") Long member);
    List<ActivityReviewerAssignment> assignmentsForUpdate(@Param("member") Long member, @Param("market") Long market);
    List<TodoItem> pendingForUpdate(@Param("account") Long account, @Param("organizer") Long organizer,
                                   @Param("market") Long market, @Param("scope") String scope);
    Long replacement(@Param("organizer") Long organizer, @Param("excluded") Long excluded, @Param("now") LocalDateTime now);
    List<Notification> followupsForUpdate(@Param("account") Long account, @Param("organizer") Long organizer,
                                          @Param("market") Long market, @Param("scope") String scope);
}
