package cn.cordys.crm.system.service;

import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.dto.LogDTO;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.approval.constants.ApprovalAction;
import cn.cordys.crm.approval.domain.ApprovalInstance;
import cn.cordys.crm.approval.service.ApprovalActionService;
import cn.cordys.crm.approval.service.ApprovalResourceService;
import cn.cordys.crm.system.dto.request.OperationLogRequest;
import cn.cordys.crm.system.dto.response.ChangeLogResponse;
import cn.cordys.crm.system.dto.response.OperationLogResponse;
import cn.cordys.crm.system.mapper.ExtOperationLogMapper;
import cn.cordys.crm.system.mapper.ExtUserMapper;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 操作日志抽屉和资源变更记录均应使用查看者的语言，兼容旧版已翻译的审批动作。
 */
class ApprovalLogLocaleTest {

    private final LocaleContext previousLocale = LocaleContextHolder.getLocaleContext();
    private final MessageSource previousMessages = (MessageSource) ReflectionTestUtils.getField(
            Translator.class, "messageSource");

    @BeforeEach
    void setUp() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/cordys-crm");
        messages.setDefaultEncoding("UTF-8");
        new Translator().setMessageSource(messages);
    }

    @AfterEach
    void tearDown() {
        LocaleContextHolder.setLocaleContext(previousLocale);
        new Translator().setMessageSource(previousMessages);
    }

    @Test
    void recordsActionCodeRegardlessOfApproverLanguage() {
        LocaleContextHolder.setLocale(Locale.SIMPLIFIED_CHINESE);
        ApprovalInstance instance = new ApprovalInstance();
        instance.setType(FormKey.CUSTOMER.getKey());
        instance.setResourceId("customer");
        ApprovalActionService actions = new ApprovalActionService();
        LogService logs = mock(LogService.class);
        ReflectionTestUtils.setField(actions, "logService", logs);
        ApprovalResourceService resources = mock(ApprovalResourceService.class);
        when(resources.getInstanceResourceName(FormKey.CUSTOMER, "customer")).thenReturn("Acme");
        try (var beans = mockStatic(CommonBeanFactory.class)) {
            beans.when(() -> CommonBeanFactory.getBean(ApprovalResourceService.class)).thenReturn(resources);
            actions.saveLogAndNotice(instance, "user", "org", ApprovalAction.APPROVE);
        }
        ArgumentCaptor<LogDTO> captured = ArgumentCaptor.forClass(LogDTO.class);
        verify(logs).add(captured.capture());
        assertEquals(LogType.APPROVAL, captured.getValue().getType());
        assertEquals("APPROVE", captured.getValue().getDetail());
    }

    @ParameterizedTest
    @CsvSource({
            "zh-CN, APPROVAL, APPROVE, 通过",
            "en-US, APPROVAL, APPROVE, Approved",
            "zh-CN, APPROVAL, approve, 通过",
            "zh-CN, APPROVAL, 同意, 通过",
            "en-US, APPROVAL, 同意, Approved",
            "zh-CN, APPROVAL, reject, 驳回",
            "en-US, APPROVAL, 加签, sign",
            "zh-CN, APPROVAL, back approval, 退回",
            "en-US, APPROVAL, 撤回审批, revoke",
            "zh-CN, APPROVAL, unknown, unknown",
            "zh-CN, APPROVAL, , ",
            "zh-CN, UPDATE, approve, approve"
    })
    void listsShowApprovalActionsInViewerLanguage(String language, String type, String stored, String expected) {
        LocaleContextHolder.setLocale(Locale.forLanguageTag(language));
        ExtOperationLogMapper logs = mock(ExtOperationLogMapper.class);
        ExtUserMapper users = mock(ExtUserMapper.class);
        SysOperationLogService operations = new SysOperationLogService();
        ChangeLogService changes = new ChangeLogService();
        ReflectionTestUtils.setField(operations, "extOperationLogMapper", logs);
        ReflectionTestUtils.setField(operations, "extUserMapper", users);
        ReflectionTestUtils.setField(changes, "extOperationLogMapper", logs);
        ReflectionTestUtils.setField(changes, "extUserMapper", users);
        ReflectionTestUtils.setField(changes, "operationLogBlobMapper", mock(BaseMapper.class));
        OperationLogRequest request = new OperationLogRequest();
        request.setStartTime(0L);
        request.setEndTime(1L);
        OperationLogResponse operation = new OperationLogResponse();
        operation.setType(type);
        operation.setDetail(stored);
        operation.setOperator("user");
        when(logs.list(request, "org")).thenReturn(List.of(operation));
        ChangeLogResponse change = new ChangeLogResponse();
        change.setId("log");
        change.setType(type);
        change.setDetail(stored);
        when(logs.listChangeLog(anyList(), eq("customer"), eq("org"), anyInt())).thenReturn(List.of(change));

        assertEquals(expected, operations.list(request, "org").getFirst().getDetail());
        assertEquals(expected, changes.list(FormKey.CUSTOMER.getKey(), "customer", "org").getFirst().getDetail());
    }
}
