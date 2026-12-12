package com.zcx.domain.dto.merchant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 平台管理员核验注册后的人工确认，不由商户自行完成。 */
public record RegistrationCompletionRequestDTO(
        @NotNull @PositiveOrZero Long expectedVersion,
        @NotBlank @Size(max = 1000) String reasonSummary) {
}
