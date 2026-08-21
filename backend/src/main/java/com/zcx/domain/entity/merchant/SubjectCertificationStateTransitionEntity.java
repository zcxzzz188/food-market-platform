package com.zcx.domain.entity.merchant;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("merchant_subject_certification_state_transition")
public class SubjectCertificationStateTransitionEntity {
    @TableId(value = "transition_id", type = IdType.AUTO)
    private Long id;
    private Long subjectCertificationId;
    private String stateDimensionCode;
    private String fromStateCode;
    private String toStateCode;
    private String reasonCode;
    private Long actorAccountId;
    private String requestId;
    private LocalDateTime occurredAt;
}
