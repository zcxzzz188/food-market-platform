package com.zcx.security;

import com.zcx.common.exception.ApiExceptions;
import com.zcx.domain.entity.identity.UserAccount;
import com.zcx.mapper.identity.UserAccountMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 首次登录强制改密门禁：受控新建账号在未完成初始密码修改前，仅放行鉴权、公开读、当前上下文及本人改密接口。
 */
@Component
public class PasswordChangeRequiredInterceptor implements HandlerInterceptor {

    private final ObjectProvider<UserAccountMapper> userAccountMapperProvider;

    public PasswordChangeRequiredInterceptor(ObjectProvider<UserAccountMapper> userAccountMapperProvider) {
        this.userAccountMapperProvider = userAccountMapperProvider;
    }

    @Override
    public boolean preHandle(HttpServletRequest request,
                             HttpServletResponse response,
                             Object handler) {
        String path = request.getRequestURI();
        if (isAllowedDuringForcedPasswordChange(path)) {
            return true;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof SecurityPrincipal principal)) {
            return true;
        }
        UserAccountMapper mapper = userAccountMapperProvider.getIfAvailable();
        if (mapper == null) {
            return true;
        }
        UserAccount account = mapper.selectById(principal.accountId());
        if (account != null && account.isMustChangePassword()) {
            throw ApiExceptions.passwordChangeRequired();
        }
        return true;
    }

    static boolean isAllowedDuringForcedPasswordChange(String path) {
        if (path == null) {
            return false;
        }
        return path.startsWith("/api/v1/auth/")
                || path.startsWith("/api/v1/public/")
                || "/api/v1/me/context".equals(path)
                || "/api/v1/me/password".equals(path);
    }
}
