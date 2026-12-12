package com.zcx.mapper.market;

import com.zcx.domain.entity.market.MarketPublicationHistory;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 市集公开轴历史追加边界。 */
@Mapper
public interface MarketPublicationHistoryMapper {

    int insert(MarketPublicationHistory item);

    List<MarketPublicationHistory> listByMarket(@Param("marketRef") String marketRef);
}
