package com.zcx.mapper.notice;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.entity.notice.Notification;
import com.zcx.domain.entity.notice.NotificationChannelDelivery;
import com.zcx.domain.query.notice.NotificationRecord;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 系统内通知、四态追踪与渠道投递持久化边界。 */
@Mapper
public interface NotificationMapper extends BaseMapper<Notification> {

    com.zcx.domain.query.notice.NotificationResponsibilityScope responsibilityScope(
            @Param("organizer") Long organizer, @Param("market") Long market,
            @Param("type") String type, @Param("source") String source);

    Long lockResponsibilityAccount(@Param("account") Long account);

    boolean validResponsibilityOwner(@Param("account") Long account, @Param("organizer") Long organizer,
            @Param("market") Long market, @Param("scope") String scope, @Param("merchant") Long merchant,
            @Param("recipient") Long recipient, @Param("now") LocalDateTime now);

    Notification selectDelivery(@Param("ref") String ref, @Param("lock") boolean lock);

    int updateDeliveryOwner(@Param("id") Long id, @Param("version") Long version,
                            @Param("owner") Long owner, @Param("now") LocalDateTime now);

    int transferFollowup(@Param("id") Long id, @Param("version") Long version,
                         @Param("owner") Long owner, @Param("now") LocalDateTime now);

    List<NotificationRecord> listMine(@Param("accountId") Long accountId,
                                      @Param("organizerId") Long organizerId,
                                      @Param("platformRole") boolean platformRole,
                                      @Param("organizerAdmin") boolean organizerAdmin,
                                      @Param("unread") Boolean unread,
                                      @Param("now") LocalDateTime now);

    List<NotificationRecord> listMineByReachState(@Param("accountId") Long accountId,
                                                  @Param("organizerId") Long organizerId,
                                                  @Param("platformRole") boolean platformRole,
                                                  @Param("organizerAdmin") boolean organizerAdmin,
                                                  @Param("unread") Boolean unread,
                                                  @Param("reachState") String reachState,
                                                  @Param("now") LocalDateTime now);

    Notification selectByRefAndAccountForUpdate(@Param("notificationRef") String notificationRef,
                                                @Param("accountId") Long accountId,
                                                @Param("organizerId") Long organizerId,
                                                @Param("platformRole") boolean platformRole,
                                                @Param("organizerAdmin") boolean organizerAdmin,
                                                @Param("now") LocalDateTime now);

    NotificationRecord selectViewByRefAndAccount(@Param("notificationRef") String notificationRef,
                                                 @Param("accountId") Long accountId,
                                                 @Param("organizerId") Long organizerId,
                                                 @Param("platformRole") boolean platformRole,
                                                 @Param("organizerAdmin") boolean organizerAdmin,
                                                 @Param("now") LocalDateTime now);

    int markRead(@Param("id") Long id,
                 @Param("accountId") Long accountId,
                 @Param("expectedVersion") Long expectedVersion,
                 @Param("readAt") LocalDateTime readAt,
                 @Param("updatedAt") LocalDateTime updatedAt);

    int markConfirmed(@Param("id") Long id,
                      @Param("accountId") Long accountId,
                      @Param("expectedVersion") Long expectedVersion,
                      @Param("confirmedAt") LocalDateTime confirmedAt,
                      @Param("confirmNote") String confirmNote,
                      @Param("updatedAt") LocalDateTime updatedAt);

    int markFollowupPending(@Param("id") Long id,
                            @Param("updatedAt") LocalDateTime updatedAt);

    List<NotificationRecord> listFollowups(@Param("actorAccountId") Long actorAccountId,
                                           @Param("organizerId") Long organizerId,
                                           @Param("platformAdmin") boolean platformAdmin,
                                           @Param("platformReviewer") boolean platformReviewer,
                                           @Param("organizerAdmin") boolean organizerAdmin,
                                           @Param("followupStatus") String followupStatus,
                                           @Param("now") LocalDateTime now);

    Notification selectFollowupByRefForUpdate(@Param("notificationRef") String notificationRef,
                                              @Param("actorAccountId") Long actorAccountId,
                                              @Param("organizerId") Long organizerId,
                                              @Param("platformAdmin") boolean platformAdmin,
                                              @Param("platformReviewer") boolean platformReviewer,
                                              @Param("organizerAdmin") boolean organizerAdmin,
                                              @Param("now") LocalDateTime now);

    NotificationRecord selectFollowupViewByRef(@Param("notificationRef") String notificationRef,
                                               @Param("actorAccountId") Long actorAccountId,
                                               @Param("organizerId") Long organizerId,
                                               @Param("platformAdmin") boolean platformAdmin,
                                               @Param("platformReviewer") boolean platformReviewer,
                                               @Param("organizerAdmin") boolean organizerAdmin,
                                               @Param("now") LocalDateTime now);

    int resolveFollowup(@Param("id") Long id,
                        @Param("expectedVersion") Long expectedVersion,
                        @Param("channelCode") String channelCode,
                        @Param("followupNote") String followupNote,
                        @Param("followupByAccountId") Long followupByAccountId,
                        @Param("followupAt") LocalDateTime followupAt,
                        @Param("updatedAt") LocalDateTime updatedAt);

    NotificationRecord selectFollowupViewForRetry(@Param("notificationRef") String notificationRef,
                                                  @Param("actorAccountId") Long actorAccountId,
                                                  @Param("organizerId") Long organizerId,
                                                  @Param("platformAdmin") boolean platformAdmin,
                                                  @Param("platformReviewer") boolean platformReviewer,
                                                  @Param("organizerAdmin") boolean organizerAdmin,
                                                  @Param("now") LocalDateTime now);

    int insertChannelDelivery(NotificationChannelDelivery delivery);

    int updateChannelDelivery(NotificationChannelDelivery delivery);

    NotificationChannelDelivery selectChannelDelivery(@Param("notificationId") Long notificationId,
                                                      @Param("channelCode") String channelCode);

    List<NotificationChannelDelivery> selectChannelDeliveriesByNotificationIds(@Param("notificationIds") List<Long> notificationIds);
}
