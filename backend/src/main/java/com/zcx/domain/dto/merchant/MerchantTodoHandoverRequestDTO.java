package com.zcx.domain.dto.merchant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 平台管理员将在途认证待办显式交接给指定有效审核员的请求参数。 */
@Data
public class MerchantTodoHandoverRequestDTO {

    @NotBlank(message = "目标审核员账号引用不能为空。")
    @Pattern(regexp = "^acct_[0-9a-f]{32}$", message = "目标审核员账号引用格式无效。")
    private String targetReviewerAccountRef;

    @NotBlank(message = "交接理由不能为空。")
    @Size(max = 500, message = "交接理由长度不能超过 500。")
    private String reasonSummary;
}
