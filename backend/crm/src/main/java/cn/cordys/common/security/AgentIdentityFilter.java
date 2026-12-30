package cn.cordys.common.security;

import cn.cordys.common.context.OrganizationContextWebFilter;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.security.SessionConstants;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.shiro.SecurityUtils;
import org.apache.shiro.web.util.WebUtils;
import org.springframework.http.HttpHeaders;

import java.io.IOException;
import java.util.Collections;

/**
 * 仅为执行服务核对 API 密钥所有者。保留扩展的验签、限额和计量，不签发 Shiro 会话或业务权限。
 */
public final class AgentIdentityFilter implements Filter {

    public static final String PATH = "/api/agent/identity";
    public static final String VERIFIED_USER = "cn.cordys.common.security.AgentIdentityFilter.verifiedUser";

    private static final String KEY_OWNER = "cn.cordys.xpack.crm.license.ExtLicenseService.apiKeyUserId";

    private final Filter preApiKey;

    public AgentIdentityFilter(Filter preApiKey) {
        this.preApiKey = preApiKey;
    }

    /**
     * 原始请求只允许一组密钥。扩展生成签名后再次验签，且必须与刚计量的用户一致。
     * 仅在本次过滤链内传递用户 ID，拒绝旧扩展缺失验证结果及任何页面身份混入。
     */
    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest http = WebUtils.toHttp(request);
        HttpServletResponse result = WebUtils.toHttp(response);
        result.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        http.removeAttribute(VERIFIED_USER);
        http.removeAttribute(KEY_OWNER);
        if (preApiKey == null || !isIdentityRequest(http)) {
            result.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }

        preApiKey.doFilter(http, result, (signed, target) -> {
            String[] credentials = ApiKeyHandler.parseCredentials(WebUtils.toHttp(signed));
            if (credentials == null || !http.getHeader("X-Access-Key").equals(credentials[0])) {
                result.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }
            String userId = CommonBeanFactory.verifyApiKey(credentials[0], credentials[1]);
            if (StringUtils.isBlank(userId) || !userId.equals(signed.getAttribute(KEY_OWNER))) {
                result.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }
            signed.setAttribute(VERIFIED_USER, userId);
            try {
                chain.doFilter(signed, target);
            } finally {
                signed.removeAttribute(VERIFIED_USER);
            }
        });
    }

    private static boolean isIdentityRequest(HttpServletRequest request) {
        return request.getDispatcherType() == DispatcherType.REQUEST && "GET".equals(request.getMethod())
                && (request.getContextPath() + PATH).equals(request.getRequestURI())
                && request.getHeader(HttpHeaders.AUTHORIZATION) == null
                && request.getHeader(SessionConstants.HEADER_TOKEN) == null
                && request.getHeader(HttpHeaders.COOKIE) == null
                && request.getSession(false) == null && !SecurityUtils.getSubject().isAuthenticated()
                && StringUtils.isNoneBlank(request.getHeader("X-Access-Key"), request.getHeader("X-Secret-Key"))
                && Collections.list(request.getHeaders("X-Access-Key")).size() == 1
                && Collections.list(request.getHeaders("X-Secret-Key")).size() == 1
                && Collections.list(request.getHeaders(OrganizationContextWebFilter.ORGANIZATION_ID_HEADER)).size() <= 1;
    }
}
