package cn.cordys.common.security;

import cn.cordys.common.response.handler.RestControllerExceptionHandler;
import cn.cordys.common.security.realm.LocalRealm;
import cn.cordys.common.util.CodingUtils;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.Translator;
import cn.cordys.common.util.rsa.RsaUtils;
import cn.cordys.config.ShiroConfig;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.system.controller.LoginController;
import cn.cordys.crm.system.controller.PersonalCenterController;
import cn.cordys.crm.system.domain.User;
import cn.cordys.crm.system.domain.UserKey;
import cn.cordys.crm.system.mapper.ExtUserMapper;
import cn.cordys.crm.system.service.ApiKeyUsageService;
import cn.cordys.crm.system.service.PersonalCenterService;
import cn.cordys.crm.system.service.UserKeyService;
import cn.cordys.crm.system.service.UserLoginService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionConstants;
import cn.cordys.security.SessionUser;
import cn.cordys.security.UserDTO;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.shiro.authc.AuthenticationException;
import org.apache.shiro.authc.AuthenticationToken;
import org.apache.shiro.authc.IncorrectCredentialsException;
import org.apache.shiro.authc.UsernamePasswordToken;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.apache.shiro.web.mgt.DefaultWebSecurityManager;
import org.apache.shiro.web.session.mgt.ServletContainerSessionManager;
import org.apache.shiro.web.subject.WebSubject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.core.env.Environment;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 使用真实 Shiro 过滤链、Realm 和密钥校验，仅模拟用户存储和用量统计。 */
class AuthenticationSecurityTest {
    private static final String ACCESS_KEY = "synthetic-key";
    private static final String SECRET_KEY = CodingUtils.generateSecretKey();
    private UserKeyService keys;
    private ApiKeyUsageService usage;
    private UserLoginService users;
    private PersonalCenterService personalCenterService;
    private DefaultWebSecurityManager manager;
    private MockMvc mvc;
    private MockedStatic<CommonBeanFactory> beans;
    private MockedStatic<Translator> translator;
    private String previousSecret;

    @BeforeEach
    void setUp() throws Exception {
        previousSecret = SessionUser.secret;
        SessionUser.secret = "synthetic-secret";
        beans = mockStatic(CommonBeanFactory.class);
        beans.when(() -> CommonBeanFactory.getBean(Environment.class)).thenReturn(new MockEnvironment());
        keys = mock(UserKeyService.class);
        usage = mock(ApiKeyUsageService.class);
        translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0));
        users = mock(UserLoginService.class);
        personalCenterService = new PersonalCenterService();
        UserDTO admin = new UserDTO();
        admin.setId("admin");
        admin.setName("Synthetic administrator");
        when(users.authenticateUser("admin")).thenReturn(admin);
        doCallRealMethod().when(users).login(any());

        LocalRealm realm = new LocalRealm();
        ReflectionTestUtils.setField(realm, "userLoginService", users);
        ShiroConfig config = new ShiroConfig();
        manager = config.securityManager(new ServletContainerSessionManager(),
                config.memoryConstrainedCacheManager(), realm);
        mvc = createMvc();
    }

    private MockMvc createMvc() throws Exception {
        ShiroConfig config = new ShiroConfig();
        Filter shiro = (Filter) config.shiroFilterFactoryBean(manager, new ApiKeyHandler(keys, usage)).getObject();
        LoginController controller = new LoginController();
        ReflectionTestUtils.setField(controller, "userLoginService", users);
        PersonalCenterController personalCenter = new PersonalCenterController();
        ReflectionTestUtils.setField(personalCenter, "personalCenterService", personalCenterService);
        return MockMvcBuilders.standaloneSetup(controller, personalCenter, new TestEndpoints())
                .setControllerAdvice(new RestControllerExceptionHandler()).addFilters(shiro).build();
    }

    @AfterEach
    void tearDown() {
        SessionUser.secret = previousSecret;
        ThreadContext.remove();
        manager.destroy();
        translator.close();
        beans.close();
    }

    @Test
    void anonymousRootSubmissionDoesNotCreateAnAuthenticatedSession() throws Exception {
        MockHttpSession session = new MockHttpSession();
        MvcResult result = mvc.perform(post("/").session(session)
                .param("username", "admin").param("password", "synthetic-wrong-password")).andReturn();

        // 即使客户端复用失败请求的会话，也不能获取管理员身份或受保护资源。
        mvc.perform(get("/is-login").session(session)).andExpect(content().string(""));
        mvc.perform(get("/department/tree").session(session)).andExpect(status().isUnauthorized());
        assertNull(session.getAttribute(SessionConstants.ATTR_USER));
        assertEquals(401, result.getResponse().getStatus());
        assertNull(result.getResponse().getRedirectedUrl());
        verify(users, never()).authenticateUser(anyString());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "LOCAL", "QR_CODE", "WECOM_OAUTH2" })
    void passwordTokensAlwaysRequireThePasswordRegardlessOfSessionMarker(String marker) {
        Subject subject = bindSubject();
        if (marker != null) {
            subject.getSession().setAttribute("authenticate", marker);
        }

        assertThrows(IncorrectCredentialsException.class,
                () -> subject.login(new UsernamePasswordToken("admin", "synthetic-wrong-password")));
        assertFalse(subject.isAuthenticated());
        assertNull(subject.getSession().getAttribute(SessionConstants.ATTR_USER));
        verify(users).checkUserPassword("admin", "synthetic-wrong-password");
    }

    @Test
    void correctPasswordStillAuthenticatesWithoutASessionMarker() {
        when(users.checkUserPassword("admin", "synthetic-correct-password")).thenReturn(true);
        Subject subject = bindSubject();

        subject.login(new UsernamePasswordToken("admin", "synthetic-correct-password"));

        assertTrue(subject.isAuthenticated());
        assertEquals("admin", subject.getPrincipal());
    }

    @Test
    void sessionWithDefaultPasswordCanChangePasswordButCannotAccessBusinessEndpoints() throws Exception {
        String initialPassword = "034789";
        String newPassword = "synthetic-new-password";
        UserDTO employee = new UserDTO();
        employee.setId("synthetic-employee");
        employee.setPhone("18800034789");
        employee.setLastOrganizationId("test-organization");
        employee.setOrganizationIds(Set.of(employee.getLastOrganizationId()));
        when(users.authenticateUser(employee.getId())).thenReturn(employee);
        when(users.checkUserPassword(employee.getId(), initialPassword)).thenReturn(true);
        BaseMapper<User> userMapper = mock();
        ExtUserMapper passwordMapper = mock(ExtUserMapper.class);
        User storedUser = new User();
        storedUser.setId(employee.getId());
        storedUser.setPhone(employee.getPhone());
        when(userMapper.selectByPrimaryKey(employee.getId())).thenReturn(storedUser);
        when(passwordMapper.updateUserPassword(CodingUtils.md5(newPassword), employee.getId(),
                CodingUtils.md5(initialPassword))).thenAnswer(invocation -> {
                    employee.setDefaultPwd(false);
                    return 1;
                });
        ReflectionTestUtils.setField(personalCenterService, "userBaseMapper", userMapper);
        ReflectionTestUtils.setField(personalCenterService, "extUserMapper", passwordMapper);

        MockHttpSession session = createSession(new UsernamePasswordToken(employee.getId(), initialPassword));
        mvc.perform(get("/is-login").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultPwd").value(true));
        SessionUser user = (SessionUser) session.getAttribute(SessionConstants.ATTR_USER);

        mvc.perform(get("/department/tree").session(session).header(SessionConstants.CSRF_TOKEN, user.getCsrfToken()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/personal/center/info/reset").session(session)
                .header(SessionConstants.CSRF_TOKEN, user.getCsrfToken()).contentType("application/json").content("""
                        {"originPassword":"%s","password":"%s"}
                        """.formatted(initialPassword, initialPassword)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("password_cannot_be_default"));
        mvc.perform(post("/personal/center/info/reset").session(session)
                .header(SessionConstants.CSRF_TOKEN, user.getCsrfToken()).contentType("application/json").content("""
                        {"originPassword":"%s","password":"%s"}
                        """.formatted(initialPassword, newPassword))).andExpect(status().isOk());
        assertTrue(session.isInvalid());

        when(users.checkUserPassword(employee.getId(), newPassword)).thenReturn(true);
        MockHttpSession refreshed = createSession(new UsernamePasswordToken(employee.getId(), newPassword));
        SessionUser refreshedUser = (SessionUser) refreshed.getAttribute(SessionConstants.ATTR_USER);
        mvc.perform(get("/department/tree").session(refreshed)
                .header(SessionConstants.CSRF_TOKEN, refreshedUser.getCsrfToken()))
                .andExpect(status().isOk()).andExpect(content().string(employee.getId()));
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void successfulLoginBindsUserAndCsrfTokenToTheRotatedSession(boolean verified) {
        when(users.checkUserPassword("admin", "synthetic-correct-password")).thenReturn(true);
        Subject subject = bindSubject();
        String previousSessionId = subject.getSession().getId().toString();

        subject.login(verified ? new VerifiedUserToken("admin")
                : new UsernamePasswordToken("admin", "synthetic-correct-password"));

        SessionUser user = (SessionUser) subject.getSession().getAttribute(SessionConstants.ATTR_USER);
        String currentSessionId = subject.getSession().getId().toString();
        assertNotEquals(previousSessionId, currentSessionId);
        assertEquals(currentSessionId, user.getSessionId());
        String csrfPayload = CodingUtils.decryptToken(user.getCsrfToken(), SessionUser.secret);
        assertEquals(currentSessionId, csrfPayload.split("\\|")[2]);
    }

    @Test
    void legacySessionRefreshesTokensWithoutChangingItsSessionId() throws Exception {
        MockHttpSession session = createLegacySession();
        String sessionId = session.getId();
        SessionUser legacyUser = (SessionUser) session.getAttribute(SessionConstants.ATTR_USER);
        legacyUser.setDefaultPasswordChecked(false);

        mvc.perform(get("/language").session(session))
                .andExpect(status().isOk()).andExpect(content().string("admin"));
        mvc.perform(get("/department/tree").session(session)
                .header(SessionConstants.CSRF_TOKEN, legacyUser.getCsrfToken()))
                .andExpect(status().isForbidden());

        MvcResult result = mvc.perform(get("/is-login").session(session))
                .andExpect(status().isOk()).andReturn();

        assertFalse(session.isInvalid());
        assertEquals(sessionId, session.getId());
        SessionUser refreshed = (SessionUser) session.getAttribute(SessionConstants.ATTR_USER);
        assertEquals(sessionId, refreshed.getSessionId());
        assertTrue(refreshed.getCsrfToken().startsWith(CodingUtils.TOKEN_PREFIX));
        assertEquals("CSRF|admin|" + sessionId, CodingUtils.decryptToken(refreshed.getCsrfToken(), SessionUser.secret));
        assertNotNull(result.getResponse().getCookie("F_A_TOKEN"));
        assertEquals("F_A|" + sessionId,
                CodingUtils.decryptToken(result.getResponse().getCookie("F_A_TOKEN").getValue(), SessionUser.secret));
        mvc.perform(get("/department/tree").session(session)
                .header(SessionConstants.CSRF_TOKEN, refreshed.getCsrfToken()))
                .andExpect(status().isOk()).andExpect(content().string("admin"));
        verify(users).authenticateUser("admin");
    }

    @Test
    void loggingOutALegacySessionPreventsFurtherAccessOrTokenRefresh() throws Exception {
        MockHttpSession session = createLegacySession();

        mvc.perform(get("/logout").session(session))
                .andExpect(status().isOk()).andExpect(content().string("logout success"));

        assertTrue(session.isInvalid());
        mvc.perform(get("/language").session(session)).andExpect(status().isUnauthorized());
        mvc.perform(get("/is-login").session(session)).andExpect(content().string(""));
        verify(users, never()).authenticateUser(anyString());
    }

    @Test
    void loginEndpointRejectsWrongPasswordEvenWithAnExternalAuthenticationField() throws Exception {
        String key = RsaUtils.getRsaKey().getPublicKey();
        String username = RsaUtils.publicEncrypt("admin", key);
        String password = RsaUtils.publicEncrypt("synthetic-wrong-password", key);
        MockHttpSession session = new MockHttpSession();

        mvc.perform(post("/login").session(session).contentType("application/json").content("""
                {"username":"%s","password":"%s","platform":"web","authenticate":"QR_CODE"}
                """.formatted(username, password))).andExpect(status().isUnauthorized());
        assertNull(session.getAttribute(SessionConstants.ATTR_USER));
        verify(users).checkUserPassword("admin", "synthetic-wrong-password");
    }

    @Test
    void rootPageStillLoadsWithoutAuthentication() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(content().string("synthetic front page"));
        verifyNoInteractions(users);
    }

    @Test
    void unknownAndCaseVariantRoutesStillRequireAuthentication() throws Exception {
        for (String path : new String[] { "/not-configured", "/LOGIN", "/BASE-DISPLAY/admin" }) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(users);
    }

    @Test
    void documentationIsPublicWithoutGrantingAnIdentity() throws Exception {
        MockHttpSession session = new MockHttpSession();

        for (String path : new String[] { "/swagger-ui.html", "/swagger-ui/index.html", "/swagger-ui/swagger-ui.css",
                "/v3/api-docs", "/v3/api-docs/swagger-config", "/v3/api-docs/account", "/v3/api-docs.yaml" }) {
            mvc.perform(get(path).session(session))
                    .andExpect(status().isOk()).andExpect(content().string("synthetic API documentation"));
        }
        mvc.perform(get("/v3/api-docs").session(session).header("X-MCP", String.valueOf(System.currentTimeMillis())))
                .andExpect(status().isOk()).andExpect(content().string("synthetic API documentation"));
        mvc.perform(get("/is-login").session(session)).andExpect(content().string(""));
        mvc.perform(get("/department/tree").session(session)).andExpect(status().isUnauthorized());
        mvc.perform(get("/v3/api-docs-forged").session(session)).andExpect(status().isUnauthorized());
        mvc.perform(get("/swagger-ui-forged/index").session(session)).andExpect(status().isUnauthorized());
        assertNull(session.getAttribute(SessionConstants.ATTR_USER));
        verifyNoInteractions(users);
    }

    @Test
    void verifiedApiKeyWorksEvenAfterAFailedLocalLoginAndDoesNotPersistTheSession() throws Exception {
        when(keys.getUserKey(ACCESS_KEY)).thenReturn(activeKey("admin"));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("authenticate", "LOCAL");

        mvc.perform(get("/language").session(session).header("Authorization", signature(System.currentTimeMillis())))
                .andExpect(status().isOk()).andExpect(content().string("admin"));

        verify(users).authenticateUser("admin");
        verify(users, never()).checkUserPassword(anyString(), anyString());
        verify(keys).getUserKey(ACCESS_KEY);
        verify(usage).record("admin", "API");
        assertTrue(session.isInvalid());
    }

    @Test
    void agentIdentityChecksLiveMembershipAndRevocationWithoutSessionOrPermissions() throws Exception {
        when(keys.getUserKey(ACCESS_KEY)).thenReturn(activeKey("employee"), activeKey("employee"), null);
        ExtUserMapper accounts = installIdentityChain();
        when(accounts.selectAgentMemberships("employee", false)).thenReturn(
                List.of(new ExtUserMapper.AgentMembership("employee", "org", "org")),
                List.of(new ExtUserMapper.AgentMembership("employee", null, "next")));

        for (String org : List.of("org", "next")) {
            var result = mvc.perform(identityRequest())
                    .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.id").value("employee")).andExpect(jsonPath("$.organizationIds[0]").value(org))
                    .andExpect(jsonPath("$.sessionId").doesNotExist()).andExpect(jsonPath("$.csrfToken").doesNotExist())
                    .andExpect(jsonPath("$.permissionIds").doesNotExist()).andReturn();
            assertNull(result.getRequest().getSession(false));
            assertNull(result.getRequest().getAttribute(AgentIdentityFilter.VERIFIED_USER));
        }
        verify(users, never()).checkMobileAuthConfig(any());
        mvc.perform(identityRequest()).andExpect(status().isUnauthorized());
        verify(accounts, times(2)).selectAgentMemberships("employee", false);
        verify(keys, times(3)).getUserKey(ACCESS_KEY);
        verify(users, never()).authenticateUser(anyString());
    }

    @Test
    void agentIdentityRejectsMissingUsersDisabledMembershipAndUnrelatedOrganizations() throws Exception {
        when(keys.getUserKey(ACCESS_KEY)).thenReturn(activeKey("employee"));
        ExtUserMapper accounts = installIdentityChain();
        when(accounts.selectAgentMemberships("employee", false))
                .thenReturn(List.of())
                .thenReturn(List.of(new ExtUserMapper.AgentMembership("Employee", "org", "org")))
                .thenReturn(List.of(new ExtUserMapper.AgentMembership("employee", "disabled", "org")))
                .thenReturn(List.of(new ExtUserMapper.AgentMembership("employee", "org", "org")));
        for (int index = 0; index < 3; index++) {
            mvc.perform(identityRequest()).andExpect(status().isUnauthorized());
        }
        mvc.perform(identityRequest().header("Organization-Id", "other").header("User-Agent", "iPhone"))
                .andExpect(status().isForbidden());
        verify(users, never()).checkMobileAuthConfig(anyString());
    }

    @Test
    void agentIdentityKeepsAllExistingAdministratorOrganizationsButRejectsUnknownSelection() throws Exception {
        when(keys.getUserKey(ACCESS_KEY)).thenReturn(activeKey("admin"));
        ExtUserMapper accounts = installIdentityChain();
        when(accounts.selectAgentMemberships("admin", true)).thenReturn(List.of(
                new ExtUserMapper.AgentMembership("admin", "previous", "org"),
                new ExtUserMapper.AgentMembership("admin", "previous", "second")));
        mvc.perform(identityRequest().header("Organization-Id", "second").header("User-Agent", "iPhone"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organizationIds.length()").value(2));
        verify(users).checkMobileAuthConfig("second");
        mvc.perform(identityRequest().header("Organization-Id", "other")).andExpect(status().isForbidden());
    }

    @Test
    void agentIdentityCannotReplaceBusinessAuthenticationOrMixAnExistingSession() throws Exception {
        var session = createSession(new VerifiedUserToken("admin"));
        clearInvocations(users);
        when(keys.getUserKey(ACCESS_KEY)).thenReturn(activeKey("employee"));
        installIdentityChain();
        mvc.perform(identityRequest().session(session)).andExpect(status().isUnauthorized());
        assertEquals("admin", ((SessionUser) session.getAttribute(SessionConstants.ATTR_USER)).getId());
        mvc.perform(identityRequest().header("Authorization", "key:signature")).andExpect(status().isUnauthorized());
        mvc.perform(identityRequest().header("X-Access-Key", "other")).andExpect(status().isUnauthorized());
        mvc.perform(identityRequest().header(SessionConstants.HEADER_TOKEN, "session"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(AgentIdentityFilter.PATH).header("X-Access-Key", "key")).andExpect(status().isUnauthorized());
        mvc.perform(post(AgentIdentityFilter.PATH).header("X-Access-Key", "key").header("X-Secret-Key", "secret"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(keys, usage);
        mvc.perform(get("/department/tree").session(session)
                        .header("Authorization", signature(System.currentTimeMillis())))
                .andExpect(status().isUnauthorized());
        verify(keys).getUserKey(ACCESS_KEY);
        verifyNoInteractions(users, usage);
        assertEquals("admin", ((SessionUser) session.getAttribute(SessionConstants.ATTR_USER)).getId());
    }

    @Test
    void validRequestsKeepWorkingBeyondOneThousandWithoutALicense() throws Exception {
        when(keys.getUserKey(ACCESS_KEY)).thenReturn(activeKey("admin"));
        for (int i = 0; i < 1001; i++) {
            mvc.perform(get("/department/tree").header("X-Access-Key", ACCESS_KEY)
                            .header("X-Secret-Key", SECRET_KEY).header("X-MCP", "1")
                            .header("X-Request-Source", " mCp "))
                    .andExpect(status().isOk()).andExpect(content().string("admin"));
        }
        verify(keys, times(1001)).getUserKey(ACCESS_KEY);
        verify(usage, times(1001)).record("admin", "MCP");
        beans.verify(() -> CommonBeanFactory.getBean("extLicenseService"), never());
    }

    private static UserKey activeKey(String owner) {
        UserKey key = new UserKey();
        key.setAccessKey(ACCESS_KEY);
        key.setSecretKey(SECRET_KEY);
        key.setEnable(true);
        key.setForever(true);
        key.setCreateUser(owner);
        return key;
    }

    private static String signature(long time) {
        return ACCESS_KEY + ":" + CodingUtils.aesEncrypt(ACCESS_KEY + "|nonce|" + time,
                SECRET_KEY, ACCESS_KEY.getBytes(StandardCharsets.UTF_8));
    }

    private MockHttpServletRequestBuilder identityRequest() {
        return get(AgentIdentityFilter.PATH).header("X-Access-Key", ACCESS_KEY).header("X-Secret-Key", SECRET_KEY);
    }

    private ExtUserMapper installIdentityChain() {
        var accounts = mock(ExtUserMapper.class);
        ReflectionTestUtils.setField(users, "extUserMapper", accounts);
        doCallRealMethod().when(users).agentIdentity(anyString(), nullable(String.class));
        return accounts;
    }

    @Test
    void getAuthLoadsPermissionsOncePerRequestAndChecksTheKeyAgainAfterRevocation() throws Exception {
        when(keys.getUserKey(ACCESS_KEY)).thenReturn(activeKey("employee"), activeKey("employee"), null);
        UserDTO account = new UserDTO();
        account.setId("employee");
        account.setLastOrganizationId("org");
        account.setOrganizationIds(Set.of("org"));
        when(users.authenticateUser("employee")).thenReturn(account);

        for (String permission : new String[] { "old", "new" }) {
            account.setPermissionIds(Set.of(permission));
            mvc.perform(get("/get-auth").header("User-Agent", "iPhone")
                    .header("Authorization", signature(System.currentTimeMillis())))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.id").value("employee"))
                    .andExpect(jsonPath("$.organizationIds[0]").value("org"))
                    .andExpect(jsonPath("$.permissionIds[0]").value(permission));
        }
        mvc.perform(get("/get-auth").header("Authorization", signature(System.currentTimeMillis())))
                .andExpect(status().isUnauthorized());

        verify(users, times(2)).authenticateUser("employee");
        verify(users, times(2)).checkMobileAuthConfig("org");
        verify(keys, times(3)).getUserKey(ACCESS_KEY);
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void getAuthChecksMembershipAndReloadsForADifferentOrganization(boolean allowed) throws Exception {
        when(keys.getUserKey(ACCESS_KEY)).thenReturn(activeKey("employee"));
        UserDTO original = new UserDTO();
        original.setId("employee");
        original.setLastOrganizationId("original");
        original.setOrganizationIds(allowed ? Set.of("original", "selected") : Set.of("original"));
        UserDTO selected = new UserDTO();
        selected.setId("employee");
        selected.setLastOrganizationId("selected");
        selected.setPermissionIds(Set.of("selected-permission"));
        when(users.authenticateUser("employee")).thenReturn(original, selected);

        OrganizationContext.setOrganizationId("selected");
        try {
            var result = mvc.perform(get("/get-auth").header("User-Agent", "iPhone")
                    .header("Authorization", signature(System.currentTimeMillis())));
            if (allowed) {
                result.andExpect(status().isOk()).andExpect(jsonPath("$.lastOrganizationId").value("selected"))
                        .andExpect(jsonPath("$.permissionIds[0]").value("selected-permission"));
                verify(users).checkMobileAuthConfig("selected");
            } else {
                result.andExpect(status().isForbidden());
            }
            verify(users, times(allowed ? 2 : 1)).authenticateUser("employee");
        } finally {
            OrganizationContext.clear();
        }
    }

    @Test
    void getAuthUsesTheCurrentApiLoginOnlyOnceAndRejectsARevokedKeyOnTheNextRequest() throws Exception {
        when(keys.getUserKey(ACCESS_KEY)).thenReturn(activeKey("admin")).thenReturn(null);
        UserDTO account = new UserDTO();
        account.setId("admin");
        account.setLastOrganizationId("org");
        account.setOrganizationIds(Set.of("org"));
        when(users.authenticateUser("admin")).thenReturn(account);

        mvc.perform(get("/get-auth").header("Authorization", signature(System.currentTimeMillis())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value("admin"))
                .andExpect(jsonPath("$.organizationIds[0]").value("org"));
        mvc.perform(get("/get-auth").header("Authorization", signature(System.currentTimeMillis())))
                .andExpect(status().isUnauthorized());

        verify(users).authenticateUser("admin");
        verify(users, never()).checkMobileAuthConfig(any());
        verify(keys, times(2)).getUserKey(ACCESS_KEY);
        beans.verify(CommonBeanFactory::packageExists, never());
    }

    @Test
    void apiLoginRefreshesIfTheCurrentOrganizationDiffers() throws Exception {
        when(keys.getUserKey(ACCESS_KEY)).thenReturn(activeKey("admin"));
        UserDTO account = new UserDTO();
        account.setId("admin");
        account.setOrganizationIds(Set.of("original", "selected"));
        account.setLastOrganizationId("original");
        UserDTO selected = new UserDTO();
        selected.setId("admin");
        selected.setLastOrganizationId("selected");
        when(users.authenticateUser("admin")).thenReturn(account, selected);
        OrganizationContext.setOrganizationId("selected");
        try {
            mvc.perform(get("/get-auth").header("User-Agent", "Mobile").header("Authorization", signature(System.currentTimeMillis())))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.lastOrganizationId").value("selected"));
        } finally {
            OrganizationContext.clear();
        }
        verify(users, times(2)).authenticateUser("admin");
        verify(users).checkMobileAuthConfig("selected");
    }

    @Test
    void existingVerifiedSessionStillRefreshesIdentityEvenWithAnApiHeader() throws Exception {
        when(keys.getUserKey(ACCESS_KEY)).thenReturn(activeKey("admin"));
        MockHttpSession session = createSession(new VerifiedUserToken("admin"));
        SessionUser existing = (SessionUser) session.getAttribute(SessionConstants.ATTR_USER);
        existing.setOrganizationIds(Set.of("org"));
        existing.setLastOrganizationId("org");
        UserDTO refreshed = new UserDTO();
        refreshed.setId("admin");
        refreshed.setName("Updated identity");
        when(users.authenticateUser("admin")).thenReturn(refreshed);
        clearInvocations(users);

        mvc.perform(get("/get-auth").session(session).header("User-Agent", "iPhone")
                .header("Authorization", signature(System.currentTimeMillis())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Updated identity"));

        verify(users).authenticateUser("admin");
        verify(users).checkMobileAuthConfig("org");
    }

    @Test
    void apiKeyHeaderAloneCannotAuthenticate() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(get("/language").session(session).header("Authorization", "synthetic-key:invalid-signature"))
                .andExpect(status().isUnauthorized());

        assertNull(session.getAttribute(SessionConstants.ATTR_USER));
        verifyNoInteractions(users);
        verify(keys).getUserKey(ACCESS_KEY);
    }

    @Test
    void invalidCredentialsAndMcpMarkerCannotEstablishIdentityOrConsumeUsage() throws Exception {
        UserKey key = activeKey("admin");
        when(keys.getUserKey(ACCESS_KEY)).thenReturn(key);
        String path = "/department/tree";
        String valid = signature(System.currentTimeMillis());
        mvc.perform(get(path).header("X-MCP", "1")).andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("X-Access-Key", ACCESS_KEY)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("Authorization", "synthetic-key:invalid-signature").header("X-MCP", "1"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("Authorization", valid, valid)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("X-Access-Key", ACCESS_KEY).header("X-Secret-Key", "wrong"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("Authorization", signature(System.currentTimeMillis() - 1_900_000)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(path).header("Authorization", signature(Long.MAX_VALUE)))
                .andExpect(status().isUnauthorized());
        key.setEnable(false);
        mvc.perform(get(path).header("Authorization", valid)).andExpect(status().isUnauthorized());
        mvc.perform(identityRequest()).andExpect(status().isUnauthorized());
        key.setEnable(true);
        key.setForever(false);
        key.setExpireTime(1L);
        mvc.perform(get(path).header("Authorization", valid)).andExpect(status().isUnauthorized());
        mvc.perform(identityRequest()).andExpect(status().isUnauthorized());
        verifyNoInteractions(users, usage);
    }

    @Test
    void sourcesAreNormalizedAndStatisticsFailureDoesNotBlockRequests() throws Exception {
        when(keys.getUserKey(ACCESS_KEY)).thenReturn(activeKey("admin"));
        org.mockito.Mockito.doThrow(new IllegalStateException()).when(usage).record("admin", "SKILL");
        for (String source : List.of(" skill ", " api ", "MCP", "WEB", "custom", " ")) {
            String expected = switch (source) {
                case " skill " -> "SKILL";
                case " api ", " ", "WEB", "custom" -> "API";
                default -> source;
            };
            mvc.perform(get("/source").header("Authorization", signature(System.currentTimeMillis()))
                            .header("X-Request-Source", source))
                    .andExpect(status().isOk()).andExpect(content().string(expected));
        }
        verify(usage, times(4)).record("admin", "API");
        verify(usage).record("admin", "SKILL");
        verify(usage).record("admin", "MCP");
    }

    @Test
    void pageSourceDoesNotCountAndRedispatchDoesNotDoubleCount() throws Exception {
        mvc.perform(get("/").header("X-Request-Source", "MCP")).andExpect(status().isOk());
        verifyNoInteractions(keys, usage);
        var request = new MockHttpServletRequest();
        var handler = new ApiKeyHandler(keys, usage);
        handler.recordUsage(request, "admin");
        handler.recordUsage(request, "admin");
        verify(usage).record("admin", "API");
    }

    @Test
    void verifiedSsoIdentityCanAuthenticateRegardlessOfSessionMarker() {
        Subject subject = bindSubject();
        subject.getSession().setAttribute("authenticate", "LOCAL");

        subject.login(new VerifiedUserToken("admin"));

        assertTrue(subject.isAuthenticated());
        assertEquals("admin", subject.getPrincipal());
        SessionUser user = (SessionUser) subject.getSession().getAttribute(SessionConstants.ATTR_USER);
        assertEquals("admin", user.getId());
        verify(users, never()).checkUserPassword(anyString(), anyString());
    }

    @Test
    void verifiedSsoSessionRetainsAccessWhenTheLocalPasswordIsStillDefault() throws Exception {
        UserDTO account = users.authenticateUser("admin");
        account.setDefaultPwd(true);
        MockHttpSession session = createSession(new VerifiedUserToken(account.getId()));
        SessionUser user = (SessionUser) session.getAttribute(SessionConstants.ATTR_USER);

        mvc.perform(get("/department/tree").session(session).header(SessionConstants.CSRF_TOKEN, user.getCsrfToken()))
                .andExpect(status().isOk());
        mvc.perform(get("/is-login").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultPwd").value(false))
                .andExpect(jsonPath("$.verifiedWithoutPassword").doesNotExist());

        SessionUser refreshed = (SessionUser) session.getAttribute(SessionConstants.ATTR_USER);
        mvc.perform(get("/department/tree").session(session)
                .header(SessionConstants.CSRF_TOKEN, refreshed.getCsrfToken()))
                .andExpect(status().isOk());
        assertTrue(account.getDefaultPwd());
    }

    @Test
    void unknownUsersAndUnsupportedTokensCannotAuthenticate() {
        Subject subject = bindSubject();
        assertThrows(AuthenticationException.class,
                () -> subject.login(new UsernamePasswordToken("synthetic-missing-user", "synthetic-password")));
        assertFalse(subject.isAuthenticated());
        assertNull(subject.getSession().getAttribute(SessionConstants.ATTR_USER));

        assertThrows(AuthenticationException.class,
                () -> subject.login(new VerifiedUserToken("synthetic-missing-user")));
        assertFalse(subject.isAuthenticated());
        assertNull(subject.getSession().getAttribute(SessionConstants.ATTR_USER));

        AuthenticationToken unsupported = mock(AuthenticationToken.class);
        assertThrows(AuthenticationException.class, () -> subject.login(unsupported));
        assertFalse(subject.isAuthenticated());
        verify(users, never()).checkUserPassword(anyString(), anyString());
    }

    private Subject bindSubject() {
        Subject subject = new WebSubject.Builder(manager, new MockHttpServletRequest(), new MockHttpServletResponse())
                .buildWebSubject();
        ThreadContext.bind(subject);
        return subject;
    }

    private MockHttpSession createSession(AuthenticationToken token) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        Subject subject = new WebSubject.Builder(manager, request, new MockHttpServletResponse()).buildWebSubject();
        ThreadContext.bind(subject);
        try {
            subject.login(token);
            return (MockHttpSession) request.getSession(false);
        } finally {
            ThreadContext.remove();
        }
    }

    private MockHttpSession createLegacySession() {
        MockHttpSession session = createSession(new VerifiedUserToken("admin"));
        SessionUser user = (SessionUser) session.getAttribute(SessionConstants.ATTR_USER);
        user.setVerifiedWithoutPassword(false);
        user.setCsrfToken(CodingUtils.aesEncrypt("admin|abcdef|" + user.getSessionId() + "|0",
                "9a9rdqPlTqhpZzkq", CodingUtils.generateLegacyIv()));
        session.setAttribute(SessionConstants.ATTR_USER, user);
        clearInvocations(users);
        return session;
    }

    @RestController
    static class TestEndpoints {
        @GetMapping({ "/swagger-ui.html", "/swagger-ui/index.html", "/swagger-ui/swagger-ui.css",
                "/v3/api-docs", "/v3/api-docs/swagger-config", "/v3/api-docs/account", "/v3/api-docs.yaml" })
        String apiDocumentation() {
            return "synthetic API documentation";
        }

        @GetMapping("/source")
        String source(HttpServletRequest request) {
            return request.getHeader("X-Request-Source");
        }

        @GetMapping("/")
        String index() {
            return "synthetic front page";
        }

        @GetMapping({ "/language", "/department/tree" })
        String protectedResource() {
            return org.apache.shiro.SecurityUtils.getSubject().getPrincipal().toString();
        }
    }
}
