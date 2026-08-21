package com.zcx.domain.entity.merchant;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("ai_task_input")
public class AiTaskInputEntity {
    @TableId(value = "ai_task_input_id", type = IdType.AUTO)
    private Long id;
    private Long aiProcessingTaskId;
    private Long merchantMaterialId;
    private String inputSummary;
    private String inputSha256;
    private LocalDateTime createdAt;
}
