package com.zcx.domain.entity.merchant;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("merchant")
public class MerchantEntity {
    @TableId(value = "merchant_id", type = IdType.AUTO)
    private Long id;
    private String merchantRef;
    private Long accountId;
    private String merchantTypeCode;
    private String registrationIdentitySummary;
    private String registrationIdentityFingerprint;
    private String registrationStatusCode;
    private LocalDateTime registrationCompletedAt;
    private String disputeReasonCode;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
}
