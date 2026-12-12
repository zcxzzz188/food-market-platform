package com.zcx.domain.query.merchant;

import lombok.Data;

/** 商户认证材料与关联私有文件投影。 */
@Data
public class MerchantMaterialFileRecord {

    private Long materialId;
    private String materialRef;
    private String materialCode;
    private Long materialVersion;
    private String applicabilityCode;
    private String fileRef;
    private String objectMime;
    private Long objectSizeBytes;
    private String objectSha256;
}
