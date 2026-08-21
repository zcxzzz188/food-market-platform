package com.zcx.domain.entity.file;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("merchant_certification_material_file_link")
public class CertificationMaterialFileLinkEntity {
    @TableId(value = "merchant_material_file_link_id", type = IdType.AUTO)
    private Long id;
    private Long merchantMaterialId;
    private Long fileMetadataId;
    private LocalDateTime createdAt;
    private Long version;
}
