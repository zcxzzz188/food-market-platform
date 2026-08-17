package com.zcx.mapper.audit;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.query.audit.AuditHistoryRecord;
import com.zcx.domain.entity.audit.AuditLog;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 追加审计事实和资源限定历史查询持久化边界。 */
@Mapper
public interface AuditLogMapper extends BaseMapper<AuditLog> {

    AuditLog selectRecentIdempotency(@Param("scope") String scope,
                                     @Param("keyHash") String keyHash,
                                     @Param("cutoff") LocalDateTime cutoff);

    List<AuditHistoryRecord> listHistory(@Param("targetType") String targetType,
                                         @Param("targetRef") String targetRef,
                                         @Param("organizerId") Long organizerId,
                                         @Param("marketId") Long marketId,
                                         @Param("from") LocalDateTime from,
                                         @Param("to") LocalDateTime to,
                                         @Param("action") String action,
                                         @Param("afterId") Long afterId,
                                         @Param("limit") int limit);
}
