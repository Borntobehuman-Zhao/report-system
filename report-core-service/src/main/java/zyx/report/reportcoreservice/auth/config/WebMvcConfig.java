package zyx.report.reportcoreservice.auth.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import zyx.report.reportcoreservice.auth.interceptor.AuthInterceptor;

/**
 * MVC 拦截器注册：默认所有接口都要登录，仅放行登录接口与内部 Feign 接口。
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
            .addPathPatterns("/**")
            .excludePathPatterns(
                "/auth/login",   // 登录接口本身不需要 token
                "/internal/**",  // file-service 通过 Feign 调用的内部接口，走内网，不经过用户登录
                "/error",
                "/actuator/**"
            );
    }
}
