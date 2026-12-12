package com.zcx.domain.query.merchant;

import java.time.LocalDateTime;
import lombok.Data;

/** 商户列表分页查询投影。 */
@Data
public class MerchantSummaryRecord {

    private Long id;
    private String merchantRef;
    private String merchantTypeCode;
    private String registrationIdentitySummary;
    private String registrationStatusCode;
    private Long registrationVersion;
    private LocalDateTime registrationCompletedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String subjectSubmissionRef;
    private String subjectEffectStatusCode;
    private String subjectProcessStatusCode;
    private Long subjectVersion;
    private String qualificationSubmissionRef;
    private String qualificationEffectStatusCode;
    private String qualificationProcessStatusCode;
    private Long qualificationVersion;
    private String assignedReviewerRef;
    private String assignedReviewerLogin;
}
