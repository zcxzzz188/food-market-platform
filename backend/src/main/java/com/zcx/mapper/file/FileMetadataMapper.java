package com.zcx.mapper.file;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zcx.domain.entity.file.FileMetadataEntity;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface FileMetadataMapper extends BaseMapper<FileMetadataEntity> {

    @Select("SELECT file_metadata_id AS id, owner_account_id, object_ref, object_key, object_mime, object_size_bytes, object_sha256, lifecycle_status_code, created_at, updated_at, version FROM file_metadata WHERE object_ref = #{objectRef} AND lifecycle_status_code = 'BOUND'")
    FileMetadataEntity selectByObjectRef(@Param("objectRef") String objectRef);

    @Select("""
            SELECT file_metadata_id AS id, owner_account_id, object_ref, object_key, object_mime,
                   object_size_bytes, object_sha256, lifecycle_status_code, created_at, updated_at, version
            FROM file_metadata
            WHERE object_ref = #{objectRef}
              AND owner_account_id = #{ownerAccountId}
              AND lifecycle_status_code = 'ACCESSIBLE'
            LIMIT 1
            """)
    FileMetadataEntity selectOwnedAccessible(@Param("objectRef") String objectRef,
                                             @Param("ownerAccountId") Long ownerAccountId);

    @Update("""
            UPDATE file_metadata
            SET lifecycle_status_code = 'BOUND',
                updated_at = #{updatedAt},
                version = version + 1
            WHERE file_metadata_id = #{id}
              AND version = #{expectedVersion}
              AND lifecycle_status_code = 'ACCESSIBLE'
            """)
    int markBound(@Param("id") Long id,
                  @Param("expectedVersion") Long expectedVersion,
                  @Param("updatedAt") LocalDateTime updatedAt);
}
