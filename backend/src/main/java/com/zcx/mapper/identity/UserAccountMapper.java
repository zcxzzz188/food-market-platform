package com.zcx.mapper.identity;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.entity.identity.UserAccount;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 用户账户持久化访问边界。 */
@Mapper
public interface UserAccountMapper extends BaseMapper<UserAccount> {

    UserAccount selectByLoginIdentifier(@Param("loginIdentifier") String loginIdentifier);

    UserAccount selectByAccountRef(@Param("accountRef") String accountRef);
}
