package cn.cordys.common.security;

import cn.cordys.security.SessionUser;
import cn.cordys.security.SessionUtils;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.shiro.web.filter.authc.AuthenticationFilter;
import org.apache.shiro.web.util.WebUtils;

/**
 * @author jianxing
 */
public class AuthFilter extends AuthenticationFilter {

    @Override
    public boolean onPreHandle(ServletRequest request, ServletResponse response, Object mappedValue)
            throws Exception {
        if (getSubject(request, response).isAuthenticated()) {
            SessionUser user = SessionUtils.getUser();
            if (user != null && !user.canAccessBusiness()
                    && !isAllowedDuringPasswordChange(WebUtils.toHttp(request))) {
                WebUtils.toHttp(response).setStatus(HttpServletResponse.SC_FORBIDDEN);
                return false;
            }
        }
        return super.onPreHandle(request, response, mappedValue);
    }

    private boolean isAllowedDuringPasswordChange(HttpServletRequest request) {
        String path = WebUtils.getPathWithinApplication(request);
        String method = request.getMethod();
        // 登录壳页和语言初始化可用，改密接口仍经过会话和 CSRF 校验。
        return ("GET".equals(method) && ("/".equals(path) || "/language".equals(path)))
                || ("POST".equals(method) && "/personal/center/info/reset".equals(path));
    }

    /**
     * 重写 onAccessDenied 方法，避免认证失败返回 302 重定向
     * 没有认证返回 401 状态码
     */
    @Override
    protected boolean onAccessDenied(ServletRequest request, ServletResponse response) throws Exception {
        // 根路径 GET 提供前端入口；登录仅由 /login 和已验证的 SSO/API Key 入口处理。
        var httpRequest = WebUtils.toHttp(request);
        if ("GET".equals(httpRequest.getMethod()) && "/".equals(WebUtils.getPathWithinApplication(httpRequest))) {
            return true;
        }
        HttpServletResponse httpResponse = (HttpServletResponse) response;
        httpResponse.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        httpResponse.setContentType("application/json;charset=UTF-8");
        return false;
    }
}
