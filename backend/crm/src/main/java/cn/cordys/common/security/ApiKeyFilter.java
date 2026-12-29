package cn.cordys.common.security;

import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.security.SessionConstants;
import cn.cordys.security.SessionUser;
import cn.cordys.security.SessionUtils;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.shiro.SecurityUtils;
import org.apache.shiro.web.filter.authc.AnonymousFilter;
import org.apache.shiro.web.util.WebUtils;

/**
 * 自定义过滤器，用于处理 Web 应用中的 API 密钥认证。
 * 继承 AnonymousFilter 支持 API 密钥认证和常规会话认证。
 */
public class ApiKeyFilter extends AnonymousFilter {

    private static final String FRESH_LOGIN = ApiKeyFilter.class.getName() + ".freshLogin";

    /**
     * 仅识别本次 API 验签登录后由 Realm 加载的同一用户对象。已有会话的免密标记不能证明本次已加载权限。
     */
    public static boolean isFreshLogin(HttpServletRequest request, SessionUser user) {
        return user != null && user.isVerifiedWithoutPassword() && request.getAttribute(FRESH_LOGIN) == user;
    }

    /**
     * 在处理请求之前调用。该方法检查请求是否使用 API 密钥。
     * 如果没有 API 密钥且用户未认证，则允许请求通过。
     * 如果提供了 API 密钥，则使用该密钥尝试认证用户。
     *
     * @param request     Servlet 请求
     * @param response    Servlet 响应
     * @param mappedValue 过滤器链中的映射值
     * @return 如果请求应该继续处理返回 true，否则返回 false
     */
    @Override
    protected boolean onPreHandle(ServletRequest request, ServletResponse response, Object mappedValue) {
        request.removeAttribute(FRESH_LOGIN);
        String[] credentials = ApiKeyHandler.parseCredentials(WebUtils.toHttp(request));
        if (credentials == null || SecurityUtils.getSubject().isAuthenticated()) {
            return true;
        }

        // 即使前置过滤器已放行，也必须按密钥与签名重新确认所属用户。
        String userId = CommonBeanFactory.verifyApiKey(credentials[0], credentials[1]);
        if (StringUtils.isNotBlank(userId)) {
            SecurityUtils.getSubject().login(new VerifiedUserToken(userId));
            SessionUser user = SessionUtils.getUser();
            if (user != null && userId.equals(user.getId()) && SecurityUtils.getSubject().isAuthenticated()) {
                request.setAttribute(FRESH_LOGIN, user);
            }
        }

        // 如果仍未认证，设置响应头为无效状态
        if (!SecurityUtils.getSubject().isAuthenticated()) {
            ((HttpServletResponse) response).setHeader(SessionConstants.AUTHENTICATION_STATUS, "invalid");
        }

        return true;
    }

    /**
     * 在请求处理之后调用。此方法用于处理 API 密钥退出逻辑。
     * 如果是 API 密钥请求并且用户已认证，则注销当前用户。
     *
     * @param request  Servlet 请求
     * @param response Servlet 响应
     */
    @Override
    protected void postHandle(ServletRequest request, ServletResponse response) {
        request.removeAttribute(FRESH_LOGIN);
        HttpServletRequest httpRequest = WebUtils.toHttp(request);

        // 如果是 API 密钥请求且用户已认证，则注销用户
        if (ApiKeyHandler.isApiKeyCall(httpRequest) && SecurityUtils.getSubject().isAuthenticated()) {
            SecurityUtils.getSubject().logout();
        }
    }
}
