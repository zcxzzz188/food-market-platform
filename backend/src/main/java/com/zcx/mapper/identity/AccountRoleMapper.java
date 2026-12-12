package com.zcx.mapper.identity;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.query.identity.CurrentRoleRecord;
import com.zcx.domain.entity.identity.AccountRole;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 账户角色授予与撤销历史持久化访问边界。 */
@Mapper
public interface AccountRoleMapper extends BaseMapper<AccountRole> {

    int revoke(@Param("accountId") Long accountId, @Param("roleCode") String roleCode,
               @Param("now") LocalDateTime now);

    List<CurrentRoleRecord> selectCurrentRolesForUpdate(@Param("accountId") Long accountId,
                                                       @Param("now") LocalDateTime now);

    List<CurrentRoleRecord> selectCurrentRoles(@Param("accountId") Long accountId,
                                               @Param("now") LocalDateTime now);
}
