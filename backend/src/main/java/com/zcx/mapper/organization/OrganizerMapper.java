package com.zcx.mapper.organization;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.entity.organization.Organizer;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 组织租户范围锚点持久化边界。 */
@Mapper
public interface OrganizerMapper extends BaseMapper<Organizer> {

    Organizer selectByRef(@Param("organizerRef") String organizerRef);
}
