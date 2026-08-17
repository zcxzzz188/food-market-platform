package com.zcx.security;

/** 已验证 Access JWT 的最小主体；角色和租户范围不从 Token 读取。 */
public record SecurityPrincipal(Long accountId, String accountRef, String familyRef) {
}
