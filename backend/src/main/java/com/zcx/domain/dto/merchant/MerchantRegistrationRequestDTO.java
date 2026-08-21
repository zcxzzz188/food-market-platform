package com.zcx.domain.dto.merchant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class MerchantRegistrationRequestDTO {
    @NotBlank
    @Pattern(regexp = "FIXED_FOOD_MERCHANT|FOOD_STALL")
    private String merchantTypeCode;

    @NotBlank
    @Size(max = 500)
    private String identitySummary;

    @NotBlank
    @Size(max = 255)
    private String identityValue;
}
