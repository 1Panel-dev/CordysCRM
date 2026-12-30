package cn.cordys.common.security;

import cn.cordys.security.SessionConstants;
import cn.cordys.security.SessionUser;
import cn.cordys.security.SessionUtils;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.apache.shiro.SecurityUtils;
import org.apache.shiro.authc.AuthenticationException;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.web.util.WebUtils;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;

import static cn.cordys.aspectj.handler.OperationLogService.REQUEST_SOURCE_HEADER;

/**
 * 为当前请求建立 API 身份。页面请求继续使用会话认证与 CSRF 校验。
 */
@RequiredArgsConstructor
public class ApiKeyFilter implements Filter {
    private static final String FRESH_LOGIN = ApiKeyFilter.class.getName() + ".freshLogin";
    private static final String VERIFIED_OWNER = ApiKeyFilter.class.getName() + ".verifiedOwner";

    private final ApiKeyHandler apiKeys;

    /** 仅复用本请求经 Realm 加载且未被替换的用户。 */
    public static boolean isFreshLogin(HttpServletRequest request, SessionUser user) {
        return user != null && user.isVerifiedWithoutPassword() && request.getAttribute(FRESH_LOGIN) == user;
    }

    static boolean isVerified(HttpServletRequest request) {
        return request.getAttribute(VERIFIED_OWNER) instanceof String owner && owner.equals(SessionUtils.getUserId());
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest http = WebUtils.toHttp(request);
        http.removeAttribute(FRESH_LOGIN);
        http.removeAttribute(VERIFIED_OWNER);
        if (!ApiKeyHandler.hasCredentials(http)) {
            chain.doFilter(request, response);
            return;
        }

        String userId = apiKeys.verify(http);
        Subject subject = SecurityUtils.getSubject();
        boolean existingSession = subject.isAuthenticated();
        if (StringUtils.isBlank(userId) || (existingSession && !userId.equals(SessionUtils.getUserId()))) {
            reject(WebUtils.toHttp(response));
            return;
        }

        try {
            if (!existingSession) {
                try {
                    subject.login(new VerifiedUserToken(userId));
                } catch (AuthenticationException ex) {
                    reject(WebUtils.toHttp(response));
                    return;
                }
                SessionUser user = SessionUtils.getUser();
                if (!subject.isAuthenticated() || user == null || !userId.equals(user.getId())) {
                    reject(WebUtils.toHttp(response));
                    return;
                }
                http.setAttribute(FRESH_LOGIN, user);
            }
            http.setAttribute(VERIFIED_OWNER, userId);
            apiKeys.recordUsage(http, userId);
            chain.doFilter(withSource(http), response);
        } finally {
            http.removeAttribute(FRESH_LOGIN);
            http.removeAttribute(VERIFIED_OWNER);
            // 只销毁本次 API 登录创建的身份，不能注销原有页面会话。
            if (!existingSession && subject.isAuthenticated()) {
                subject.logout();
            }
        }
    }

    private static void reject(HttpServletResponse response) {
        response.setHeader(SessionConstants.AUTHENTICATION_STATUS, SessionConstants.AUTHENTICATION_INVALID);
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    }

    /** 业务日志和用量统计使用同一来源。仅覆盖来源头，不合成或转发额外的凭据。 */
    private static HttpServletRequest withSource(HttpServletRequest request) {
        String source = ApiKeyHandler.source(request);
        if (source.equals(request.getHeader(REQUEST_SOURCE_HEADER))) {
            return request;
        }
        return new HttpServletRequestWrapper(request) {
            @Override
            public String getHeader(String name) {
                return REQUEST_SOURCE_HEADER.equalsIgnoreCase(name) ? source : super.getHeader(name);
            }

            @Override
            public Enumeration<String> getHeaders(String name) {
                return REQUEST_SOURCE_HEADER.equalsIgnoreCase(name)
                        ? Collections.enumeration(Collections.singleton(source)) : super.getHeaders(name);
            }

            @Override
            public Enumeration<String> getHeaderNames() {
                var names = new LinkedHashSet<>(Collections.list(super.getHeaderNames()));
                names.removeIf(REQUEST_SOURCE_HEADER::equalsIgnoreCase);
                names.add(REQUEST_SOURCE_HEADER);
                return Collections.enumeration(names);
            }
        };
    }
}
