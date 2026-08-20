package com.zcx.mapper.market;

import com.zcx.domain.entity.market.MarketPublicationHistory;
import org.apache.ibatis.annotations.Mapper;

/** 市集公开轴历史追加边界。 */
@Mapper
public interface MarketPublicationHistoryMapper {

    int insert(MarketPublicationHistory item);
}
