package com.zcx.domain.entity.organization;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.IdType;
import java.time.LocalDateTime;
import lombok.Data;

/** 主办组织认证的一次不可覆盖案件记录。 */
@Data
public class OrganizerCertificationCase {

    @TableId(value = "case_id", type = IdType.AUTO)
    private Long id;
    private String caseRef;
    private String organizerRef;
    private String caseKind;
    private String caseStatus;
    private boolean currentProcess;
    private String submittedByAccountRef;
    private LocalDateTime submittedAt;
    private String decidedByAccountRef;
    private String decisionCode;
    private String decisionReason;
    private LocalDateTime decidedAt;
    private String sourceCaseRef;
    private Long version;
}
