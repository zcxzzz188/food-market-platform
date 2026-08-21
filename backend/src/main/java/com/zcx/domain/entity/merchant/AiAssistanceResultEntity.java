package com.zcx.domain.entity.merchant;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("ai_assistance_result")
public class AiAssistanceResultEntity {
    @TableId(value = "ai_assistance_result_id", type = IdType.AUTO)
    private Long id;
    private Long aiProcessingTaskId;
    private String providerCode;
    private String candidateResultJson;
    private BigDecimal confidence;
    private String uncertaintySummary;
    private String conflictSummary;
    private String riskSummary;
    private String failureReason;
    @TableField("is_unverified")
    private Boolean unverified;
    @TableField("is_unofficial_simulation")
    private Boolean unofficialSimulation;
    private LocalDateTime generatedAt;
}
