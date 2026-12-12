package com.zcx.domain.entity.organization;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import java.time.LocalDateTime;
import lombok.Data;

/** 组织认证效力变化的追加领域历史。 */
@Data
public class OrganizerCertificationHistory {

    @TableId(value = "history_id", type = IdType.AUTO)
    private Long id;
    private String historyRef;
    private String organizerRef;
    private String caseRef;
    private String fromEffectStatus;
    private String toEffectStatus;
    private String reasonCode;
    private String reasonText;
    private String actorAccountRef;
    private LocalDateTime occurredAt;
    private Long version;
    private String auditRef;

    /** 仅用于按 Slice 0 游标规则分页，不是领域历史表字段。 */
    @TableField(exist = false)
    private Long auditId;
}
