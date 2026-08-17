package com.zcx.domain.query.identity;

import java.time.LocalDateTime;
import lombok.Data;

/** 当前有效固定角色查询投影，用于登录和请求范围解析。 */
@Data
public class CurrentRoleRecord {

    private Long accountRoleId;
    private Long roleId;
    private String roleCode;
    private LocalDateTime effectiveAt;
    private LocalDateTime revokedAt;
}
