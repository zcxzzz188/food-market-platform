package com.zcx.mapper.market;

import com.zcx.domain.entity.market.MarketApplicationPolicy;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 市集申请策略的版本化配置边界。 */
@Mapper
public interface MarketApplicationPolicyMapper {

    MarketApplicationPolicy selectByMarketRef(@Param("marketRef") String marketRef);

    int insert(MarketApplicationPolicy item);

    int update(@Param("item") MarketApplicationPolicy item,
               @Param("expectedVersion") Long expectedVersion);
}
