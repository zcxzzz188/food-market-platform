package com.zcx.mapper.notice;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.query.notice.NotificationRecord;
import com.zcx.domain.entity.notice.Notification;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 系统内通知持久化边界。 */
@Mapper
public interface NotificationMapper extends BaseMapper<Notification> {

    List<NotificationRecord> listMine(@Param("accountId") Long accountId,
                                      @Param("organizerId") Long organizerId,
                                      @Param("platformOnly") boolean platformOnly,
                                      @Param("unread") Boolean unread,
                                      @Param("afterId") Long afterId,
                                      @Param("now") LocalDateTime now,
                                      @Param("limit") int limit);
}
