package com.zcx.domain.entity.organization;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.IdType;
import java.time.LocalDateTime;
import lombok.Data;

/** 认证材料版本元数据；不保存二进制或物理 URL。 */
@Data
public class OrganizerCertificationMaterial {

    @TableId(value = "material_id", type = IdType.AUTO)
    private Long id;
    private String materialRef;
    private String caseRef;
    private String materialCode;
    private Long materialVersion;
    private Long fileMetadataId;
    private String objectRef;
    private String objectSha256;
    private String objectMime;
    private Long objectSizeBytes;
    private String structuredFacts;
    private String submissionStatus;
    private String visibilityClass;
    private String submittedByAccountRef;
    private LocalDateTime submittedAt;
}
