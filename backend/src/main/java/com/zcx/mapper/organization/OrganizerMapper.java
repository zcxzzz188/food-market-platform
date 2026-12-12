package com.zcx.mapper.organization;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.entity.organization.Organizer;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 组织租户范围锚点持久化边界。 */
@Mapper
public interface OrganizerMapper extends BaseMapper<Organizer> {

    Organizer selectByRef(@Param("organizerRef") String organizerRef);

    Long selectPlatformAdminAccountId(@Param("now") LocalDateTime now);

    Long selectOrganizerAdminAccountId(@Param("organizerId") Long organizerId,
                                       @Param("preferredAccountRef") String preferredAccountRef,
                                       @Param("now") LocalDateTime now);
}
