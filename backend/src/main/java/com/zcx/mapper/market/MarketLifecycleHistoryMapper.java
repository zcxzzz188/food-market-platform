package com.zcx.mapper.market;

import com.zcx.domain.entity.market.MarketLifecycleHistory;
import org.apache.ibatis.annotations.Mapper;

/** 市集生命周期/申请窗口历史追加边界。 */
@Mapper
public interface MarketLifecycleHistoryMapper {

    int insert(MarketLifecycleHistory item);
}
