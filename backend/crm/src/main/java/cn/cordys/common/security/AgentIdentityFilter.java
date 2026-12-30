package cn.cordys.common.security;

import cn.cordys.common.context.OrganizationContextWebFilter;
import cn.cordys.security.SessionConstants;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.apache.shiro.SecurityUtils;
import org.apache.shiro.web.util.WebUtils;
import org.springframework.http.HttpHeaders;

import java.io.IOException;
import java.util.Collections;

/**
 * 为执行服务核对密钥所有者，不签发 Shiro 会话或业务权限。
 */
@RequiredArgsConstructor
public final class AgentIdentityFilter implements Filter {

    public static final String PATH = "/api/agent/identity";
    public static final String VERIFIED_USER = "cn.cordys.common.security.AgentIdentityFilter.verifiedUser";

    private final ApiKeyHandler apiKeys;

    /** 仅在本次过滤链内传递用户 ID，拒绝任何页面身份混入。 */
    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest http = WebUtils.toHttp(request);
        HttpServletResponse result = WebUtils.toHttp(response);
        result.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        http.removeAttribute(VERIFIED_USER);
        if (!isIdentityRequest(http)) {
            result.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        String userId = apiKeys.verify(http);
        if (StringUtils.isBlank(userId)) {
            result.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        apiKeys.recordUsage(http, userId);
        http.setAttribute(VERIFIED_USER, userId);
        try {
            chain.doFilter(http, result);
        } finally {
            http.removeAttribute(VERIFIED_USER);
        }
    }

    private static boolean isIdentityRequest(HttpServletRequest request) {
        return request.getDispatcherType() == DispatcherType.REQUEST && "GET".equals(request.getMethod())
                && (request.getContextPath() + PATH).equals(request.getRequestURI())
                && request.getHeader(HttpHeaders.AUTHORIZATION) == null
                && request.getHeader(SessionConstants.HEADER_TOKEN) == null
                && request.getHeader(HttpHeaders.COOKIE) == null
                && request.getSession(false) == null && !SecurityUtils.getSubject().isAuthenticated()
                && request.getHeader(ApiKeyHandler.ACCESS_KEY) != null
                && request.getHeader(ApiKeyHandler.SECRET_KEY) != null
                && Collections.list(request.getHeaders(OrganizationContextWebFilter.ORGANIZATION_ID_HEADER)).size() <= 1;
    }
}
