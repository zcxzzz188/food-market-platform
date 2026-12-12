package com.zcx.mapper.identity;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.entity.identity.AuthRefreshToken;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** Refresh Token 轮换与撤销事实持久化边界。 */
@Mapper
public interface AuthRefreshTokenMapper extends BaseMapper<AuthRefreshToken> {

    AuthRefreshToken selectByJtiForUpdate(@Param("tokenJti") String tokenJti);

    AuthRefreshToken selectByHashForUpdate(@Param("tokenHash") String tokenHash);

    boolean existsActiveFamily(@Param("tokenFamilyRef") String tokenFamilyRef,
                               @Param("now") LocalDateTime now);

    int revokeFamily(@Param("tokenFamilyRef") String tokenFamilyRef,
                     @Param("revokedAt") LocalDateTime revokedAt,
                     @Param("reason") String reason);

    int revokeAllActiveByAccount(@Param("accountId") Long accountId,
                                 @Param("revokedAt") LocalDateTime revokedAt,
                                 @Param("reason") String reason);

    int revokeToken(@Param("id") Long id,
                    @Param("expectedVersion") Long expectedVersion,
                    @Param("revokedAt") LocalDateTime revokedAt,
                    @Param("reason") String reason,
                    @Param("replacementJti") String replacementJti);
}
