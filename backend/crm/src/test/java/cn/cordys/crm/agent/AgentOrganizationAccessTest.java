package cn.cordys.crm.agent;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.domain.AgentMcpConfig;
import cn.cordys.crm.agent.domain.AgentTerm;
import cn.cordys.crm.agent.domain.AgentTermCatalog;
import cn.cordys.crm.agent.dto.AgentTermRequest;
import cn.cordys.crm.agent.mcp.AgentMcpConfigService;
import cn.cordys.crm.agent.service.AgentTermService;
import cn.cordys.crm.system.domain.OperationLog;
import cn.cordys.crm.system.domain.User;
import cn.cordys.crm.system.service.SysOperationLogService;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class AgentOrganizationAccessTest {

    @Test
    void operationLogDetailChecksOrganizationBeforeReadingChanges() {
        var service = new SysOperationLogService();
        BaseMapper<OperationLog> mapper = mock(BaseMapper.class);
        ReflectionTestUtils.setField(service, "operationLogMapper", mapper);
        var log = new OperationLog();
        log.setOrganizationId("org");
        when(mapper.selectByPrimaryKey("id")).thenReturn(log);
        try (var translator = mockStatic(Translator.class)) {
            translator.when(() -> Translator.get("log.not_found")).thenReturn("not found");
            assertThrows(GenericException.class, () -> service.getLogDetail("id", "other"));
            assertThrows(GenericException.class, () -> service.getLogDetail("id", ""));
        }
    }

    @Test
    void termsAndTheirCatalogsMustBelongToTheCurrentOrganization() {
        var service = new AgentTermService();
        BaseMapper<AgentTerm> terms = mock(BaseMapper.class);
        BaseMapper<AgentTermCatalog> catalogs = mock(BaseMapper.class);
        ReflectionTestUtils.setField(service, "agentTermMapper", terms);
        ReflectionTestUtils.setField(service, "agentTermCatalogMapper", catalogs);
        var term = new AgentTerm();
        term.setOrganizationId("org");
        var catalog = new AgentTermCatalog();
        catalog.setOrganizationId("other");
        when(terms.selectByPrimaryKey("id")).thenReturn(term);
        when(catalogs.selectByPrimaryKey("catalog")).thenReturn(catalog);
        var request = new AgentTermRequest();
        request.setCatalogId("catalog");
        try (var translator = mockStatic(Translator.class)) {
            translator.when(() -> Translator.get(any())).thenAnswer(invocation -> invocation.getArgument(0));
            assertSame(term, service.get("id", "org"));
            assertThrows(GenericException.class, () -> service.get("id", "other"));
            assertThrows(GenericException.class, () -> service.add(request, "user", "org"));
        }
        verify(terms, never()).insert(any());
    }

    @Test
    void personalMcpDeletionMatchesBothIdentifiersExactly() {
        var service = new AgentMcpConfigService();
        BaseMapper<AgentMcpConfig> mapper = mock(BaseMapper.class);
        ReflectionTestUtils.setField(service, "agentMcpConfigMapper", mapper);
        var config = new AgentMcpConfig();
        config.setUserId("user");
        config.setOrganizationId("org");
        when(mapper.selectByPrimaryKey("id")).thenReturn(config);
        try (var translator = mockStatic(Translator.class)) {
            translator.when(() -> Translator.get(any())).thenAnswer(invocation -> invocation.getArgument(0));
            assertThrows(GenericException.class, () -> service.delete("id", "user", "other"));
            assertThrows(GenericException.class, () -> service.delete("id", "User", "org"));
            verify(mapper, never()).deleteByPrimaryKey(any());
            service.delete("id", "user", "org");
            verify(mapper).deleteByPrimaryKey("id");
        }
    }
}
