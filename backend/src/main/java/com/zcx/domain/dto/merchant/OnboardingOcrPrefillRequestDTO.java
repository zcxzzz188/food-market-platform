package com.zcx.domain.dto.merchant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/** 商户入驻向导证照 OCR 自动预填请求。 */
@Data
public class OnboardingOcrPrefillRequestDTO {

    @NotBlank
    @Pattern(regexp = "^obj_[0-9a-f]{32}$")
    private String fileRef;

    @NotBlank
    @Pattern(regexp = "BUSINESS_LICENSE|FOOD_BUSINESS_LICENSE|STALL_REGISTRATION_CARD")
    private String certificateType;
}
