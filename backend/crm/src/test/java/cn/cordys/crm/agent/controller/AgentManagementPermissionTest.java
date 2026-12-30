package cn.cordys.crm.agent.controller;

import cn.cordys.config.ShiroConfig;
import cn.cordys.crm.agent.chat.AgentTraceService;
import cn.cordys.crm.agent.service.AgentFeedbackService;
import org.apache.shiro.authc.UsernamePasswordToken;
import org.apache.shiro.authz.UnauthorizedException;
import org.apache.shiro.config.Ini;
import org.apache.shiro.realm.text.IniRealm;
import org.apache.shiro.util.ThreadContext;
import org.apache.shiro.web.mgt.DefaultWebSecurityManager;
import org.apache.shiro.web.session.mgt.ServletContainerSessionManager;
import org.apache.shiro.web.subject.WebSubject;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class AgentManagementPermissionTest {

    @Test
    void settingsReaderCannotReadPromptsOrFeedback() {
        Ini ini = new Ini();
        ini.load("""
                [users]
                reader = synthetic-password, reader
                [roles]
                reader = SYSTEM_SETTING:READ
                """);
        var manager = new DefaultWebSecurityManager(new IniRealm(ini));
        manager.setSessionManager(new ServletContainerSessionManager());
        try {
            var subject = new WebSubject.Builder(manager, new MockHttpServletRequest(), new MockHttpServletResponse())
                    .buildWebSubject();
            ThreadContext.bind(subject);
            subject.login(new UsernamePasswordToken("reader", "synthetic-password"));

            var traces = secured(AgentTraceController.class,
                    new AgentTraceController(mock(AgentTraceService.class)), manager);
            var feedback = secured(AgentFeedbackController.class,
                    new AgentFeedbackController(mock(AgentFeedbackService.class)), manager);
            assertThrows(UnauthorizedException.class, () -> traces.page(null));
            assertThrows(UnauthorizedException.class, () -> traces.eventDetail("trace"));
            assertThrows(UnauthorizedException.class, () -> feedback.getDetail("message"));
        } finally {
            ThreadContext.remove();
            manager.destroy();
        }
    }

    private static <T> T secured(Class<T> type, T controller, DefaultWebSecurityManager manager) {
        var factory = new ProxyFactory(controller);
        factory.addAdvisor(new ShiroConfig().getAuthorizationAttributeSourceAdvisor(manager));
        return type.cast(factory.getProxy());
    }
}
