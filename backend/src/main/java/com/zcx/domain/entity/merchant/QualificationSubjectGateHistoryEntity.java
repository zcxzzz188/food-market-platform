package com.zcx.domain.entity.merchant;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("merchant_qualification_subject_gate_history")
public class QualificationSubjectGateHistoryEntity {
    @TableId(value = "history_id", type = IdType.AUTO)
    private Long id;
    private Long qualificationCertificationId;
    @TableField("subject_certification_id")
    private Long subjectCertificationId;
    @TableField("subject_certification_version")
    private Long subjectCertificationVersion;
    private String gateBeforeCode;
    private String gateAfterCode;
    private String triggerCode;
    private String reasonCode;
    private Long actorAccountId;
    private String sourceCode;
    private LocalDateTime occurredAt;
    private String requestId;
    private Long certificationReviewId;
}
