package com.zcx.mapper.market;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.entity.market.FoodMarket;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 活动租户范围锚点持久化边界。 */
@Mapper
public interface FoodMarketMapper extends BaseMapper<FoodMarket> {

    FoodMarket selectByRef(@Param("marketRef") String marketRef);

    FoodMarket selectByRefAndOrganizer(@Param("marketRef") String marketRef,
                                       @Param("organizerId") Long organizerId);

    FoodMarket selectSlice1ByRefForUpdate(@Param("marketRef") String marketRef);

    List<FoodMarket> listSlice1ByOrganizer(@Param("organizerId") Long organizerId,
                                           @Param("lifecycleStatus") String lifecycleStatus,
                                           @Param("applicationStatus") String applicationStatus);

    List<FoodMarket> listPublishedSlice1();

    int insertSlice1(@Param("market") FoodMarket market);

    int updateSlice1(@Param("market") FoodMarket market,
                     @Param("expectedVersion") Long expectedVersion);
}
