package cn.cordys.config;

import cn.cordys.aspectj.constants.RequestSource;
import cn.cordys.aspectj.handler.OperationLogService;
import cn.cordys.common.context.OrganizationContextWebFilter;
import cn.cordys.security.SessionUser;
import cn.cordys.security.SessionUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.i18n.AcceptHeaderLocaleResolver;

import java.util.Locale;

/**
 * 组织上下文及请求语言配置。
 */
@Configuration
public class OrganizationContextConfig {

    /**
     * 注册 OrganizationContextWebFilter 过滤器
     */
    @Bean
    public FilterRegistrationBean<OrganizationContextWebFilter> tenantContextWebFilter() {
        FilterRegistrationBean<OrganizationContextWebFilter> registrationBean = new FilterRegistrationBean<>();
        registrationBean.setFilter(new OrganizationContextWebFilter());
        return registrationBean;
    }

    /**
     * MVC 在过滤器之后重新绑定语言。MCP 未指定具体语言时使用已认证用户的设置，
     * 避免通配符让操作日志采用服务器语言。
     */
    @Bean
    public LocaleResolver localeResolver() {
        return new AcceptHeaderLocaleResolver() {
            @Override
            public Locale resolveLocale(HttpServletRequest request) {
                String source = request.getHeader(OperationLogService.REQUEST_SOURCE_HEADER);
                String language = StringUtils.trimToNull(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
                if (!RequestSource.MCP.name().equalsIgnoreCase(source) || (language != null && !"*".equals(language))) {
                    return super.resolveLocale(request);
                }
                SessionUser user = SessionUtils.getUser();
                return OrganizationContextWebFilter.parseLocale(user == null ? null : user.getLanguage());
            }
        };
    }
}
