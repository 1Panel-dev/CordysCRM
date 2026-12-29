package cn.cordys.crm.approval.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.permission.ResourceAccessContext;
import cn.cordys.common.permission.ResourceAccessContextProvider;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.approval.constants.ApprovalTaskType;
import cn.cordys.crm.approval.constants.ExecuteTimingEnum;
import cn.cordys.crm.approval.domain.ApprovalFlow;
import cn.cordys.crm.approval.domain.ApprovalFlowVersion;
import cn.cordys.crm.approval.domain.ApprovalInstance;
import cn.cordys.crm.approval.domain.ApprovalRecord;
import cn.cordys.crm.approval.domain.ApprovalTask;
import cn.cordys.crm.approval.dto.ApprovalPushParam;
import cn.cordys.crm.approval.dto.ApprovalResourceBaseParam;
import cn.cordys.crm.approval.dto.ApprovalResourceState;
import cn.cordys.crm.approval.dto.WebHookConfig;
import cn.cordys.crm.approval.handler.ApprovalResourceHandler;
import cn.cordys.crm.approval.mapper.ExtApprovalInstanceMapper;
import cn.cordys.crm.approval.mapper.ExtApprovalTaskMapper;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.domain.CustomerCollaboration;
import cn.cordys.crm.customer.service.CustomerResourceAccessContextProvider;
import cn.cordys.crm.form.domain.CustomFormData;
import cn.cordys.crm.form.service.CustomFormDataService;
import cn.cordys.crm.system.dto.field.InputNumberField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.ParameterMapping;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

class ApprovalResourceServiceTest {

    private static MessageSource previousMessageSource;

    private ApprovalResourceService service;
    private BaseMapper<ApprovalTask> taskMapper;
    private BaseMapper<ApprovalInstance> instanceMapper;
    private BaseMapper<ApprovalFlowVersion> flowVersionMapper;
    private ExtApprovalInstanceMapper extInstanceMapper;
    private ExtApprovalTaskMapper extTaskMapper;
    private ApprovalFlowService flowService;
    private ApprovalActionService actionService;
    private DataScopeService dataScopeService;
    private final ResourcePermissionService resourcePermissions = mock(ResourcePermissionService.class);
    private CustomFormDataService customFormDataService;
    private BaseMapper<CustomFormData> customFormDataMapper;
    private ApprovalResourceQueryService resourceQueryService;

    @Test
    void approvalPostUpdateRefreshesRelatedStatisticsAfterWritingFields() {
        var statistics = mock(StatisticFieldService.class);
        var handler = mock(ApprovalResourceHandler.class);
        ReflectionTestUtils.setField(service, "statisticFieldService", statistics);
        var scope = new StatisticFieldService.StatisticHostScope(FormKey.ORDER.getKey(), "org", List.of());
        when(statistics.captureRelatedHosts(FormKey.ORDER.getKey(), List.of("order"), "org")).thenReturn(scope);
        try (var handlers = mockStatic(ApprovalResourceService.class);
                var org = mockStatic(OrganizationContext.class)) {
            handlers.when(() -> ApprovalResourceService.resolveApprovalHandler(FormKey.ORDER)).thenReturn(handler);
            org.when(OrganizationContext::getOrganizationId).thenReturn("org");
            service.updateApprovalPostField(FormKey.ORDER, "order", """
                    {"fieldUpdateConfigs":[{"fieldId":"amount","enable":true,"fieldValue":9}]}
                    """, "user");
        }
        InOrder order = inOrder(statistics, handler);
        order.verify(statistics).captureRelatedHosts(FormKey.ORDER.getKey(), List.of("order"), "org");
        order.verify(handler).updateApprovalPostField(any());
        order.verify(statistics).refreshAfterRelatedChange(scope, List.of("order"));
    }

    @BeforeAll
    static void initMessageSource() {
        previousMessageSource = (MessageSource) ReflectionTestUtils.getField(Translator.class, "messageSource");
        StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.addMessage("no.revoke.approval", LocaleContextHolder.getLocale(), "无法撤销");
        ReflectionTestUtils.setField(Translator.class, "messageSource", messageSource);
    }

    @AfterAll
    static void restoreMessageSource() {
        ReflectionTestUtils.setField(Translator.class, "messageSource", previousMessageSource);
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        service = new ApprovalResourceService();
        taskMapper = mock(BaseMapper.class);
        instanceMapper = mock(BaseMapper.class);
        flowVersionMapper = mock(BaseMapper.class);
        extInstanceMapper = mock(ExtApprovalInstanceMapper.class);
        extTaskMapper = mock(ExtApprovalTaskMapper.class);
        flowService = mock(ApprovalFlowService.class);
        actionService = mock(ApprovalActionService.class);
        dataScopeService = mock(DataScopeService.class);
        customFormDataService = mock(CustomFormDataService.class);
        customFormDataMapper = mock(BaseMapper.class);
        resourceQueryService = mock(ApprovalResourceQueryService.class);
        ReflectionTestUtils.setField(service, "approvalTaskMapper", taskMapper);
        ReflectionTestUtils.setField(service, "approvalInstanceMapper", instanceMapper);
        ReflectionTestUtils.setField(service, "approvalFlowVersionMapper", flowVersionMapper);
        ReflectionTestUtils.setField(service, "extApprovalInstanceMapper", extInstanceMapper);
        ReflectionTestUtils.setField(service, "extApprovalTaskMapper", extTaskMapper);
        ReflectionTestUtils.setField(service, "approvalFlowService", flowService);
        ReflectionTestUtils.setField(service, "approvalActionService", actionService);
        ReflectionTestUtils.setField(service, "dataScopeService", dataScopeService);
        ReflectionTestUtils.setField(service, "resourcePermissionService", resourcePermissions);
        ReflectionTestUtils.setField(service, "relatedResourcePermissionService",
                mock(RelatedResourcePermissionService.class));
        ReflectionTestUtils.setField(service, "customFormDataService", customFormDataService);
        ReflectionTestUtils.setField(service, "customFormDataMapper", customFormDataMapper);
        ReflectionTestUtils.setField(service, "approvalResourceQueryService", resourceQueryService);
    }

    @Test
    @SuppressWarnings("unchecked")
    void resourceDetailIncludesAutomaticRejectionComment() {
        ApprovalInstance instance = new ApprovalInstance();
        instance.setId("instance-1");
        instance.setCurrentNodeId("node-1");
        instance.setApprovalStatus(ApprovalStatus.UNAPPROVED.name());
        when(extTaskMapper.selectLatestInstanceByResourceId("resource-1")).thenReturn(instance);
        BaseMapper<ApprovalRecord> records = mock(BaseMapper.class);
        ReflectionTestUtils.setField(service, "approvalRecordMapper", records);
        ApprovalRecord record = new ApprovalRecord();
        record.setResult(ApprovalStatus.AUTO_UNAPPROVED.name());
        record.setComment("资料不完整\n请补充附件");
        when(records.selectListByLambda(any())).thenReturn(List.of(record));

        assertEquals(record.getComment(), service.resourceDetail("resource-1").getApproveUserList().getFirst()
                .getApproveReason());
    }

    @Test
    void postBodyUsesFirstPlaceholderValueAndPreservesLiteralText() {
        WebHookConfig config = new WebHookConfig();
        config.setWebHookBody("""
                {"count":"${form.count}${form.id}","note":"原文"}
                """);
        InputNumberField field = new InputNumberField();
        field.setId("count-id");
        field.setName("count");

        String body = ReflectionTestUtils.invokeMethod(service, "postDataParse", config, List.of(field),
                List.of(new BaseModuleFieldValue("count-id", 7)), "record-id");

        assertNotNull(body);
        assertEquals(Map.of("count", 7, "note", "原文"), JSON.parseToMap(body));
    }

    @ParameterizedTest
    @CsvSource({ "true, 1", "false, 0", ", 0" })
    void batchEditMarksUnapprovedResourcePendingOnlyWhenEnabled(Boolean updateExecute, int expectedUpdates) {
        ApprovalFlow flow = new ApprovalFlow();
        flow.setUpdateExecute(updateExecute);
        when(flowService.getEnabledFlow("form", "org")).thenReturn(flow);
        ModuleFormCacheService forms = mock(ModuleFormCacheService.class);
        ReflectionTestUtils.setField(service, "moduleFormCacheService", forms);
        ModuleFormConfigDTO config = new ModuleFormConfigDTO();
        config.setFields(List.of());
        when(forms.getConfig("form", "org")).thenReturn(config);

        service.batchEditTriggerApprovalForCustomForm(List.of("record"), "field", "form", "org", "user",
                "名称", "新名称");

        verify(extInstanceMapper, times(expectedUpdates))
                .updateApprovalStatus("custom_form_data", "record", ApprovalStatus.PENDING.name());
    }

    @Test
    void batchEditSkipsApprovalWhenFlowLookupFails() {
        when(flowService.getEnabledFlow("form", "org")).thenThrow(new IllegalStateException("查询审批流失败"));

        service.batchEditTriggerApprovalForCustomForm(List.of("record"), "field", "form", "org", "user",
                "名称", "新名称");

        verify(flowService).getEnabledFlow("form", "org");
        verifyNoInteractions(extInstanceMapper);
    }

    @Test
    void revokeLocksLatestInstanceWithinResourceFormAndOrganization() throws Exception {
        Configuration configuration = new Configuration();
        String resource = ExtApprovalInstanceMapper.class.getName().replace('.', '/') + ".xml";
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in);
            new XMLMapperBuilder(in, configuration, resource, configuration.getSqlFragments()).parse();
        }
        BoundSql sql = configuration
                .getMappedStatement(ExtApprovalInstanceMapper.class.getName() + ".selectLatestByResourceIdForUpdate")
                .getBoundSql(Map.of("resourceId", "resource-a", "formKey", "contract", "organizationId", "org-a"));
        assertEquals("""
                SELECT ai.* FROM approval_instance ai
                WHERE ai.resource_id = ? AND ai.type = ?
                AND EXISTS ( SELECT 1 FROM approval_flow_version afv
                WHERE afv.id = ai.flow_version_id AND afv.organization_id = ? )
                ORDER BY ai.submit_time DESC, ai.id DESC LIMIT 1 FOR UPDATE
                """.replaceAll("\\s+", " ").trim(), sql.getSql().replaceAll("\\s+", " ").trim());
        assertEquals(List.of("resourceId", "formKey", "organizationId"),
                sql.getParameterMappings().stream().map(ParameterMapping::getProperty).toList());
        Transactional transaction = ApprovalResourceService.class
                .getMethod("revoke", ApprovalResourceBaseParam.class, String.class, String.class)
                .getAnnotation(Transactional.class);
        assertEquals(Isolation.READ_COMMITTED, transaction.isolation());
    }

    @Test
    void missingFormRejectedBeforeQueryingApprovalFlow() {
        var param = new ApprovalResourceBaseParam();
        param.setResourceId("resource-a");
        var error = assertThrows(GenericException.class, () -> service.manualPush(param, "submitter", "org-a"));
        assertEquals("INVALID_FORM", error.getReasonCode());
        verifyNoInteractions(flowService, extInstanceMapper);
    }

    @Test
    void revokeRejectsMissingInstanceBeforeWritingResource() {
        assertThrows(GenericException.class, () -> service.revoke(revokeParam(), "submitter", "org-a"));
        verify(extInstanceMapper).selectLatestByResourceIdForUpdate("resource-a", "contract", "org-a");
        verifyNoMoreInteractions(extInstanceMapper);
        verifyNoInteractions(instanceMapper, actionService, flowService);
    }

    @ParameterizedTest
    @EnumSource(value = ApprovalStatus.class, names = "APPROVING", mode = EnumSource.Mode.EXCLUDE)
    void revokeRejectsInactiveInstanceBeforeWritingResource(ApprovalStatus status) {
        ApprovalInstance instance = revokeInstance();
        instance.setApprovalStatus(status.name());
        assertThrows(GenericException.class, () -> service.revoke(revokeParam(), "submitter", "org-a"));
        verify(extInstanceMapper).selectLatestByResourceIdForUpdate("resource-a", "contract", "org-a");
        verifyNoMoreInteractions(extInstanceMapper);
        verifyNoInteractions(instanceMapper, actionService, flowService);
    }

    @ParameterizedTest
    @ValueSource(strings = { "resource", "form" })
    void revokeRejectsInstanceThatDoesNotMatchRequest(String mismatch) {
        ApprovalInstance instance = revokeInstance();
        if ("resource".equals(mismatch)) {
            instance.setResourceId("resource-b");
        } else {
            instance.setType("order");
        }
        assertThrows(GenericException.class, () -> service.revoke(revokeParam(), "submitter", "org-a"));
        verify(extInstanceMapper).selectLatestByResourceIdForUpdate("resource-a", "contract", "org-a");
        verifyNoMoreInteractions(extInstanceMapper);
        verifyNoInteractions(instanceMapper, actionService, flowService);
    }

    @Test
    void revokeRejectsBusinessResourceInAnotherOrganization() {
        revokeInstance();
        when(extInstanceMapper.selectResourceOrganizationId("contract", "resource-a")).thenReturn("org-b");
        assertThrows(GenericException.class, () -> service.revoke(revokeParam(), "submitter", "org-a"));
        verifyNoInteractions(instanceMapper, actionService, flowService);
    }

    @Test
    void quotationCreatorDoesNotGainSubmitterRevokePermission() {
        ApprovalInstance instance = revokeInstance();
        instance.setType("quotation");
        when(extInstanceMapper.selectLatestByResourceIdForUpdate("resource-a", "quotation", "org-a"))
                .thenReturn(instance);
        when(extInstanceMapper.selectResourceOrganizationId("opportunity_quotation", "resource-a"))
                .thenReturn("org-a");
        ResourceAccessContextProvider provider = mock(ResourceAccessContextProvider.class);
        when(provider.getFormType()).thenReturn("quotation");
        ResourceAccessContext context = new ResourceAccessContext();
        context.setOwnerId("creator");
        context.setApprovalStatus(ApprovalStatus.APPROVING.name());
        when(provider.getAccessContext("resource-a", "org-a")).thenReturn(context);
        ApprovalResourceBaseParam param = revokeParam();
        param.setFormKey("quotation");
        try (MockedStatic<CommonBeanFactory> beans = mockStatic(CommonBeanFactory.class,
                withSettings().mockMaker(MockMakers.INLINE))) {
            beans.when(() -> CommonBeanFactory.getBeansOfType(ResourceAccessContextProvider.class))
                    .thenReturn(Map.of("quotation", provider));
            assertThrows(GenericException.class, () -> service.revoke(param, "creator", "org-a"));
        }
        verifyNoInteractions(instanceMapper, actionService, flowService);
    }

    @ParameterizedTest
    @ValueSource(strings = { "submitter", "resource-owner" })
    void revokeAllowsSubmitterOrCurrentOwnerOnlyAfterLockAndValidation(String userId) {
        ApprovalInstance instance = revokeInstance();
        ResourceAccessContextProvider provider = revokeProvider();
        ApprovalFlow flow = new ApprovalFlow();
        flow.setSubmitterCanRevoke(true);
        when(flowService.selectApprovalFlowByFormType("contract", "org-a")).thenReturn(flow);
        service = spy(service);
        doNothing().when(service).updateResourceApprovalStatus(any(), any(), any(), any(), any());
        try (MockedStatic<CommonBeanFactory> beans = mockStatic(CommonBeanFactory.class,
                withSettings().mockMaker(MockMakers.INLINE))) {
            beans.when(() -> CommonBeanFactory.getBeansOfType(ResourceAccessContextProvider.class))
                    .thenReturn(Map.of("contract", provider));
            service.revoke(revokeParam(), userId, "org-a");
        }
        InOrder order = inOrder(extInstanceMapper, provider, flowService, service, actionService, instanceMapper);
        order.verify(service).revoke(any(), any(), any());
        order.verify(extInstanceMapper).selectLatestByResourceIdForUpdate("resource-a", "contract", "org-a");
        order.verify(extInstanceMapper).selectResourceOrganizationId("contract", "resource-a");
        order.verify(provider).getAccessContext("resource-a", "org-a");
        order.verify(flowService).selectApprovalFlowByFormType("contract", "org-a");
        order.verify(service).updateResourceApprovalStatus(any(), any(), any(), any(), any());
        order.verify(actionService).revertFromSnapshot(any(), any(), any(), any(), any());
        order.verify(instanceMapper).updateById(instance);
        order.verify(actionService).loseCurrentNode("instance-a", "node-a");
        assertEquals(ApprovalStatus.REVOKED.name(), instance.getApprovalStatus());
        verifyNoInteractions(resourceQueryService);
    }

    @ParameterizedTest
    @ValueSource(strings = { "unrelated-user", "missing-resource", "inactive-resource" })
    void revokeRejectsUnauthorizedOrInvalidBusinessResource(String scenario) {
        revokeInstance();
        ResourceAccessContextProvider provider = revokeProvider();
        if ("missing-resource".equals(scenario)) {
            when(provider.getAccessContext("resource-a", "org-a")).thenReturn(null);
        } else if ("inactive-resource".equals(scenario)) {
            ResourceAccessContext context = new ResourceAccessContext();
            context.setApprovalStatus(ApprovalStatus.APPROVED.name());
            when(provider.getAccessContext("resource-a", "org-a")).thenReturn(context);
        }
        try (MockedStatic<CommonBeanFactory> beans = mockStatic(CommonBeanFactory.class,
                withSettings().mockMaker(MockMakers.INLINE))) {
            beans.when(() -> CommonBeanFactory.getBeansOfType(ResourceAccessContextProvider.class))
                    .thenReturn(Map.of("contract", provider));
            assertThrows(GenericException.class, () -> service.revoke(revokeParam(),
                    "unrelated-user".equals(scenario) ? scenario : "submitter", "org-a"));
        }
        verify(extInstanceMapper).selectLatestByResourceIdForUpdate("resource-a", "contract", "org-a");
        verify(extInstanceMapper).selectResourceOrganizationId("contract", "resource-a");
        verifyNoMoreInteractions(extInstanceMapper);
        verifyNoInteractions(instanceMapper, actionService, flowService);
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void revokeHonorsFirstNodeRestrictionWhenSubmitterRevokeIsDisabled(boolean firstApproved) {
        revokeInstance();
        ResourceAccessContextProvider provider = revokeProvider();
        ApprovalFlow flow = new ApprovalFlow();
        flow.setSubmitterCanRevoke(false);
        when(flowService.selectApprovalFlowByFormType("contract", "org-a")).thenReturn(flow);
        when(resourceQueryService.getApprovingResourceFirstNodeApproved(List.of("resource-a"), "org-a"))
                .thenReturn(Map.of("resource-a", firstApproved));
        service = spy(service);
        doNothing().when(service).updateResourceApprovalStatus(any(), any(), any(), any(), any());
        try (MockedStatic<CommonBeanFactory> beans = mockStatic(CommonBeanFactory.class,
                withSettings().mockMaker(MockMakers.INLINE))) {
            beans.when(() -> CommonBeanFactory.getBeansOfType(ResourceAccessContextProvider.class))
                    .thenReturn(Map.of("contract", provider));
            if (firstApproved) {
                assertThrows(GenericException.class, () -> service.revoke(revokeParam(), "submitter", "org-a"));
                verifyNoInteractions(instanceMapper, actionService);
            } else {
                service.revoke(revokeParam(), "submitter", "org-a");
                verify(actionService).loseCurrentNode("instance-a", "node-a");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "other-organization", "other-form", "missing-resource" })
    void revokeRejectsCustomResourceOutsideInstanceFormAndOrganization(String scenario) {
        ApprovalInstance instance = revokeInstance();
        instance.setType("custom-form-a");
        when(extInstanceMapper.selectLatestByResourceIdForUpdate("resource-a", "custom-form-a", "org-a"))
                .thenReturn(instance);
        CustomFormData data = new CustomFormData();
        data.setOrganizationId("other-organization".equals(scenario) ? "org-b" : "org-a");
        data.setCustomFormId("other-form".equals(scenario) ? "custom-form-b" : "custom-form-a");
        when(customFormDataMapper.selectByPrimaryKey("resource-a"))
                .thenReturn("missing-resource".equals(scenario) ? null : data);
        ApprovalResourceBaseParam param = revokeParam();
        param.setFormKey("custom-form-a");
        assertThrows(GenericException.class, () -> service.revoke(param, "submitter", "org-a"));
        verifyNoInteractions(instanceMapper, actionService, flowService);
    }

    private ApprovalResourceBaseParam revokeParam() {
        ApprovalResourceBaseParam param = new ApprovalResourceBaseParam();
        param.setResourceId("resource-a");
        param.setFormKey("contract");
        return param;
    }

    private ApprovalInstance revokeInstance() {
        ApprovalInstance instance = new ApprovalInstance();
        instance.setId("instance-a");
        instance.setType("contract");
        instance.setResourceId("resource-a");
        instance.setSubmitterId("submitter");
        instance.setCurrentNodeId("node-a");
        instance.setExecuteTime(ExecuteTimingEnum.CREATE.name());
        instance.setApprovalStatus(ApprovalStatus.APPROVING.name());
        when(extInstanceMapper.selectLatestByResourceIdForUpdate("resource-a", "contract", "org-a"))
                .thenReturn(instance);
        return instance;
    }

    private ResourceAccessContextProvider revokeProvider() {
        when(extInstanceMapper.selectResourceOrganizationId("contract", "resource-a")).thenReturn("org-a");
        ResourceAccessContextProvider provider = mock(ResourceAccessContextProvider.class);
        when(provider.getFormType()).thenReturn("contract");
        ResourceAccessContext context = new ResourceAccessContext();
        context.setOwnerId("resource-owner");
        context.setApprovalStatus(ApprovalStatus.APPROVING.name());
        when(provider.getAccessContext("resource-a", "org-a")).thenReturn(context);
        return provider;
    }

    @ParameterizedTest
    @EnumSource(ExecuteTimingEnum.class)
    void existingApprovingInstanceSkipsPushForEveryExecuteTiming(ExecuteTimingEnum timing) {
        ApprovalPushParam param = pushParam(timing);
        ApprovalResourceState state = new ApprovalResourceState();
        state.setApprovalStatus(ApprovalStatus.APPROVING.name());
        when(extInstanceMapper.selectResourceForUpdate("opportunity", "resource-a", "org-a", "opportunity"))
                .thenReturn(state);

        service.push(param);

        verify(extInstanceMapper).selectResourceForUpdate("opportunity", "resource-a", "org-a", "opportunity");
        verifyNoMoreInteractions(extInstanceMapper);
        verifyNoInteractions(flowService, instanceMapper, taskMapper, actionService);
    }

    @Test
    void noApprovingInstanceContinuesToExistingFlowLookup() {
        ApprovalPushParam param = pushParam(ExecuteTimingEnum.UPDATE);
        ApprovalResourceState state = new ApprovalResourceState();
        state.setApprovalStatus(ApprovalStatus.APPROVED.name());
        when(extInstanceMapper.selectResourceForUpdate("opportunity", "resource-a", "org-a", "opportunity"))
                .thenReturn(state);
        IllegalStateException flowLookupReached = new IllegalStateException("已进入原审批流查询");
        when(flowService.getEnabledFlow("opportunity", "org-a")).thenThrow(flowLookupReached);

        assertSame(flowLookupReached, assertThrows(IllegalStateException.class, () -> service.push(param)));

        InOrder order = inOrder(extInstanceMapper, flowService);
        order.verify(extInstanceMapper).selectResourceForUpdate("opportunity", "resource-a", "org-a", "opportunity");
        order.verify(flowService).getEnabledFlow("opportunity", "org-a");
        order.verifyNoMoreInteractions();
        verifyNoInteractions(instanceMapper, taskMapper, actionService);
    }

    @ParameterizedTest
    @ValueSource(strings = { "contract", "custom_form_data", "opportunity_quotation" })
    void resourceLockScopesOrganizationAndCustomFormAndReadsCurrentState(String table) throws Exception {
        Configuration configuration = new Configuration();
        String resource = ExtApprovalInstanceMapper.class.getName().replace('.', '/') + ".xml";
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "找不到 Mapper XML：" + resource);
            new XMLMapperBuilder(in, configuration, resource, configuration.getSqlFragments()).parse();
        }
        Map<String, Object> parameters = Map.of("sourceTable", table, "organizationId", "org-a",
                "formKey", "form-a", "id", "resource-a");
        var statement = configuration
                .getMappedStatement(ExtApprovalInstanceMapper.class.getName() + ".selectResourceForUpdate");
        BoundSql sql = statement.getBoundSql(parameters);
        String owner = "opportunity_quotation".equals(table) ? "NULL AS owner" : "owner";
        String customForm = "custom_form_data".equals(table) ? " AND custom_form_id = ?" : "";

        assertEquals("SELECT approval_status AS approvalStatus, approved, create_user AS createUser, " + owner
                        + " FROM " + table + " WHERE id = ? AND organization_id = ?" + customForm + " FOR UPDATE",
                sql.getSql().replaceAll("\\s+", " ").trim());
        assertEquals("custom_form_data".equals(table) ? List.of("id", "organizationId", "formKey")
                        : List.of("id", "organizationId"),
                sql.getParameterMappings().stream().map(ParameterMapping::getProperty).toList());
        assertTrue(statement.isFlushCacheRequired());
        assertFalse(statement.isUseCache());
        var statusStatement = configuration
                .getMappedStatement(ExtApprovalInstanceMapper.class.getName() + ".selectApprovalStatusForUpdate");
        assertEquals("SELECT approval_status FROM " + table + " WHERE id = ? FOR UPDATE",
                statusStatement.getBoundSql(parameters).getSql().replaceAll("\\s+", " ").trim());
        assertTrue(statusStatement.isFlushCacheRequired());
        assertFalse(statusStatement.isUseCache());
    }

    private ApprovalPushParam pushParam(ExecuteTimingEnum timing) {
        return ApprovalPushParam.builder()
                .resourceId("resource-a")
                .formKey("opportunity")
                .orgId("org-a")
                .userId("user-a")
                .executeTimingEnum(timing)
                .build();
    }

    @Test
    void completedAddSignApproverCanViewFinishedApproval() {
        ApprovalInstance instance = new ApprovalInstance();
        instance.setId("instance-1");
        instance.setType("contract");
        instance.setSubmitterId("submitter");
        instance.setApprovalStatus(ApprovalStatus.APPROVED.name());

        ApprovalTask signTask = new ApprovalTask();
        signTask.setInstanceId(instance.getId());
        signTask.setApproverId("sign-approver");
        signTask.setType(ApprovalTaskType.SN.name());
        signTask.setStatus(ApprovalStatus.APPROVED.name());
        when(taskMapper.selectListByLambda(any())).thenAnswer(invocation -> {
            LambdaQueryWrapper<ApprovalTask> wrapper = invocation.getArgument(0);
            return wrapper.getParams().containsValue(instance.getId())
                    && wrapper.getParams().containsValue(signTask.getApproverId()) ? List.of(signTask) : List.of();
        });

        boolean permitted = ReflectionTestUtils.invokeMethod(service, "hasApprovalTaskPermission", instance,
                "sign-approver");

        assertTrue(permitted);
    }

    @Test
    void instanceViewPermissionIncludesHistoricalAddSignTasks() {
        ApprovalInstance instance = instanceForView();
        ApprovalTask signTask = new ApprovalTask();
        signTask.setInstanceId(instance.getId());
        signTask.setApproverId("sign-approver");
        signTask.setType(ApprovalTaskType.SN.name());
        signTask.setStatus(ApprovalStatus.APPROVED.name());
        signTask.setNodeRound(-1);
        when(taskMapper.selectListByLambda(any())).thenAnswer(invocation -> {
            LambdaQueryWrapper<ApprovalTask> wrapper = invocation.getArgument(0);
            assertEquals(2, wrapper.getParams().size());
            return wrapper.getParams().containsValue(instance.getId())
                    && wrapper.getParams().containsValue(signTask.getApproverId()) ? List.of(signTask) : List.of();
        });

        assertTrue(service.hasInstanceViewPermission(instance, "sign-approver", "org-a"));

        verifyNoInteractions(extTaskMapper, dataScopeService, customFormDataService);
    }

    @Test
    void instanceViewPermissionRejectsOtherOrganizationAndMissingFlowVersionBeforeSubmitter() {
        ApprovalInstance instance = instanceForView();
        ApprovalFlowVersion version = new ApprovalFlowVersion();
        version.setOrganizationId("org-b");
        when(flowVersionMapper.selectByPrimaryKey(instance.getFlowVersionId())).thenReturn(version);

        assertFalse(service.hasInstanceViewPermission(instance, instance.getSubmitterId(), "org-a"));

        when(flowVersionMapper.selectByPrimaryKey(instance.getFlowVersionId())).thenReturn(null);
        assertFalse(service.hasInstanceViewPermission(instance, instance.getSubmitterId(), "org-a"));
        verifyNoInteractions(taskMapper, dataScopeService, customFormDataService, extTaskMapper);
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void instanceBusinessPermissionRequiresReadAndOwnerDataScope(boolean dataPermitted) {
        ApprovalInstance instance = instanceForView();
        ResourceAccessContextProvider provider = mock(ResourceAccessContextProvider.class);
        when(provider.getFormType()).thenReturn("contract");
        when(provider.requiresOwner()).thenReturn(true);
        ResourceAccessContext context = new ResourceAccessContext();
        context.setOwnerId("resource-owner");
        when(provider.getAccessContext("resource-a", "org-a")).thenReturn(context);
        when(dataScopeService.hasDataPermission("reader", "org-a", "resource-owner", PermissionConstants.CONTRACT_READ))
                .thenReturn(dataPermitted);

        try (MockedStatic<PermissionUtils> permissions = mockStatic(PermissionUtils.class,
                withSettings().mockMaker(MockMakers.INLINE));
                MockedStatic<CommonBeanFactory> beans = mockStatic(CommonBeanFactory.class,
                        withSettings().mockMaker(MockMakers.INLINE))) {
            permissions.when(() -> PermissionUtils.hasPermission(PermissionConstants.CONTRACT_READ)).thenReturn(true);
            beans.when(() -> CommonBeanFactory.getBeansOfType(ResourceAccessContextProvider.class))
                    .thenReturn(Map.of("contract", provider));

            assertEquals(dataPermitted, service.hasInstanceViewPermission(instance, "reader", "org-a"));
        }
        verify(dataScopeService).hasDataPermission("reader", "org-a", "resource-owner",
                PermissionConstants.CONTRACT_READ);
        verifyNoInteractions(extTaskMapper, customFormDataService);
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void isolatedApprovalUsesIndependentRolePermissionEvenForParticipants(boolean roleRead) {
        ApprovalInstance instance = instanceForView();
        when(extTaskMapper.selectLatestInstanceByResourceId("resource-a")).thenReturn(instance);
        RelatedResourcePermissionService related = mock(RelatedResourcePermissionService.class);
        when(related.isIsolatedData("contract", "resource-a", "reader", "org-a")).thenReturn(true);
        ReflectionTestUtils.setField(service, "relatedResourcePermissionService", related);
        when(resourcePermissions.hasRoleResourcePermission(PermissionConstants.CONTRACT_READ, "resource-a",
                "contract", "reader", "org-a")).thenReturn(roleRead);

        assertEquals(roleRead, service.hasViewPermission("resource-a", "reader", "org-a"));
        assertEquals(roleRead, service.hasInstanceViewPermission(instance, "reader", "org-a"));
        when(extTaskMapper.existsResourceParticipant("resource-a", "reader", "org-a")).thenReturn(true);
        instance.setSubmitterId("reader");
        assertEquals(roleRead, service.hasViewPermission("resource-a", "reader", "org-a"));
        assertEquals(roleRead, service.hasInstanceViewPermission(instance, "reader", "org-a"));
    }

    @Test
    void latestInstanceParticipantDoesNotGainPermissionOnOlderInstance() {
        ApprovalInstance instance = instanceForView();
        ApprovalInstance latest = new ApprovalInstance();
        latest.setId("instance-new");
        latest.setSubmitterId("new-submitter");
        when(extTaskMapper.selectLatestInstanceByResourceId(instance.getResourceId())).thenReturn(latest);

        try (MockedStatic<PermissionUtils> permissions = mockStatic(PermissionUtils.class,
                withSettings().mockMaker(MockMakers.INLINE))) {
            permissions.when(() -> PermissionUtils.hasPermission(PermissionConstants.CONTRACT_READ)).thenReturn(false);
            assertFalse(service.hasInstanceViewPermission(instance, "new-submitter", "org-a"));
        }

        verifyNoInteractions(extTaskMapper, dataScopeService, customFormDataService);
    }

    @Test
    void instanceBusinessPermissionRejectsMissingProviderResourceAndOwner() {
        ApprovalInstance instance = instanceForView();
        ResourceAccessContextProvider provider = mock(ResourceAccessContextProvider.class);
        when(provider.getFormType()).thenReturn("contract");
        when(provider.requiresOwner()).thenReturn(true);
        try (MockedStatic<PermissionUtils> permissions = mockStatic(PermissionUtils.class,
                withSettings().mockMaker(MockMakers.INLINE));
                MockedStatic<CommonBeanFactory> beans = mockStatic(CommonBeanFactory.class,
                        withSettings().mockMaker(MockMakers.INLINE))) {
            permissions.when(() -> PermissionUtils.hasPermission(PermissionConstants.CONTRACT_READ)).thenReturn(true);
            beans.when(() -> CommonBeanFactory.getBeansOfType(ResourceAccessContextProvider.class))
                    .thenReturn(Map.of());
            assertFalse(service.hasInstanceViewPermission(instance, "reader", "org-a"));

            beans.when(() -> CommonBeanFactory.getBeansOfType(ResourceAccessContextProvider.class))
                    .thenReturn(Map.of("contract", provider));
            assertFalse(service.hasInstanceViewPermission(instance, "reader", "org-a"));

            when(provider.getAccessContext("resource-a", "org-a")).thenReturn(new ResourceAccessContext());
            assertFalse(service.hasInstanceViewPermission(instance, "reader", "org-a"));
        }
        verifyNoInteractions(dataScopeService, customFormDataService);
    }

    @ParameterizedTest
    @CsvSource({ "true,true", "false,true", "true,false", "false,false" })
    void customFormInstanceReusesCustomFormDataViewPermission(boolean permitted, boolean isolated) {
        ApprovalInstance instance = instanceForView();
        instance.setType("custom-form-a");
        RelatedResourcePermissionService related = mock(RelatedResourcePermissionService.class);
        when(related.isIsolatedData("custom-form-a", "resource-a", "reader", "org-a")).thenReturn(isolated);
        ReflectionTestUtils.setField(service, "relatedResourcePermissionService", related);
        when(customFormDataService.hasViewPermission("resource-a", "reader", "org-a")).thenReturn(permitted);
        try (MockedStatic<PermissionUtils> permissions = mockStatic(PermissionUtils.class,
                withSettings().mockMaker(MockMakers.INLINE))) {
            permissions.when(() -> PermissionUtils.hasPermission(PermissionConstants.CUSTOM_FORM_READ))
                    .thenReturn(true);
            assertEquals(permitted, service.hasInstanceViewPermission(instance, "reader", "org-a"));
        }
        verify(customFormDataService).hasViewPermission("resource-a", "reader", "org-a");
        verifyNoInteractions(extTaskMapper, dataScopeService);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "协作成员,true,true,org-a,resource-owner,false,true",
            "无协作关系,false,true,org-a,resource-owner,false,false",
            "无查看功能权限,true,false,org-a,resource-owner,false,false",
            "异组织客户,true,true,org-b,resource-owner,false,false",
            "客户不存在,true,true,,resource-owner,false,false",
            "客户无负责人,true,true,org-a,,false,false",
            "关联数据被隔离,true,true,org-a,resource-owner,true,false"
    })
    @SuppressWarnings("unchecked")
    void customerApprovalReadReusesCollaborationWithoutBypassingAccessChecks(String scenario, boolean collaborator,
            boolean readPermitted, String customerOrg, String owner, boolean isolated, boolean expected) {
        ApprovalInstance instance = instanceForView();
        instance.setType("customer");
        instance.setApprovalStatus(ApprovalStatus.REVOKED.name());
        when(extTaskMapper.selectLatestInstanceByResourceId("resource-a")).thenReturn(instance);
        CustomerResourceAccessContextProvider provider = new CustomerResourceAccessContextProvider();
        BaseMapper<Customer> customers = mock(BaseMapper.class);
        BaseMapper<CustomerCollaboration> members = mock(BaseMapper.class);
        ReflectionTestUtils.setField(provider, "customerMapper", customers);
        ReflectionTestUtils.setField(provider, "collaborationMapper", members);
        Customer customer = new Customer();
        customer.setOrganizationId(customerOrg);
        customer.setOwner(owner);
        customer.setApprovalStatus(instance.getApprovalStatus());
        when(customers.selectByPrimaryKey("resource-a")).thenReturn(customerOrg == null ? null : customer);
        when(members.countByExample(any(CustomerCollaboration.class))).thenAnswer(invocation -> {
            CustomerCollaboration query = invocation.getArgument(0);
            assertEquals("resource-a", query.getCustomerId());
            assertEquals("reader", query.getUserId());
            assertNull(query.getExpireTime(), "到期协作仍可读取客户信息");
            return collaborator ? 1L : 0L;
        });
        RelatedResourcePermissionService related = mock(RelatedResourcePermissionService.class);
        when(related.isIsolatedData("customer", "resource-a", "reader", "org-a")).thenReturn(isolated);
        ReflectionTestUtils.setField(service, "relatedResourcePermissionService", related);

        try (MockedStatic<PermissionUtils> permissions = mockStatic(PermissionUtils.class,
                withSettings().mockMaker(MockMakers.INLINE));
                MockedStatic<CommonBeanFactory> beans = mockStatic(CommonBeanFactory.class,
                        withSettings().mockMaker(MockMakers.INLINE))) {
            permissions.when(() -> PermissionUtils.hasPermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ))
                    .thenReturn(readPermitted);
            beans.when(() -> CommonBeanFactory.getBeansOfType(ResourceAccessContextProvider.class))
                    .thenReturn(Map.of("customer", provider));

            assertEquals(expected, service.hasViewPermission("resource-a", "reader", "org-a"), scenario);
            assertEquals(expected, service.hasInstanceViewPermission(instance, "reader", "org-a"), scenario);
            when(extTaskMapper.selectLatestInstanceByResourceId("resource-a")).thenReturn(null);
            assertEquals(expected, service.hasViewPermission("resource-a", "reader", "org-a"), scenario);
        }
    }

    @Test
    void historicalInstanceParticipantGainsViewPermissionWithoutResourceCheck() {
        when(extTaskMapper.existsResourceParticipant("resource-a", "history-approver", "org-a")).thenReturn(true);

        Boolean permitted = ReflectionTestUtils.invokeMethod(service, "hasViewPermission",
                "resource-a", "history-approver", "org-a");

        assertTrue(permitted);
        verify(extTaskMapper).existsResourceParticipant("resource-a", "history-approver", "org-a");
        verifyNoInteractions(dataScopeService, customFormDataService);
    }

    @Test
    void nonParticipantFallsBackToResourceViewPermission() {
        when(extTaskMapper.existsResourceParticipant("resource-a", "reader", "org-a")).thenReturn(false);
        ResourceAccessContextProvider provider = mock(ResourceAccessContextProvider.class);
        when(provider.getFormType()).thenReturn("contract");
        when(provider.requiresOwner()).thenReturn(true);
        ResourceAccessContext context = new ResourceAccessContext();
        context.setOwnerId("resource-owner");
        when(provider.getAccessContext("resource-a", "org-a")).thenReturn(context);
        when(dataScopeService.hasDataPermission("reader", "org-a", "resource-owner", PermissionConstants.CONTRACT_READ))
                .thenReturn(true);

        try (MockedStatic<PermissionUtils> permissions = mockStatic(PermissionUtils.class,
                withSettings().mockMaker(MockMakers.INLINE));
                MockedStatic<CommonBeanFactory> beans = mockStatic(CommonBeanFactory.class,
                        withSettings().mockMaker(MockMakers.INLINE))) {
            permissions.when(() -> PermissionUtils.hasPermission(PermissionConstants.CONTRACT_READ)).thenReturn(true);
            beans.when(() -> CommonBeanFactory.getBeansOfType(ResourceAccessContextProvider.class))
                    .thenReturn(Map.of("contract", provider));

            // 泛型 invokeMethod 的返回值需先落到 Boolean, 否则 assertTrue 会重载到 BooleanSupplier
            Boolean permitted = ReflectionTestUtils.invokeMethod(service, "hasViewPermission",
                    "resource-a", "reader", "org-a");
            assertTrue(permitted);
        }
    }

    @Test
    void resourceParticipantQueryScopesOrganizationAndCoversSubmitterAndAnyHistoricalTask() throws Exception {
        Configuration configuration = new Configuration();
        String resource = ExtApprovalTaskMapper.class.getName().replace('.', '/') + ".xml";
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "找不到 Mapper XML：" + resource);
            new XMLMapperBuilder(in, configuration, resource, configuration.getSqlFragments()).parse();
        }
        Map<String, Object> parameters = Map.of("resourceId", "resource-a", "userId", "user-a",
                "organizationId", "org-a");
        BoundSql sql = configuration
                .getMappedStatement(ExtApprovalTaskMapper.class.getName() + ".existsResourceParticipant")
                .getBoundSql(parameters);

        assertEquals("""
                SELECT EXISTS (
                    SELECT 1
                    FROM approval_instance ai
                    INNER JOIN approval_flow_version afv ON afv.id = ai.flow_version_id
                    WHERE ai.resource_id = ?
                      AND afv.organization_id = ?
                      AND (ai.submitter_id = ?
                           OR EXISTS (
                               SELECT 1
                               FROM approval_task at
                               WHERE at.instance_id = ai.id
                                 AND at.approver_id = ?
                           ))
                )
                """.replaceAll("\\s+", " ").trim(), sql.getSql().replaceAll("\\s+", " ").trim());
        assertEquals(List.of("resourceId", "organizationId", "userId", "userId"),
                sql.getParameterMappings().stream().map(ParameterMapping::getProperty).toList());
        assertEquals("org-a", parameters.get(sql.getParameterMappings().get(1).getProperty()));
    }

    @Test
    void attachmentParticipantQueryScopesAttachmentResourceOrganizationAndInstance() throws Exception {
        Configuration configuration = new Configuration();
        String resource = ExtApprovalTaskMapper.class.getName().replace('.', '/') + ".xml";
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "找不到 Mapper XML：" + resource);
            new XMLMapperBuilder(in, configuration, resource, configuration.getSqlFragments()).parse();
        }
        Map<String, Object> parameters = Map.of("attachmentId", "attachment-a", "resourceId", "resource-a",
                "userId", "user-a", "organizationId", "org-a");
        BoundSql sql = configuration
                .getMappedStatement(ExtApprovalTaskMapper.class.getName() + ".existsAttachmentParticipant")
                .getBoundSql(parameters);

        assertEquals("""
                SELECT EXISTS (
                    SELECT 1
                    FROM approval_instance_attachment a
                    INNER JOIN approval_instance ai ON ai.id = a.instance_id
                    INNER JOIN approval_flow_version afv ON afv.id = ai.flow_version_id
                    WHERE a.attachment_id = ?
                      AND ai.resource_id = ?
                      AND afv.organization_id = ?
                      AND (ai.submitter_id = ?
                           OR EXISTS (
                               SELECT 1
                               FROM approval_task at
                               WHERE at.instance_id = ai.id
                                 AND at.approver_id = ?
                           ))
                )
                """.replaceAll("\\s+", " ").trim(), sql.getSql().replaceAll("\\s+", " ").trim());
        assertEquals(List.of("attachmentId", "resourceId", "organizationId", "userId", "userId"),
                sql.getParameterMappings().stream().map(ParameterMapping::getProperty).toList());
        assertEquals(List.of("attachment-a", "resource-a", "org-a", "user-a", "user-a"),
                sql.getParameterMappings().stream().map(mapping -> parameters.get(mapping.getProperty())).toList());
    }

    private ApprovalInstance instanceForView() {
        ApprovalInstance instance = new ApprovalInstance();
        instance.setId("instance-old");
        instance.setFlowVersionId("version-a");
        instance.setType("contract");
        instance.setResourceId("resource-a");
        instance.setSubmitterId("submitter");
        ApprovalFlowVersion version = new ApprovalFlowVersion();
        version.setId(instance.getFlowVersionId());
        version.setOrganizationId("org-a");
        when(flowVersionMapper.selectByPrimaryKey(instance.getFlowVersionId())).thenReturn(version);
        return instance;
    }
}
