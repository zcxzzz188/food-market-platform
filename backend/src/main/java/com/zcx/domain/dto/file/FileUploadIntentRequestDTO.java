package com.zcx.domain.dto.file;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/** 商户认证文件上传意图；对象内容必须在 complete 阶段由私有存储重新核验。 */
@Data
public class FileUploadIntentRequestDTO {

    @NotBlank
    private String businessPurposeCode;

    @NotBlank
    @Pattern(regexp = "application/pdf|image/jpeg|image/png")
    private String objectMime;

    @NotNull
    @Min(1)
    @Max(10 * 1024 * 1024)
    private Long objectSizeBytes;

    @NotBlank
    @Pattern(regexp = "[0-9a-f]{64}")
    private String objectSha256;
}
