package com.zcx.mapper.audit;

import com.zcx.domain.entity.audit.AuditLog;
import com.zcx.domain.entity.audit.IdempotencyRecord;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface IdempotencyRecordMapper {
    int insertClaim(@Param("scope") String scope, @Param("keyHash") String keyHash,
                    @Param("fingerprint") String fingerprint, @Param("now") LocalDateTime now);
    IdempotencyRecord find(@Param("scope") String scope, @Param("keyHash") String keyHash);
    IdempotencyRecord share(@Param("scope") String scope, @Param("keyHash") String keyHash);
    IdempotencyRecord lock(@Param("scope") String scope, @Param("keyHash") String keyHash);
    int refresh(@Param("scope") String scope, @Param("keyHash") String keyHash,
                @Param("fingerprint") String fingerprint, @Param("now") LocalDateTime now);
    int complete(AuditLog audit);
    int discardIncomplete(@Param("scope") String scope, @Param("keyHash") String keyHash);
    int deleteExpired();
}
