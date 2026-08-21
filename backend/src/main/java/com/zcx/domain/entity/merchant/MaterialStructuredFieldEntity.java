package com.zcx.domain.entity.merchant;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("merchant_material_structured_field")
public class MaterialStructuredFieldEntity {
    @TableId(value = "structured_field_id", type = IdType.AUTO)
    private Long id;
    private Long merchantMaterialId;
    private String fieldCode;
    private String fieldValueSummary;
    private String fieldValueSha256;
    private String aiOriginalValueSummary;
    private Boolean manuallyConfirmed;
    private Long correctedByAccountId;
    private LocalDateTime correctedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
