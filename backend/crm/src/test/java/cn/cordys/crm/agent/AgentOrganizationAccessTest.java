package cn.cordys.crm.agent;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.domain.AgentMcpConfig;
import cn.cordys.crm.agent.domain.AgentTask;
import cn.cordys.crm.agent.domain.AgentTaskExecuteLog;
import cn.cordys.crm.agent.domain.AgentTerm;
import cn.cordys.crm.agent.domain.AgentTermCatalog;
import cn.cordys.crm.agent.dto.AgentTermRequest;
import cn.cordys.crm.agent.mcp.AgentMcpConfigService;
import cn.cordys.crm.agent.service.AgentTermService;
import cn.cordys.crm.agent.task.service.AgentTaskExecuteLogService;
import cn.cordys.crm.agent.task.service.AgentTaskScheduler;
import cn.cordys.crm.agent.task.service.AgentTaskService;
import cn.cordys.crm.agent.task.service.AgentUserResolver;
import cn.cordys.crm.system.domain.OperationLog;
import cn.cordys.crm.system.domain.OrganizationUser;
import cn.cordys.crm.system.domain.User;
import cn.cordys.crm.system.mapper.ExtUserMapper;
import cn.cordys.crm.system.service.SysOperationLogService;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
    void foreignTaskCannotBeReadRescheduledOrDeleted() {
        var service = new AgentTaskService();
        BaseMapper<AgentTask> mapper = mock(BaseMapper.class);
        var scheduler = mock(AgentTaskScheduler.class);
        ReflectionTestUtils.setField(service, "agentTaskMapper", mapper);
        ReflectionTestUtils.setField(service, "agentTaskScheduler", scheduler);
        var task = new AgentTask();
        task.setOrganizationId("org");
        when(mapper.selectByPrimaryKey("id")).thenReturn(task);
        try (var translator = mockStatic(Translator.class)) {
            translator.when(() -> Translator.get(any())).thenAnswer(invocation -> invocation.getArgument(0));
            assertSame(task, service.get("id", "org"));
            assertThrows(GenericException.class, () -> service.get("id", "other"));
            assertThrows(GenericException.class, () -> service.setEnabled("id", true, "user", "other"));
            assertThrows(GenericException.class, () -> service.delete("id", "other"));
        }
        verifyNoInteractions(scheduler);
        verify(mapper, never()).delete(any());
        verify(mapper, never()).updateById(any());
    }

    @Test
    void foreignExecutionCannotBeCancelledOrDeleted() {
        var service = new AgentTaskExecuteLogService();
        BaseMapper<AgentTaskExecuteLog> mapper = mock(BaseMapper.class);
        var client = mock(AgentRunClient.class);
        ReflectionTestUtils.setField(service, "agentTaskExecuteLogMapper", mapper);
        ReflectionTestUtils.setField(service, "agentRunClient", client);
        var record = new AgentTaskExecuteLog();
        record.setOrganizationId("org");
        record.setStatus("RUNNING");
        record.setRunId("run");
        when(mapper.selectByPrimaryKey("id")).thenReturn(record);
        try (var translator = mockStatic(Translator.class)) {
            translator.when(() -> Translator.get(any())).thenAnswer(invocation -> invocation.getArgument(0));
            assertThrows(GenericException.class, () -> service.stop("id", "user", "other"));
            assertThrows(GenericException.class, () -> service.delete("id", "other"));
        }
        verifyNoInteractions(client);
        verify(mapper, never()).update(any());
        verify(mapper, never()).delete(any());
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

    @Test
    void explicitRecipientsMustResolveUniquelyWithinOrganization() {
        BaseMapper<User> users = mock(BaseMapper.class);
        BaseMapper<OrganizationUser> memberships = mock(BaseMapper.class);
        var directory = mock(ExtUserMapper.class);
        var resolver = new AgentUserResolver();
        ReflectionTestUtils.setField(resolver, "userBaseMapper", users);
        ReflectionTestUtils.setField(resolver, "organizationUserBaseMapper", memberships);
        ReflectionTestUtils.setField(resolver, "extUserMapper", directory);
        var member = new OrganizationUser();
        member.setOrganizationId("other");
        member.setUserId("user");
        member.setEnable(true);
        when(memberships.selectByPrimaryKey("member")).thenReturn(member);
        when(users.selectByPrimaryKey("foreign")).thenReturn(new User());
        var ids = List.of("user", "another");
        when(directory.selectUserIdsByNames(List.of("name"))).thenReturn(ids);
        when(directory.filterEnabledUserIds(ids, "org")).thenReturn(ids, List.of("user"));
        try (var translator = mockStatic(Translator.class)) {
            translator.when(() -> Translator.get(any())).thenAnswer(invocation -> invocation.getArgument(0));
            assertEquals("owner", resolver.resolve(null, "org", "owner"));
            assertThrows(GenericException.class, () -> resolver.resolve("member", "org", "owner"));
            assertThrows(GenericException.class, () -> resolver.resolve("foreign", "org", "owner"));
            assertThrows(GenericException.class, () -> resolver.resolve("name", "org", "owner"));
            assertEquals("user", resolver.resolve("name", "org", "owner"));
        }
    }
}
