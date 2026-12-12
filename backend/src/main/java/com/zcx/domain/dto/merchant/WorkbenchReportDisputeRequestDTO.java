package com.zcx.domain.dto.merchant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 审核员在联合审单中发现归属或类型争议时上报平台管理员治理请求。 */
@Data
public class WorkbenchReportDisputeRequestDTO {

    @NotNull
    private Long expectedVersion;

    @NotBlank
    @Pattern(regexp = "OWNERSHIP_DISPUTE|DUPLICATE_IDENTITY|MERCHANT_TYPE_MISMATCH")
    private String disputeKind;

    @NotBlank
    @Size(max = 1000)
    private String reasonSummary;
}
