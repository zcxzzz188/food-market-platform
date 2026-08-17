package com.zcx.domain.entity.identity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import java.time.LocalDateTime;
import lombok.Data;

@Data
public class BusinessRole {

    /** 数据库内部角色主键。 */
    @TableId("role_id")
    private Long id;

    /** 稳定业务角色代码。 */
    private String roleCode;

    /** 角色名称。 */
    private String roleName;

    /** 是否有效。 */
    @TableField("is_effective")
    private boolean effective;

    /** 创建时间。 */
    private LocalDateTime createdAt;

    /** 最后更新时间。 */
    private LocalDateTime updatedAt;
}
