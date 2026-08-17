package com.zcx.mapper.market;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.query.market.MarketAuthorizationRecord;
import com.zcx.domain.entity.market.MarketAuthorization;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 活动授权当前视图与撤回事实持久化边界。 */
@Mapper
public interface MarketAuthorizationMapper extends BaseMapper<MarketAuthorization> {

    MarketAuthorizationRecord selectByRefAndMarket(@Param("authorizationRef") String authorizationRef,
                                                    @Param("marketId") Long marketId,
                                                    @Param("organizerId") Long organizerId);

    MarketAuthorization selectByRefAndMarketForUpdate(@Param("authorizationRef") String authorizationRef,
                                                      @Param("marketId") Long marketId,
                                                      @Param("organizerId") Long organizerId);

    boolean existsCurrentByMarketMemberScope(@Param("marketId") Long marketId,
                                             @Param("organizerMemberId") Long organizerMemberId,
                                             @Param("scopeCode") String scopeCode);

    boolean existsCurrentReviewAuthorization(@Param("marketId") Long marketId,
                                             @Param("organizerMemberId") Long organizerMemberId,
                                             @Param("now") LocalDateTime now);

    boolean existsCurrentAuthorizationForAccount(@Param("marketId") Long marketId,
                                                 @Param("accountId") Long accountId,
                                                 @Param("now") LocalDateTime now);

    boolean existsCurrentAuthorizationForAccountAndScope(@Param("marketId") Long marketId,
                                                         @Param("accountId") Long accountId,
                                                         @Param("scopeCode") String scopeCode,
                                                         @Param("now") LocalDateTime now);

    int revoke(@Param("id") Long id,
               @Param("expectedVersion") Long expectedVersion,
               @Param("revokedByAccountId") Long revokedByAccountId,
               @Param("revokedAt") LocalDateTime revokedAt,
               @Param("reason") String reason,
               @Param("updatedAt") LocalDateTime updatedAt);
}
