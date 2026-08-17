package com.zcx.domain.entity.audit;

import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;

/** 追加审计事实；不存在更新、删除或万能查询语义。 */
@Data
public class AuditLog {

    /** 数据库内部审计主键。 */
    @TableId("audit_log_id")
    private Long id;

    /** 对外审计引用。 */
    private String auditRef;

    /** 审计事件唯一键。 */
    private String eventKey;

    /** 事件来源：HUMAN、SYSTEM 或 AI。 */
    private String actorKindCode;

    /** 操作者账户；系统事件可为空。 */
    private Long actorAccountId;

    /** 操作时角色快照。 */
    private String actorRoleCode;

    /** 组织范围；平台事件为空。 */
    private Long organizerId;

    /** 活动范围；非活动事件为空。 */
    private Long marketId;

    /** 动作代码。 */
    private String actionCode;

    /** 目标类型代码。 */
    private String targetTypeCode;

    /** 目标外部引用；无目标安全事件可为空。 */
    private String targetRef;

    /** 结果代码。 */
    private String resultCode;

    /** 受控原因代码。 */
    private String reasonCode;

    /** 最小原因说明，不得写入秘密。 */
    private String reasonSummary;

    /** 请求关联标识。 */
    private String requestId;

    /** 幂等作用域。 */
    private String idempotencyScope;

    /** 幂等键 SHA-256 哈希。 */
    private String idempotencyKeyHash;

    /** 请求语义指纹。 */
    private String requestFingerprint;

    /** 幂等回放资源类型。 */
    private String resultResourceType;

    /** 幂等回放资源外部引用。 */
    private String resultResourceRef;

    /** 业务事件发生时间。 */
    private LocalDateTime occurredAt;

    /** 审计落库时间。 */
    private LocalDateTime createdAt;
}
