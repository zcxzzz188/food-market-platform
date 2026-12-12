package com.zcx.config;

import com.zcx.common.web.LegacyPaginationParameterInterceptor;
import com.zcx.security.PasswordChangeRequiredInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** S0/S1 Web 合同扩展与首次登录强制改密门禁。 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final LegacyPaginationParameterInterceptor paginationParameterInterceptor;
    private final PasswordChangeRequiredInterceptor passwordChangeRequiredInterceptor;

    public WebMvcConfig(LegacyPaginationParameterInterceptor paginationParameterInterceptor,
                        PasswordChangeRequiredInterceptor passwordChangeRequiredInterceptor) {
        this.paginationParameterInterceptor = paginationParameterInterceptor;
        this.passwordChangeRequiredInterceptor = passwordChangeRequiredInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(paginationParameterInterceptor).addPathPatterns("/api/v1/**");
        registry.addInterceptor(passwordChangeRequiredInterceptor).addPathPatterns("/api/v1/**");
    }
}
