package com.zcx.domain.entity.market;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.IdType;
import java.time.LocalDateTime;
import lombok.Data;

/** 市集生命周期和申请窗口的追加历史。 */
@Data
public class MarketLifecycleHistory {

    @TableId(value = "history_id", type = IdType.AUTO)
    private Long id;
    private String historyRef;
    private String marketRef;
    private String transitionCode;
    private String fromLifecycleStatus;
    private String toLifecycleStatus;
    private String fromApplicationStatus;
    private String toApplicationStatus;
    private String reasonCode;
    private String reasonText;
    private String actorAccountRef;
    private LocalDateTime occurredAt;
    private Long version;
    private String auditRef;
}
