package com.zcx.domain.entity.identity;

import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;

@Data
public class AccountRole {

    @TableId("account_role_id")
    private Long id;

    /** 被授予角色的账户主键。 */
    private Long accountId;

    /** 被授予的角色主键。 */
    private Long roleId;

    /** 授予生效时间。 */
    private LocalDateTime effectiveAt;

    /** 撤销时间；为空表示尚未撤销。 */
    private LocalDateTime revokedAt;

    /** 历史记录创建时间。 */
    private LocalDateTime createdAt;
}
