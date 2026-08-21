package com.zcx.domain.entity.merchant;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("merchant_certification_material")
public class CertificationMaterialEntity {
    @TableId(value = "merchant_material_id", type = IdType.AUTO)
    private Long id;
    private String materialRef;
    private Long subjectCertificationId;
    private Long qualificationCertificationId;
    private String materialCode;
    private Long materialVersion;
    private String applicabilityCode;
    private String materialStatusCode;
    private Long submittedByAccountId;
    private LocalDateTime submittedAt;
    private LocalDateTime manuallyConfirmedAt;
    private Long manuallyConfirmedByAccountId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
