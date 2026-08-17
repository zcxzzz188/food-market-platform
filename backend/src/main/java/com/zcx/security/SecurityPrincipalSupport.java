package com.zcx.security;

import com.zcx.common.exception.ApiExceptions;

/** Controller 到应用服务的最小认证主体门禁。 */
public final class SecurityPrincipalSupport {

    private SecurityPrincipalSupport() {
    }

    public static SecurityPrincipal require(SecurityPrincipal principal) {
        if (principal == null) {
            throw ApiExceptions.unauthenticated();
        }
        return principal;
    }
}
