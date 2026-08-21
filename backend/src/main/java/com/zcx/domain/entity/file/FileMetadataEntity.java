package com.zcx.domain.entity.file;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("file_metadata")
public class FileMetadataEntity {
    @TableId(value = "file_metadata_id", type = IdType.AUTO)
    private Long id;
    private Long ownerAccountId;
    private String objectRef;
    private String objectKey;
    private String objectMime;
    private Long objectSizeBytes;
    private String objectSha256;
    private String lifecycleStatusCode;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
