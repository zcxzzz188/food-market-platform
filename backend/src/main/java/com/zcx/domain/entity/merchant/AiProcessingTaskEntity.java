package com.zcx.domain.entity.merchant;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("ai_processing_task")
public class AiProcessingTaskEntity {
    @TableId(value = "ai_processing_task_id", type = IdType.AUTO)
    private Long id;
    private String taskRef;
    private Long subjectCertificationId;
    private Long qualificationCertificationId;
    private Long certificationVersion;
    private String taskTypeCode;
    private String taskStatusCode;
    private Long createdByAccountId;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
    private String failureReason;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
