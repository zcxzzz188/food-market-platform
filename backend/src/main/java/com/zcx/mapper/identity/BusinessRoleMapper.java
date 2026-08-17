package com.zcx.mapper.identity;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.entity.identity.BusinessRole;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 固定业务角色持久化访问边界。 */
@Mapper
public interface BusinessRoleMapper extends BaseMapper<BusinessRole> {

    BusinessRole selectEffectiveByCode(@Param("roleCode") String roleCode);
}
