package com.zcx.service.identity;

import com.zcx.domain.dto.identity.LoginRequest;
import com.zcx.domain.vo.identity.IdentityViews;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Slice 0 登录、Refresh 轮换和 Logout 会话边界。 */
public interface AuthenticationService {

    IdentityViews.AuthResponse login(LoginRequest request,
                                     HttpServletRequest httpRequest,
                                     HttpServletResponse httpResponse);

    IdentityViews.AuthResponse refresh(HttpServletRequest httpRequest,
                                       HttpServletResponse httpResponse);

    boolean logout(HttpServletRequest httpRequest,
                   HttpServletResponse httpResponse,
                   String idempotencyKey);
}
