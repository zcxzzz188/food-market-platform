package com.zcx.config;

import com.github.pagehelper.PageInterceptor;
import com.baomidou.mybatisplus.autoconfigure.ConfigurationCustomizer;
import java.util.Properties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 在现有 MyBatis-Plus 会话工厂中注册 PageHelper，不引入第二套 Starter。 */
@Configuration
public class MybatisPageHelperConfig {

    @Bean
    public ConfigurationCustomizer pageHelperCustomizer() {
        return configuration -> {
            PageInterceptor interceptor = new PageInterceptor();
            Properties properties = new Properties();
            properties.setProperty("helperDialect", "mysql");
            properties.setProperty("reasonable", "false");
            properties.setProperty("supportMethodsArguments", "false");
            interceptor.setProperties(properties);
            configuration.addInterceptor(interceptor);
        };
    }
}
