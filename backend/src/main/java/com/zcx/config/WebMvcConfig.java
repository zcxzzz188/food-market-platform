package com.zcx.config;

import com.zcx.common.web.LegacyPaginationParameterInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** S0/S1 Web 合同扩展。 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final LegacyPaginationParameterInterceptor paginationParameterInterceptor;

    public WebMvcConfig(LegacyPaginationParameterInterceptor paginationParameterInterceptor) {
        this.paginationParameterInterceptor = paginationParameterInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(paginationParameterInterceptor).addPathPatterns("/api/v1/**");
    }
}
