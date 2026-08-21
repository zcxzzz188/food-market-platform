package com.zcx.domain.entity.merchant;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("merchant_subject_certification")
public class SubjectCertificationEntity {
    @TableId(value = "subject_certification_id", type = IdType.AUTO)
    private Long id;
    private String subjectCertRef;
    private Long merchantId;
    private Long certificationVersion;
    private Boolean currentMarker;
    private String currentEffectStatusCode;
    private String processKindCode;
    private String originProcessKindCode;
    private String processStatusCode;
    private String decisionCode;
    private String decisionReason;
    private Long decidedByAccountId;
    private LocalDateTime decidedAt;
    private String invalidationReasonCode;
    private LocalDateTime effectiveAt;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
