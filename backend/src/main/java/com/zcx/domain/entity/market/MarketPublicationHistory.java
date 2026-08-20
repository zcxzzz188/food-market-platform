package com.zcx.domain.entity.market;

import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;

/** 市集发布和撤回的追加历史。 */
@Data
public class MarketPublicationHistory {

    @TableId("history_ref")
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
