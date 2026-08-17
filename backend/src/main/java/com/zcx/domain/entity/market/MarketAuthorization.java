package com.zcx.domain.entity.market;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;

/** 组织成员在指定活动上的受控事项授权。 */
@Data
public class MarketAuthorization {

    /** 数据库内部授权主键。 */
    @TableId("market_authorization_id")
    private Long id;

    /** 对外授权引用。 */
    private String authorizationRef;

    /** 所属组织内部主键。 */
    private Long organizerId;

    /** 活动内部主键。 */
    private Long marketId;

    /** 被授权成员内部主键。 */
    private Long organizerMemberId;

    /** 受控事项范围代码。 */
    private String authorizationScopeCode;

    /** 授权生效时间。 */
    private LocalDateTime effectiveAt;

    /** 可选失效时间。 */
    private LocalDateTime expiresAt;

    /** 撤回时间。 */
    private LocalDateTime revokedAt;

    /** 是否为当前授权。 */
    @TableField("is_current")
    private boolean current;

    /** 乐观锁版本。 */
    private Long version;

    /** 授权人账户内部主键。 */
    private Long grantedByAccountId;

    /** 撤回人账户内部主键。 */
    private Long revokedByAccountId;

    /** 撤回原因。 */
    private String revocationReason;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最后更新时间。 */
    private LocalDateTime updatedAt;
}
