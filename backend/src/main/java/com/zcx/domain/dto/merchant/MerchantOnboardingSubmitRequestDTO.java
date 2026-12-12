package com.zcx.domain.dto.merchant;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;

/** 商户一站式入驻与单项补正统一提交请求。 */
@Data
public class MerchantOnboardingSubmitRequestDTO {

    @Pattern(regexp = "FIXED_FOOD_MERCHANT|FOOD_STALL")
    private String merchantTypeCode;

    @Size(max = 500)
    private String identitySummary;

    @Size(max = 255)
    private String identityValue;

    private Boolean agencyProofRequired;

    @Size(max = 20)
    private List<@Valid CertificationMaterialRequestDTO> subjectMaterials;

    @Size(max = 20)
    private List<@Valid CertificationMaterialRequestDTO> qualificationMaterials;

    @Size(max = 1000)
    private String correctionNote;
}
