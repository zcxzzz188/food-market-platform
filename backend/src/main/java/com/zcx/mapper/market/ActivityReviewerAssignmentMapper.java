package com.zcx.mapper.market;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.query.market.ReviewerAssignmentRecord;
import com.zcx.domain.entity.market.ActivityReviewerAssignment;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 活动审核责任当前视图与追加历史持久化边界。 */
@Mapper
public interface ActivityReviewerAssignmentMapper extends BaseMapper<ActivityReviewerAssignment> {

    ReviewerAssignmentRecord selectCurrentByMarket(@Param("marketId") Long marketId,
                                                    @Param("organizerId") Long organizerId);

    ReviewerAssignmentRecord selectByRefAndMarket(@Param("assignmentRef") String assignmentRef,
                                                   @Param("marketId") Long marketId,
                                                   @Param("organizerId") Long organizerId);

    ActivityReviewerAssignment selectCurrentEntityForUpdate(@Param("marketId") Long marketId,
                                                            @Param("organizerId") Long organizerId);

    int endCurrent(@Param("id") Long id,
                   @Param("expectedVersion") Long expectedVersion,
                   @Param("endedAt") LocalDateTime endedAt,
                   @Param("updatedAt") LocalDateTime updatedAt);
}
