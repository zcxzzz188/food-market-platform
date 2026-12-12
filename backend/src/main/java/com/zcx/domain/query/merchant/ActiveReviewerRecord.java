package com.zcx.domain.query.merchant;

import lombok.Data;

/** 当前有效的平台认证审核员投影。 */
@Data
public class ActiveReviewerRecord {

    private Long accountId;
    private String accountRef;
    private String loginIdentifier;
}
