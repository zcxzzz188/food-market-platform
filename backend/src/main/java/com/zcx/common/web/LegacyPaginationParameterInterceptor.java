package com.zcx.common.web;

import com.zcx.common.exception.ApiExceptions;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/** 显式拒绝已废止的游标分页参数，避免静默忽略旧客户端输入。 */
@Component
public class LegacyPaginationParameterInterceptor implements HandlerInterceptor {

    private static final Set<String> LEGACY_PARAMETERS = Set.of("page[after]", "page[size]", "nextAfter");

    @Override
    public boolean preHandle(HttpServletRequest request,
                             HttpServletResponse response,
                             Object handler) {
        if (request.getParameterMap().keySet().stream().anyMatch(LEGACY_PARAMETERS::contains)) {
            throw ApiExceptions.invalidQuery("游标分页参数已废止，请使用 pageNum 和 pageSize。");
        }
        return true;
    }
}
