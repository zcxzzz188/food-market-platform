package com.zcx.domain.entity.market;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.IdType;
import java.time.LocalDateTime;
import lombok.Data;

/** 市集发布和撤回的追加历史。 */
@Data
public class MarketPublicationHistory {

    @TableId(value = "history_id", type = IdType.AUTO)
    private Long id;
    private String historyRef;
    private String marketRef;
    private String actionCode;
    private String fromPublicStatus;
    private String toPublicStatus;
    private String reasonCode;
    private String reasonText;
    private String actorAccountRef;
    private LocalDateTime occurredAt;
    private String auditRef;
}
