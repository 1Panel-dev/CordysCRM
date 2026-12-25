package cn.cordys.crm.follow.service;

import cn.cordys.aspectj.config.OperationLogConfig;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.handler.OperationLogService;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.service.ResourceLogService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.follow.domain.FollowUpPlan;
import cn.cordys.crm.follow.domain.FollowUpRecord;
import cn.cordys.crm.follow.dto.request.FollowUpPlanAddRequest;
import cn.cordys.crm.follow.dto.request.FollowUpPlanUpdateRequest;
import cn.cordys.crm.follow.dto.request.FollowUpRecordAddRequest;
import cn.cordys.crm.follow.dto.request.FollowUpRecordUpdateRequest;
import cn.cordys.crm.follow.mapper.ExtFollowUpRecordMapper;
import cn.cordys.crm.system.domain.OperationLog;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionUtils;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.aop.framework.ProxyFactory;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class FollowUpAddLogTest {
    @SuppressWarnings("unchecked")
    private final BaseMapper<OperationLog> logs = mock(BaseMapper.class);
    private final CommonNoticeSendService notices = mock(CommonNoticeSendService.class);

    @ParameterizedTest
    @CsvSource({
            "FOLLOW_UP_RECORD, 线索A, 线索A",
            "FOLLOW_UP_PLAN, 线索A, 线索A",
            "FOLLOW_UP_RECORD, , 新增更新记录",
            "FOLLOW_UP_PLAN, , 新增更新计划"
    })
    void addUsesLeadNameAndKeepsFollowUpId(String module, String leadName, String expectedName) {
        BaseService base = spy(new BaseService());
        setField(base, "resourceLogService", new ResourceLogService());
        doReturn(leadName == null ? Map.of() : Map.of("lead", leadName)).when(base).getLeadMap(List.of("lead"));
        ResourceBundle messages = ResourceBundle.getBundle("i18n.cordys-crm", Locale.SIMPLIFIED_CHINESE);
        try (var ids = mockStatic(IDGenerator.class);
                var org = mockStatic(OrganizationContext.class);
                var translator = mockStatic(Translator.class, invocation -> {
                    String key = invocation.getArgument(0);
                    return messages.containsKey(key) ? messages.getString(key) : key;
                })) {
            ids.when(IDGenerator::nextStr).thenReturn("follow-up", "log");
            org.when(OrganizationContext::getOrganizationId).thenReturn("org");
            if (LogModule.FOLLOW_UP_RECORD.equals(module)) {
                FollowUpRecordService service = new FollowUpRecordService();
                setField(service, "followUpRecordMapper", mock(BaseMapper.class));
                setField(service, "followUpRecordFieldService", mock(FollowUpRecordFieldService.class));
                setField(service, "leadMapper", mock(BaseMapper.class));
                FollowUpRecordAddRequest request = new FollowUpRecordAddRequest();
                request.setType("CLUE");
                request.setClueId("lead");
                withLogging(service, base).add(request, "admin", "org");
            } else {
                FollowUpPlanService service = new FollowUpPlanService();
                setField(service, "followUpPlanMapper", mock(BaseMapper.class));
                setField(service, "followUpPlanFieldService", mock(FollowUpPlanFieldService.class));
                FollowUpPlanAddRequest request = new FollowUpPlanAddRequest();
                request.setType("CLUE");
                request.setClueId("lead");
                withLogging(service, base).add(request, "admin", "org");
            }
            verify(logs).insert(argThat(log -> module.equals(log.getModule()) && LogType.ADD.equals(log.getType())
                    && "follow-up".equals(log.getResourceId()) && expectedName.equals(log.getResourceName())
                    && "admin".equals(log.getCreateUser()) && "org".equals(log.getOrganizationId())));
        } finally {
            if (OperationLogContext.getContext() != null) {
                OperationLogContext.clear();
            }
        }
    }

    @ParameterizedTest
    @CsvSource({
            "FOLLOW_UP_RECORD, CLUE, opportunity, 线索A",
            "FOLLOW_UP_PLAN, CLUE, opportunity, 线索A",
            "FOLLOW_UP_RECORD, CUSTOMER, opportunity, 商机C",
            "FOLLOW_UP_PLAN, CUSTOMER, opportunity, 商机C",
            "FOLLOW_UP_RECORD, CUSTOMER, , 客户B",
            "FOLLOW_UP_PLAN, CUSTOMER, , 客户B",
            "FOLLOW_UP_RECORD, CUSTOMER, missing, 客户B",
            "FOLLOW_UP_PLAN, CUSTOMER, missing, 客户B"
    })
    @SuppressWarnings("unchecked")
    void onlyCustomerFollowUpsPreferOpportunityName(String module, String type, String opportunityId,
            String expectedName) {
        BaseService base = spy(new BaseService());
        setField(base, "resourceLogService", new ResourceLogService());
        doReturn(Map.of("lead", "线索A")).when(base).getLeadMap(List.of("lead"));
        doReturn(Map.of("customer", "客户B")).when(base).getCustomerMap(List.of("customer"));
        doReturn(Map.of("opportunity", "商机C")).when(base).getOpportunityMap(List.of("opportunity"));
        doReturn(Map.of()).when(base).getOpportunityMap(List.of("missing"));
        try (var ids = mockStatic(IDGenerator.class);
                var org = mockStatic(OrganizationContext.class);
                var session = mockStatic(SessionUtils.class);
                var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            ids.when(IDGenerator::nextStr).thenReturn("log");
            org.when(OrganizationContext::getOrganizationId).thenReturn("org");
            session.when(SessionUtils::getUserId).thenReturn("user");
            if (LogModule.FOLLOW_UP_RECORD.equals(module)) {
                FollowUpRecordService service = new FollowUpRecordService();
                BaseMapper<FollowUpRecord> records = mock(BaseMapper.class);
                FollowUpRecord old = new FollowUpRecord();
                old.setId("follow-up");
                old.setOrganizationId("org");
                // 本用例覆盖原关联名称的日志回退，包括商机已删除时的客户名。
                old.setType(type);
                old.setClueId("CLUE".equals(type) ? "lead" : null);
                old.setCustomerId("CUSTOMER".equals(type) ? "customer" : null);
                old.setOpportunityId(opportunityId);
                when(records.selectByPrimaryKey("follow-up")).thenReturn(old);
                setField(service, "followUpRecordMapper", records);
                setField(service, "followUpRecordFieldService", mock(FollowUpRecordFieldService.class));
                setField(service, "customerMapper", mock(BaseMapper.class));
                setField(service, "opportunityMapper", mock(BaseMapper.class));
                setField(service, "leadMapper", mock(BaseMapper.class));
                FollowUpRecordUpdateRequest request = new FollowUpRecordUpdateRequest();
                request.setId("follow-up");
                request.setType(type);
                request.setClueId("CLUE".equals(type) ? "lead" : null);
                request.setCustomerId("CUSTOMER".equals(type) ? "customer" : null);
                request.setOpportunityId(opportunityId);
                withLogging(service, base).update(request, "user", "org");
            } else {
                FollowUpPlanService service = new FollowUpPlanService();
                BaseMapper<FollowUpPlan> plans = mock(BaseMapper.class);
                FollowUpPlan old = new FollowUpPlan();
                old.setId("follow-up");
                old.setOrganizationId("org");
                old.setType("CLUE");
                old.setClueId("lead");
                when(plans.selectByPrimaryKey("follow-up")).thenReturn(old);
                setField(service, "followUpPlanMapper", plans);
                setField(service, "followUpPlanFieldService", mock(FollowUpPlanFieldService.class));
                FollowUpPlanUpdateRequest request = new FollowUpPlanUpdateRequest();
                request.setId("follow-up");
                request.setType(type);
                request.setClueId("CLUE".equals(type) ? "lead" : null);
                request.setCustomerId("CUSTOMER".equals(type) ? "customer" : null);
                request.setOpportunityId(opportunityId);
                withLogging(service, base).update(request, "user", "org");
            }
            verify(logs).insert(argThat(log -> module.equals(log.getModule()) && LogType.UPDATE.equals(log.getType())
                    && "follow-up".equals(log.getResourceId()) && expectedName.equals(log.getResourceName())));
            verify(notices).sendNoticeByConfig(argThat(notice -> expectedName.equals(notice.getResourceName())));
        } finally {
            OperationLogContext.clear();
        }
    }

    @SuppressWarnings("unchecked")
    private <T> T withLogging(T service, BaseService base) {
        if (service instanceof FollowUpRecordService) {
            setField(service, "extFollowUpRecordMapper", mock(ExtFollowUpRecordMapper.class));
        }
        setField(service, "baseService", base);
        setField(service, "statisticFieldService", mock(StatisticFieldService.class));
        setField(service, "commonNoticeSendService", notices);

        // 走实际的日志切面和持久化服务，确保缺少注解或资源信息时用例会失败。
        LogService handler = new LogService();
        setField(handler, "operationLogMapper", logs);
        setField(handler, "operationLogBlobMapper", mock(BaseMapper.class));
        OperationLogService logger = new OperationLogService();
        setField(logger, "operationLogHandler", handler);
        OperationLogConfig config = new OperationLogConfig();
        var interceptor = config.logRecordInterceptor();
        setField(interceptor, "operationLogService", logger);
        ProxyFactory proxy = new ProxyFactory(service);
        proxy.addAdvisor(config.logRecordAdvisor(interceptor));
        return (T) proxy.getProxy();
    }
}
