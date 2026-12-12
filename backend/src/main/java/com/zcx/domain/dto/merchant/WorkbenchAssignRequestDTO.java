package com.zcx.domain.dto.merchant;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 审单台任务认领或转派请求。 */
@Data
public class WorkbenchAssignRequestDTO {

    @Pattern(regexp = "^acct_[0-9a-f]{32}$")
    private String targetReviewerAccountRef;

    @Size(max = 500)
    private String reasonSummary;
}
