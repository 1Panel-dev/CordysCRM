package cn.cordys.crm.system.controller;

import cn.cordys.common.context.OrganizationContextWebFilter;
import cn.cordys.common.security.ApiKeyHandler;
import cn.cordys.config.ShiroConfig;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.integration.common.dto.ThirdConfigBaseDTO;
import cn.cordys.crm.system.service.IntegrationConfigService;
import jakarta.servlet.Filter;
import org.apache.shiro.authc.UsernamePasswordToken;
import org.apache.shiro.authz.UnauthorizedException;
import org.apache.shiro.config.Ini;
import org.apache.shiro.realm.text.IniRealm;
import org.apache.shiro.util.ThreadContext;
import org.apache.shiro.web.mgt.DefaultWebSecurityManager;
import org.apache.shiro.web.session.mgt.ServletContainerSessionManager;
import org.apache.shiro.web.subject.WebSubject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrganizationSettingsControllerPermissionTest {
    private DefaultWebSecurityManager manager;
    private OrganizationSettingsController controller;
    private IntegrationConfigService service;

    @BeforeEach
    void setUp() {
        Ini ini = new Ini();
        ini.load("""
                [users]
                reader = synthetic-password, reader
                editor = synthetic-password, editor
                [roles]
                reader = SYSTEM_SETTING:READ
                editor = SYSTEM_SETTING:READ, SYSTEM_SETTING:UPDATE
                """);
        manager = new DefaultWebSecurityManager(new IniRealm(ini));
        manager.setSessionManager(new ServletContainerSessionManager());

        service = mock(IntegrationConfigService.class);
        OrganizationSettingsController target = new OrganizationSettingsController();
        ReflectionTestUtils.setField(target, "integrationConfigService", service);
        ProxyFactory factory = new ProxyFactory(target);
        factory.addAdvisor(new ShiroConfig().getAuthorizationAttributeSourceAdvisor(manager));
        controller = (OrganizationSettingsController) factory.getProxy();
    }

    @AfterEach
    void tearDown() {
        ThreadContext.remove();
        manager.destroy();
    }

    @ParameterizedTest
    @ValueSource(strings = { "WECOM", "DINGTALK", "LARK" })
    void oauthLoginCanReadOnlySanitizedDefaultOrganizationConfigBeforeLogin(String type) throws Exception {
        ThirdConfigBaseDTO<Object> config = new ThirdConfigBaseDTO<>();
        config.setType(type);
        config.setConfig(Map.of("agentId", "test-agent", "corpId", "test-corp", "appSecret", "test-secret"));
        doReturn(config).when(service).getThirdConfigForPublic(type, OrganizationContext.DEFAULT_ORGANIZATION_ID);
        doCallRealMethod().when(service).handleData(any());

        createMvc().perform(get("/organization/settings/third-party/get/{type}", type)
                        .header(OrganizationContextWebFilter.ORGANIZATION_ID_HEADER, "another-organization"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.config.agentId").value("test-agent"))
                .andExpect(jsonPath("$.config.corpId").value("test-corp"))
                .andExpect(jsonPath("$.config.appSecret").isEmpty());
    }

    @Test
    void freshInstallationHasNoQrLoginPlatform() throws Exception {
        createMvc().perform(get("/organization/settings/third-party/login-platform"))
                .andExpect(status().isOk())
                .andExpect(content().string(""));
        verify(service).getOrgSyncConfig(OrganizationContext.DEFAULT_ORGANIZATION_ID);
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void loginPageOnlySeesEnabledDefaultOrganizationPlatform(boolean enabled) throws Exception {
        var config = new ThirdConfigBaseDTO<Map<String, Boolean>>();
        config.setType("DINGTALK");
        config.setConfig(Map.of("startEnable", enabled));
        doReturn(List.of(config)).when(service).getOrgSyncConfig(OrganizationContext.DEFAULT_ORGANIZATION_ID);

        createMvc().perform(get("/organization/settings/third-party/login-platform")
                        .header(OrganizationContextWebFilter.ORGANIZATION_ID_HEADER, "another-organization"))
                .andExpect(status().isOk())
                .andExpect(content().string(enabled ? "DINGTALK" : ""));
        verify(service).getOrgSyncConfig(OrganizationContext.DEFAULT_ORGANIZATION_ID);
    }

    @Test
    void otherIntegrationSettingsStillRequireAuthentication() throws Exception {
        MockMvc mvc = createMvc();
        mvc.perform(get("/organization/settings/third-party/sync/resource")).andExpect(status().isUnauthorized());
        mvc.perform(get("/organization/settings/third-party/get/DE")).andExpect(status().isUnauthorized());
        mvc.perform(get("/organization/settings/third-party")).andExpect(status().isUnauthorized());
        mvc.perform(post("/organization/settings/third-party/edit")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    private MockMvc createMvc() throws Exception {
        Filter shiro = (Filter) new ShiroConfig().shiroFilterFactoryBean(manager, mock(ApiKeyHandler.class)).getObject();
        return MockMvcBuilders.standaloneSetup(controller)
                .addFilters(new OrganizationContextWebFilter(), shiro).build();
    }

    @Test
    void readOnlyUserCannotSaveConfiguration() {
        login("reader");

        assertThrows(UnauthorizedException.class, () -> controller.editThirdConfig(new ThirdConfigBaseDTO<>()));

        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = { "reader", "editor" })
    void userWithReadPermissionCanTestConnection(String userId) {
        login(userId);
        ThirdConfigBaseDTO<Object> request = new ThirdConfigBaseDTO<>();

        controller.validate(request);

        verify(service).testConnection(request);
    }

    private void login(String userId) {
        WebSubject subject = new WebSubject.Builder(manager, new MockHttpServletRequest(), new MockHttpServletResponse())
                .buildWebSubject();
        ThreadContext.bind(subject);
        subject.login(new UsernamePasswordToken(userId, "synthetic-password"));
    }
}
