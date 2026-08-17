package com.zcx.common.web;

import com.zcx.common.ref.ExternalRefGenerator;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** 为响应和审计建立稳定的请求关联标识。 */
@Component
public class RequestIdFilter extends OncePerRequestFilter {

    private final ExternalRefGenerator externalRefGenerator;

    public RequestIdFilter(ExternalRefGenerator externalRefGenerator) {
        this.externalRefGenerator = externalRefGenerator;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String requestId = request.getHeader("X-Request-Id");
        if (requestId == null || requestId.isBlank() || requestId.length() > 128) {
            requestId = externalRefGenerator.generate("req");
        }
        RequestIdContext.set(requestId);
        response.setHeader("X-Request-Id", requestId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            RequestIdContext.clear();
        }
    }
}
