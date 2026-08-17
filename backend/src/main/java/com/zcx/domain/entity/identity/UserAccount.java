package com.zcx.domain.entity.identity;

import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.ToString;

@Data
public class UserAccount {

    /** 数据库内部账户主键。 */
    @TableId("account_id")
    private Long id;

    /** 对外账户引用；由迁移或安全随机生成器产生，不暴露内部主键。 */
    private String accountRef;

    /** 登录标识。 */
    private String loginIdentifier;

    /** 密码哈希。 */
    @ToString.Exclude
    private String passwordHash;

    /** 账户状态代码。 */
    private String accountStatusCode;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最后更新时间。 */
    private LocalDateTime updatedAt;
}
