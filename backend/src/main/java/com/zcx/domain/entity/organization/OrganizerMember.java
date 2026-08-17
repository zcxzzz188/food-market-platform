package com.zcx.domain.entity.organization;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;

/** 账户在组织内的成员资格当前视图与撤回事实。 */
@Data
public class OrganizerMember {

    /** 数据库内部成员主键。 */
    @TableId("organizer_member_id")
    private Long id;

    /** 对外成员引用。 */
    private String memberRef;

    /** 所属组织内部主键。 */
    private Long organizerId;

    /** 成员账户内部主键。 */
    private Long accountId;

    /** 成员资格生效时间。 */
    private LocalDateTime effectiveAt;

    /** 可选失效时间。 */
    private LocalDateTime expiresAt;

    /** 撤回时间；撤回不删除历史行。 */
    private LocalDateTime revokedAt;

    /** 是否为当前成员关系。 */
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
