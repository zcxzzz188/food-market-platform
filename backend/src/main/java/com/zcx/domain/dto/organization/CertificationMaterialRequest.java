package com.zcx.domain.dto.organization;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.Map;
import lombok.Data;

/** 认证材料元数据请求；objectRef 必须来自服务端对象登记。 */
@Data
public class CertificationMaterialRequest {

    @Pattern(regexp = "MAT-ORG-00[1-3]")
    private String materialCode;

    @Size(max = 256)
    private String objectRef;

    @Positive
    private Long materialVersion;

    @Size(max = 100)
    @JsonDeserialize(using = StructuredFactsJsonDeserializer.class)
    private Map<String, String> structuredFacts;
}
