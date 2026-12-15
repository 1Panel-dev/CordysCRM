package cn.cordys.common.security.realm;

import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.security.VerifiedUserToken;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.system.service.UserLoginService;
import cn.cordys.security.SessionConstants;
import cn.cordys.security.SessionUser;
import cn.cordys.security.SessionUtils;
import cn.cordys.security.UserDTO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.shiro.SecurityUtils;
import org.apache.shiro.authc.AuthenticationException;
import org.apache.shiro.authc.AuthenticationInfo;
import org.apache.shiro.authc.AuthenticationToken;
import org.apache.shiro.authc.IncorrectCredentialsException;
import org.apache.shiro.authc.SimpleAuthenticationInfo;
import org.apache.shiro.authc.UnknownAccountException;
import org.apache.shiro.authc.UsernamePasswordToken;
import org.apache.shiro.authc.pam.UnsupportedTokenException;
import org.apache.shiro.authz.AuthorizationInfo;
import org.apache.shiro.realm.AuthorizingRealm;
import org.apache.shiro.session.Session;
import org.apache.shiro.subject.PrincipalCollection;
import org.springframework.context.annotation.Lazy;

/**
 * 自定义Realm 注入service 可能会导致在 service的aop 失效，例如@Transactional,
 * 解决方法：
 * <p>
 * 1. 这里改成注入mapper，这样mapper 中的事务失效<br/>
 * 2. 这里仍然注入service，在配置ShiroConfig 的时候不去set realm, 等到spring 初始化完成之后
 * set realm
 * </p>
 */
@Slf4j
public class LocalRealm extends AuthorizingRealm {
    @Resource
    @Lazy
    private UserLoginService userLoginService;

    @Override
    public String getName() {
        return "LOCAL";
    }

    /**
     * 角色认证
     */
    @Override
    protected AuthorizationInfo doGetAuthorizationInfo(PrincipalCollection principals) {
        return null;
    }

    /**
     * 登录认证
     */
    @Override
    protected AuthenticationInfo doGetAuthenticationInfo(AuthenticationToken authenticationToken)
            throws AuthenticationException {
        // 密码令牌始终校验密码，不允许会话状态切换成免密认证。
        if (authenticationToken instanceof UsernamePasswordToken token) {
            return loginLocalMode(token.getUsername(), String.valueOf(token.getPassword()));
        }
        if (!(authenticationToken instanceof VerifiedUserToken(String userId))) {
            throw new UnsupportedTokenException();
        }

        UserDTO user = getUserWithOutAuthenticate(userId);
        Session session = SecurityUtils.getSubject().getSession();
        SessionUser sessionUser = SessionUser.fromUser(user, (String) session.getId());
        sessionUser.setVerifiedWithoutPassword(true);
        session.setAttribute(SessionConstants.ATTR_USER, sessionUser);
        return new SimpleAuthenticationInfo(user.getId(), authenticationToken.getCredentials(), getName());
    }

    @Override
    public boolean supports(AuthenticationToken token) {
        return token instanceof UsernamePasswordToken || token instanceof VerifiedUserToken;
    }

    @Override
    public boolean isPermitted(PrincipalCollection principals, String permission) {
        return PermissionUtils.hasPermission(permission);
    }

    private UserDTO getUserWithOutAuthenticate(String userId) {
        UserDTO user = userLoginService.authenticateUser(userId);
        if (user == null) {
            log.info("The user does not exist: {}", userId);
            throw new UnknownAccountException(Translator.get("password_is_incorrect"));
        }
        return user;
    }

    private AuthenticationInfo loginLocalMode(String userId, String password) {
        UserDTO user = userLoginService.authenticateUser(userId);
        if (user == null) {
            log.warn("The user does not exist: {}", userId);
            throw new UnknownAccountException(Translator.get("password_is_incorrect"));
        }
        // 密码验证
        if (!userLoginService.checkUserPassword(user.getId(), password)) {
            throw new IncorrectCredentialsException(Translator.get("password_is_incorrect"));
        }
        if (UserLoginService.isDefaultPassword(user.getId(), user.getPhone(), password)) {
            user.setDefaultPwd(true);
        }
        SessionUser sessionUser = SessionUser.fromUser(user, SessionUtils.getSessionId());
        SessionUtils.putUser(sessionUser);
        return new SimpleAuthenticationInfo(userId, password, getName());
    }

}
