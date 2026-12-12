package com.zcx.mapper.identity;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.entity.identity.UserAccount;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 用户账户持久化访问边界。 */
@Mapper
public interface UserAccountMapper extends BaseMapper<UserAccount> {

    UserAccount selectByLoginIdentifier(@Param("loginIdentifier") String loginIdentifier);

    UserAccount selectByAccountRef(@Param("accountRef") String accountRef);

    UserAccount selectByAccountRefForUpdate(@Param("accountRef") String accountRef);

    UserAccount selectByAccountRefForUpdateNowait(@Param("accountRef") String accountRef);

    UserAccount selectByAccountRefForShare(@Param("accountRef") String accountRef);

    UserAccount selectByLoginIdentifierForUpdate(@Param("loginIdentifier") String loginIdentifier);

    int disable(@Param("id") Long id, @Param("now") LocalDateTime now);

    int updatePassword(@Param("id") Long id,
                       @Param("passwordHash") String passwordHash,
                       @Param("mustChangePassword") boolean mustChangePassword,
                       @Param("passwordUpdatedAt") LocalDateTime passwordUpdatedAt,
                       @Param("updatedAt") LocalDateTime updatedAt);

    UserAccount selectContactById(@Param("id") Long id);

    int updateContactSettings(@Param("id") Long id,
                              @Param("contactEmail") String contactEmail,
                              @Param("emailNotificationEnabled") boolean emailNotificationEnabled,
                              @Param("updatedAt") LocalDateTime updatedAt);
}
