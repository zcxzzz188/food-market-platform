package com.zcx.domain.entity.merchant;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("merchant_registration_history")
public class MerchantRegistrationHistoryEntity {
    @TableId(value = "history_id", type = IdType.AUTO)
    private Long id;
    private Long merchantId;
    private String fromStatusCode;
    private String toStatusCode;
    private String eventReasonCode;
    private String reasonSummary;
    private Long actorAccountId;
    private String requestId;
    private String requestFingerprint;
    private LocalDateTime occurredAt;
}
