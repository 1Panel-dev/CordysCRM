package cn.cordys.crm.system.controller;

import cn.cordys.common.context.OrganizationContextWebFilter;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.request.LoginRequest;
import cn.cordys.common.security.AgentIdentityFilter;
import cn.cordys.common.security.ApiKeyFilter;
import cn.cordys.common.util.Translator;
import cn.cordys.common.util.rsa.RsaKey;
import cn.cordys.common.util.rsa.RsaUtils;
import cn.cordys.common.utils.IpUtils;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.system.dto.response.AgentIdentity;
import cn.cordys.crm.system.service.UserLoginService;
import cn.cordys.security.FileAccessTokenUtils;
import cn.cordys.security.SessionUser;
import cn.cordys.security.SessionUtils;
import cn.cordys.security.UserDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.Strings;
import org.apache.shiro.SecurityUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 登录控制器，负责处理用户登录、校验和退出操作。
 * <p>
 * 该控制器包含检查是否已登录、获取公钥、用户登录和退出登录功能。
 * </p>
 */
@RestController
@RequestMapping
@Tag(name = "登录")
public class LoginController {

    @Resource
    private UserLoginService userLoginService;

    /**
     * 检查用户是否已登录。
     *
     * @return 返回用户会话信息，未登录则返回 401 错误。
     */
    @GetMapping(value = "/is-login")
    @Operation(summary = "是否登录")
    public SessionUser isLogin(HttpServletRequest httpServletRequest,
            HttpServletResponse httpServletResponse) {
        SessionUser sessionUser = refreshSessionUser(httpServletRequest);
        if (sessionUser != null) {
            FileAccessTokenUtils.setAccessCookie(httpServletResponse, sessionUser.getSessionId(),
                    httpServletRequest.isSecure());
        }
        return sessionUser;
    }

    private SessionUser refreshSessionUser(HttpServletRequest request) {
        SessionUser user = SessionUtils.getUser();
        if (user != null) {
            String organizationId = OrganizationContext.getOrganizationId();
            // 在进入事务代理前判断设备，移动端仍在同一事务中核对配置及其明细。
            if (UserLoginService.isMobileRequest()) {
                userLoginService.checkMobileAuthConfig(organizationId);
            }
            if (ApiKeyFilter.isFreshLogin(request, user)
                    && organizationId != null && organizationId.equals(user.getLastOrganizationId())) {
                return user;
            }

            UserDTO userDTO = userLoginService.authenticateUser(user.getId());
            if (Boolean.TRUE.equals(user.getDefaultPwd()) && !Boolean.TRUE.equals(userDTO.getDefaultPwd())) {
                // 密码已修改，待改密会话必须重新认证。
                SecurityUtils.getSubject().logout();
                return null;
            }
            SessionUser sessionUser = SessionUser.fromUser(userDTO, SessionUtils.getSessionId());
            sessionUser.setVerifiedWithoutPassword(user.isVerifiedWithoutPassword());
            SessionUtils.putUser(sessionUser);
            return sessionUser;
        }
        return null;
    }

    /**
     * 获取当前登录用户信息(带拦截)
     *
     * @return 返回用户会话信息
     */
    @GetMapping(value = "/get-auth")
    @Operation(summary = "用户信息")
    public SessionUser getAutUser(HttpServletRequest request) {
        return refreshSessionUser(request);
    }

    /**
     * 仅供执行服务通过独立过滤链核对本次密钥身份，不对外发布为 MCP 工具。
     */
    @GetMapping(AgentIdentityFilter.PATH)
    @Operation(hidden = true)
    public AgentIdentity agentIdentity(@RequestAttribute(AgentIdentityFilter.VERIFIED_USER) String userId,
            HttpServletRequest request) {
        String organization = request.getHeader(OrganizationContextWebFilter.ORGANIZATION_ID_HEADER);
        return userLoginService.agentIdentity(userId, organization);
    }

    /**
     * 获取 RSA 公钥。
     *
     * @return 返回 RSA 公钥。
     * @throws Exception 可能抛出的异常。
     */
    @GetMapping(value = "/get-key")
    @Operation(summary = "获取公钥")
    public String getKey() throws Exception {
        RsaKey rsaKey = RsaUtils.getRsaKey();
        return rsaKey.getPublicKey();
    }

    /**
     * 用户登录。
     *
     * @param request 登录请求对象，包含用户名和密码。
     * @return 登录结果。
     * @throws GenericException 如果已登录且当前用户与请求用户名不同，抛出异常。
     */
    @PostMapping(value = "/login")
    @Operation(summary = "登录")
    public SessionUser login(@Validated @RequestBody LoginRequest request,
            HttpServletRequest httpServletRequest,
            HttpServletResponse httpServletResponse) {
        SessionUser sessionUser = SessionUtils.getUser();
        if (sessionUser != null) {
            // 如果当前用户已登录且用户名与请求用户名不匹配，抛出异常
            if (!Strings.CS.equals(sessionUser.getId(), request.getUsername())) {
                throw new GenericException(Translator.get("please_logout_current_user"));
            }
        }
        request.setLoginAddress(IpUtils.getClientIpAddress(httpServletRequest));
        SessionUser su = userLoginService.login(request);

        // 设置文件访问Cookie
        FileAccessTokenUtils.setAccessCookie(httpServletResponse, su.getSessionId(), httpServletRequest.isSecure());
        return su;
    }

    /**
     * 退出登录。
     *
     * @return 返回退出成功信息。
     */
    @GetMapping(value = "/logout")
    @Operation(summary = "退出登录")
    public String logout(HttpServletResponse httpServletResponse) {
        if (SessionUtils.getUser() == null) {
            return "logout success";
        }
        // 退出当前会话
        SecurityUtils.getSubject().logout();

        // 移除文件访问的Cookie
        FileAccessTokenUtils.deleteAccessCookie(httpServletResponse);
        return "logout success";
    }
}
