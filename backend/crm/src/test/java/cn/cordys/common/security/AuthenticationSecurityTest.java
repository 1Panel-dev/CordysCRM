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
import cn.cordys.crm.system.mapper.ExtUserMapper;
import cn.cordys.crm.system.service.PersonalCenterService;
import cn.cordys.crm.system.service.UserLoginService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionConstants;
import cn.cordys.security.SessionUser;
import cn.cordys.security.UserDTO;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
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

/** 使用真实 Shiro 过滤链和 Realm，只替换用户存储与外部 API Key 验证。 */
class AuthenticationSecurityTest {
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
        beans.when(() -> CommonBeanFactory.verifyApiKey(anyString(), anyString())).thenCallRealMethod();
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
        Filter shiro = (Filter) config.shiroFilterFactoryBean(manager).getObject();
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

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void documentationIsPublicWithoutGrantingAnIdentity(boolean withXpack) throws Exception {
        if (withXpack) {
            Filter preApiKey = (request, response, chain) -> chain.doFilter(request, response);
            beans.when(CommonBeanFactory::getFilter).thenReturn(preApiKey);
            mvc = createMvc();
        }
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
        LegacyLicenseService service = installLegacyLicenseService();
        when(service.getUser("synthetic-key", "synthetic-signature")).thenReturn("admin");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("authenticate", "LOCAL");

        mvc.perform(get("/language").session(session).header("Authorization", "synthetic-key:synthetic-signature"))
                .andExpect(status().isOk()).andExpect(content().string("admin"));

        verify(users).authenticateUser("admin");
        verify(users, never()).checkUserPassword(anyString(), anyString());
        verify(service).getUser("synthetic-key", "synthetic-signature");
        verify(service, never()).getUser(any(HttpServletRequest.class));
        assertTrue(session.isInvalid());
    }

    @Test
    void agentIdentityChecksLiveMembershipAndRevocationWithoutSessionOrPermissions() throws Exception {
        var license = installLegacyLicenseService();
        when(license.getUser("key", "signature")).thenReturn("employee", "employee", null);
        ExtUserMapper accounts = installIdentityChain("employee");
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
        verify(license, times(3)).getUser("key", "signature");
        verify(users, never()).authenticateUser(anyString());
    }

    @Test
    void agentIdentityRejectsMissingUsersDisabledMembershipAndUnrelatedOrganizations() throws Exception {
        var license = installLegacyLicenseService();
        when(license.getUser("key", "signature")).thenReturn("employee");
        ExtUserMapper accounts = installIdentityChain("employee");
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
        var license = installLegacyLicenseService();
        when(license.getUser("key", "signature")).thenReturn("admin");
        ExtUserMapper accounts = installIdentityChain("admin");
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
        var license = installLegacyLicenseService();
        when(license.getUser("key", "signature")).thenReturn("employee");
        installIdentityChain("other");
        mvc.perform(identityRequest().session(session)).andExpect(status().isUnauthorized());
        assertEquals("admin", ((SessionUser) session.getAttribute(SessionConstants.ATTR_USER)).getId());
        mvc.perform(identityRequest().header("Authorization", "key:signature")).andExpect(status().isUnauthorized());
        mvc.perform(identityRequest().header("X-Access-Key", "other")).andExpect(status().isUnauthorized());
        mvc.perform(identityRequest().header(SessionConstants.HEADER_TOKEN, "session"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(AgentIdentityFilter.PATH).header("X-Access-Key", "key")).andExpect(status().isUnauthorized());
        mvc.perform(post(AgentIdentityFilter.PATH).header("X-Access-Key", "key").header("X-Secret-Key", "secret"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(license);
        // 扩展签名归属与二次验签不一致，不能读取任何一个用户的信息。
        mvc.perform(identityRequest()).andExpect(status().isUnauthorized());
        verify(license).getUser("key", "signature");
        verifyNoInteractions(users);
    }

    @Test
    void identityRequiresTheExtensionAndRespectsItsQuotaDenial() throws Exception {
        var license = installLegacyLicenseService();
        mvc.perform(identityRequest()).andExpect(status().isUnauthorized());
        Filter quota = (request, response, chain) ->
                ((HttpServletResponse) response).setStatus(429);
        beans.when(CommonBeanFactory::getFilter).thenReturn(quota);
        mvc = createMvc();
        mvc.perform(identityRequest()).andExpect(status().isTooManyRequests());
        verifyNoInteractions(license, users);
    }

    private MockHttpServletRequestBuilder identityRequest() {
        return get(AgentIdentityFilter.PATH).header("X-Access-Key", "key").header("X-Secret-Key", "secret");
    }

    private ExtUserMapper installIdentityChain(String owner) throws Exception {
        Filter signer = (request, response, chain) -> {
            request.setAttribute("cn.cordys.xpack.crm.license.ExtLicenseService.apiKeyUserId", owner);
            chain.doFilter(new HttpServletRequestWrapper((HttpServletRequest) request) {
                @Override
                public String getHeader(String name) {
                    return "Authorization".equals(name) ? "key:signature" : super.getHeader(name);
                }
            }, response);
        };
        beans.when(CommonBeanFactory::getFilter).thenReturn(signer);
        var accounts = mock(ExtUserMapper.class);
        ReflectionTestUtils.setField(users, "extUserMapper", accounts);
        doCallRealMethod().when(users).agentIdentity(anyString(), nullable(String.class));
        mvc = createMvc();
        return accounts;
    }

    @Test
    void getAuthLoadsPermissionsOncePerRequestAndChecksTheKeyAgainAfterRevocation() throws Exception {
        LegacyLicenseService service = installLegacyLicenseService();
        when(service.getUser("synthetic-key", "synthetic-signature")).thenReturn("employee", "employee", null);
        UserDTO account = new UserDTO();
        account.setId("employee");
        account.setLastOrganizationId("org");
        account.setOrganizationIds(Set.of("org"));
        when(users.authenticateUser("employee")).thenReturn(account);

        for (String permission : new String[] { "old", "new" }) {
            account.setPermissionIds(Set.of(permission));
            mvc.perform(get("/get-auth").header("User-Agent", "iPhone")
                    .header("Authorization", "synthetic-key:synthetic-signature"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.id").value("employee"))
                    .andExpect(jsonPath("$.organizationIds[0]").value("org"))
                    .andExpect(jsonPath("$.permissionIds[0]").value(permission));
        }
        mvc.perform(get("/get-auth").header("Authorization", "synthetic-key:synthetic-signature"))
                .andExpect(status().isUnauthorized());

        verify(users, times(2)).authenticateUser("employee");
        verify(users, times(2)).checkMobileAuthConfig("org");
        verify(service, times(3)).getUser("synthetic-key", "synthetic-signature");
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void getAuthChecksMembershipAndReloadsForADifferentOrganization(boolean allowed) throws Exception {
        LegacyLicenseService service = installLegacyLicenseService();
        when(service.getUser("synthetic-key", "synthetic-signature")).thenReturn("employee");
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
                    .header("Authorization", "synthetic-key:synthetic-signature"));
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
        LegacyLicenseService service = installLegacyLicenseService();
        when(service.getUser("synthetic-key", "synthetic-signature")).thenReturn("admin").thenReturn(null);
        UserDTO account = new UserDTO();
        account.setId("admin");
        account.setLastOrganizationId("org");
        account.setOrganizationIds(Set.of("org"));
        when(users.authenticateUser("admin")).thenReturn(account);

        mvc.perform(get("/get-auth").header("Authorization", "synthetic-key:synthetic-signature"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value("admin"))
                .andExpect(jsonPath("$.organizationIds[0]").value("org"));
        mvc.perform(get("/get-auth").header("Authorization", "synthetic-key:synthetic-signature"))
                .andExpect(status().isUnauthorized());

        verify(users).authenticateUser("admin");
        verify(users, never()).checkMobileAuthConfig(any());
        verify(service, times(2)).getUser("synthetic-key", "synthetic-signature");
        beans.verify(CommonBeanFactory::packageExists, never());
    }

    @Test
    void apiLoginRefreshesIfTheCurrentOrganizationDiffers() throws Exception {
        LegacyLicenseService service = installLegacyLicenseService();
        when(service.getUser("synthetic-key", "synthetic-signature")).thenReturn("admin");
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
            mvc.perform(get("/get-auth").header("User-Agent", "Mobile").header("Authorization", "synthetic-key:synthetic-signature"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.lastOrganizationId").value("selected"));
        } finally {
            OrganizationContext.clear();
        }
        verify(users, times(2)).authenticateUser("admin");
        verify(users).checkMobileAuthConfig("selected");
    }

    @Test
    void existingVerifiedSessionStillRefreshesIdentityEvenWithAnApiHeader() throws Exception {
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
                .header("Authorization", "synthetic-key:synthetic-signature"))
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
        beans.verify(() -> CommonBeanFactory.verifyApiKey("synthetic-key", "invalid-signature"));
    }

    @Test
    void legacyRequestIdentityCannotOverrideFailedSignatureVerification() throws Exception {
        LegacyLicenseService service = installLegacyLicenseService();
        when(service.getUser(any(HttpServletRequest.class))).thenReturn("admin");
        when(service.getUser("synthetic-key", "invalid-signature")).thenThrow(new IllegalArgumentException());
        MockHttpSession session = new MockHttpSession();

        mvc.perform(get("/language").session(session).header("Authorization", "synthetic-key:invalid-signature"))
                .andExpect(status().isUnauthorized());

        verify(service).getUser("synthetic-key", "invalid-signature");
        verify(service, never()).getUser(any(HttpServletRequest.class));
        verifyNoInteractions(users);
        assertNull(session.getAttribute(SessionConstants.ATTR_USER));
    }

    private LegacyLicenseService installLegacyLicenseService() {
        LegacyLicenseService service = mock(LegacyLicenseService.class);
        beans.when(() -> CommonBeanFactory.getBean("extLicenseService")).thenReturn(service);
        return service;
    }

    /** 模拟旧扩展的两个公开重载，由实际的反射调用选择验签入口。 */
    public interface LegacyLicenseService {
        String getUser(HttpServletRequest request);

        String getUser(String accessKey, String signature);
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
