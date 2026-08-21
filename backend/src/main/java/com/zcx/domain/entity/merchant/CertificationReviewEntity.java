package com.zcx.domain.entity.merchant;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("merchant_certification_review")
public class CertificationReviewEntity {
    @TableId(value = "certification_review_id", type = IdType.AUTO)
    private Long id;
    private String reviewRef;
    private Long subjectCertificationId;
    private Long qualificationCertificationId;
    private Long certificationVersion;
    private String conclusionCode;
    private String reasonSummary;
    private String correctionScope;
    private LocalDateTime rectificationDueAt;
    private LocalDateTime rectificationClosedAt;
    private Long reviewerAccountId;
    private LocalDateTime createdAt;
    private Long version;
}
