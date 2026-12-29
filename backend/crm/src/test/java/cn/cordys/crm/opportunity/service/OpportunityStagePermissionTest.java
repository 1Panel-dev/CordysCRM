package cn.cordys.crm.opportunity.service;

import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.dto.BatchUpdateDbParam;
import cn.cordys.common.dto.stage.StageSortRequest;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.opportunity.domain.Opportunity;
import cn.cordys.crm.opportunity.dto.request.OpportunityStageRequest;
import cn.cordys.crm.opportunity.dto.response.OpportunityStageResponse;
import cn.cordys.crm.opportunity.mapper.ExtOpportunityMapper;
import cn.cordys.crm.opportunity.mapper.ExtOpportunityStageConfigMapper;
import cn.cordys.crm.system.dto.field.DateTimeField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.StageAdvancedConfigService;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OpportunityStagePermissionTest {
    private final OpportunityService service = new OpportunityService();
    @SuppressWarnings("unchecked")
    private final BaseMapper<Opportunity> mapper = mock(BaseMapper.class);
    private final DataScopeService dataScope = mock(DataScopeService.class);
    private final ExtOpportunityStageConfigMapper stages = mock(ExtOpportunityStageConfigMapper.class);
    private final ExtOpportunityMapper extMapper = mock(ExtOpportunityMapper.class);
    private final StageAdvancedConfigService stageAdvancedConfigService = mock(StageAdvancedConfigService.class);
    private final Opportunity opportunity = new Opportunity();
    private final OpportunityStageRequest request = new OpportunityStageRequest();
    private MockedStatic<PermissionUtils> permissions;
    private MockedStatic<Translator> translator;
    private final OpportunityFieldService opportunityFieldService = mock(OpportunityFieldService.class);
    private final StatisticFieldService statistics = mock(StatisticFieldService.class);
    private final BaseService baseService = mock(BaseService.class);
    private final ModuleFormCacheService moduleFormCacheService = mock(ModuleFormCacheService.class);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "opportunityMapper", mapper);
        ReflectionTestUtils.setField(service, "dataScopeService", dataScope);
        ReflectionTestUtils.setField(service, "extOpportunityStageConfigMapper", stages);
        ReflectionTestUtils.setField(service, "extOpportunityMapper", extMapper);
        ReflectionTestUtils.setField(service, "stageAdvancedConfigService", stageAdvancedConfigService);
        ReflectionTestUtils.setField(service, "opportunityFieldService", opportunityFieldService);
        ReflectionTestUtils.setField(service, "statisticFieldService", statistics);
        ReflectionTestUtils.setField(service, "baseService", baseService);
        ReflectionTestUtils.setField(service, "moduleFormCacheService", moduleFormCacheService);
        ReflectionTestUtils.setField(service, "commonNoticeSendService", mock(CommonNoticeSendService.class));
        permissions = mockStatic(PermissionUtils.class);
        translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0));
        permissions.when(() -> PermissionUtils.hasPermission(PermissionConstants.OPPORTUNITY_MANAGEMENT_UPDATE))
                .thenReturn(true);
        opportunity.setId("test-opportunity");
        opportunity.setOrganizationId("test-org");
        opportunity.setOwner("sales-user");
        opportunity.setStage("CREATE");
        request.setId(opportunity.getId());
        request.setStage("SUCCESS");
        when(mapper.selectByPrimaryKey(request.getId())).thenReturn(opportunity);
        when(dataScope.hasDataPermission("sales-user", "test-org", "sales-user",
                PermissionConstants.OPPORTUNITY_MANAGEMENT_UPDATE)).thenReturn(true);
        allowStage("SUCCESS", "END", "100");
        OperationLogContext.putEmptySpan();
    }

    private void allowStage(String id, String type, String rate) {
        OpportunityStageResponse stage = new OpportunityStageResponse();
        stage.setId(id);
        stage.setName(id);
        stage.setType(type);
        stage.setRate(rate);
        when(stages.getStageConfigList("test-org")).thenReturn(List.of(stage));
        when(stageAdvancedConfigService.checkStage("CREATE", id, FormKey.OPPORTUNITY.getKey())).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        OperationLogContext.clear();
        translator.close();
        permissions.close();
    }

    @Test
    void selfScopeCannotUpdateAnotherOwnersOpportunity() {
        opportunity.setOwner("other-sales-user");
        assertThrows(GenericException.class, () -> service.updateStage(request, "sales-user", "test-org"));
        verify(mapper, never()).update(any(Opportunity.class));
        verifyNoInteractions(stages, extMapper);
    }

    @Test
    void crossOrganizationIsDeniedEvenForAnAllowedOwner() {
        opportunity.setOrganizationId("other-org");
        assertThrows(GenericException.class, () -> service.updateStage(request, "sales-user", "test-org"));
        verify(mapper, never()).update(any(Opportunity.class));
        verifyNoInteractions(dataScope, stages, extMapper);
    }

    @Test
    void anonymousCallerIsDeniedBeforeLoadingOpportunity() {
        assertThrows(GenericException.class, () -> service.updateStage(request, null, "test-org"));
        verifyNoInteractions(mapper, dataScope, stages, extMapper);
    }

    @Test
    void resignPermissionAloneDoesNotGrantUpdateAccess() {
        permissions.when(() -> PermissionUtils.hasPermission(PermissionConstants.OPPORTUNITY_MANAGEMENT_UPDATE))
                .thenReturn(false);
        permissions.when(() -> PermissionUtils.hasPermission(PermissionConstants.OPPORTUNITY_MANAGEMENT_RESIGN))
                .thenReturn(true);
        assertThrows(GenericException.class, () -> service.updateStage(request, "sales-user", "test-org"));
        verifyNoInteractions(mapper, dataScope, stages, extMapper);
    }

    @Test
    void unknownStageIsRejectedBeforeWriting() {
        request.setStage("unknown-stage");
        assertThrows(GenericException.class, () -> service.updateStage(request, "sales-user", "test-org"));
        verify(mapper, never()).update(any(Opportunity.class));
        verifyNoInteractions(extMapper);
    }

    @Test
    void ownerCanWinOpportunity() {
        var ids = List.of(opportunity.getId());
        var scope = new StatisticFieldService.StatisticHostScope(FormKey.OPPORTUNITY.getKey(), "test-org", List.of());
        when(statistics.captureRelatedHosts(FormKey.OPPORTUNITY.getKey(), ids, "test-org")).thenReturn(scope);
        service.updateStage(request, "sales-user", "test-org");
        verify(statistics).refreshAfterRelatedChange(scope, ids);
        ArgumentCaptor<Opportunity> saved = ArgumentCaptor.forClass(Opportunity.class);
        verify(mapper).update(saved.capture());
        assertEquals("SUCCESS", saved.getValue().getStage());
        assertEquals("CREATE", saved.getValue().getLastStage());
        assertNotNull(saved.getValue().getActualEndTime());
    }

    @Test
    void disallowedTransitionDoesNotWriteOpportunity() {
        when(stageAdvancedConfigService.checkStage("CREATE", "SUCCESS", FormKey.OPPORTUNITY.getKey()))
                .thenReturn(false);
        assertThrows(GenericException.class, () -> service.updateStage(request, "sales-user", "test-org"));
        verify(mapper, never()).update(any(Opportunity.class));
        verifyNoInteractions(extMapper);
    }

    @Test
    void dataScopeCanAuthorizeAnotherOwner() {
        opportunity.setOwner("team-member");
        when(dataScope.hasDataPermission("sales-user", "test-org", "team-member",
                PermissionConstants.OPPORTUNITY_MANAGEMENT_UPDATE)).thenReturn(true);
        service.updateStage(request, "sales-user", "test-org");
        verify(mapper).update(any(Opportunity.class));
    }

    @Test
    void dragAcrossStagesGoesThroughTheApprovalEntryPoint() {
        try (MockedStatic<CommonBeanFactory> beanFactory = mockStatic(CommonBeanFactory.class)) {
            beanFactory.when(() -> CommonBeanFactory.getBean(OpportunityService.class)).thenReturn(service);
            service.sort(sortRequest("SUCCESS"), "sales-user");

            beanFactory.verify(() -> CommonBeanFactory.getBean(OpportunityService.class));
        }
        ArgumentCaptor<Opportunity> saved = ArgumentCaptor.forClass(Opportunity.class);
        verify(mapper).updateById(saved.capture());
        assertEquals("SUCCESS", saved.getValue().getStage());
        assertEquals("CREATE", saved.getValue().getLastStage());
        assertNotNull(saved.getValue().getActualEndTime());
    }

    @Test
    void movingToConfiguredLossRecordsEndTimeForBothEntryPoints() {
        allowStage("lost-in-org", "END", "0");
        request.setStage("lost-in-org");
        request.setFailureReason("budget");
        service.updateStage(request, "sales-user", "test-org");
        service.sortWithApproval(sortRequest("lost-in-org"), "sales-user");

        ArgumentCaptor<Opportunity> saved = ArgumentCaptor.forClass(Opportunity.class);
        verify(mapper).update(saved.capture());
        assertNotNull(saved.getValue().getActualEndTime());
        assertEquals("budget", saved.getValue().getFailureReason());
        verify(mapper).updateById(saved.capture());
        assertNotNull(saved.getValue().getActualEndTime());
    }

    @Test
    void dragToOngoingStageDoesNotRecordEndTimeEvenAtFullRate() {
        allowStage("negotiating", "AFOOT", "100");
        service.sortWithApproval(sortRequest("negotiating"), "sales-user");

        ArgumentCaptor<Opportunity> saved = ArgumentCaptor.forClass(Opportunity.class);
        verify(mapper).updateById(saved.capture());
        assertNull(saved.getValue().getActualEndTime());
    }

    @Test
    void dragAppliesExplicitEndTimeAfterTheStageDefaultInTheOpportunityOrganization() {
        ReflectionTestUtils.setField(service, "opportunityFieldService", new OpportunityFieldService());
        DateTimeField field = new DateTimeField();
        field.setId("closed-at");
        field.setType("DATE_TIME");
        field.setBusinessKey("actualEndTime");
        ModuleFormConfigDTO form = new ModuleFormConfigDTO();
        form.setFields(List.of(field));
        when(moduleFormCacheService.getBusinessFormConfig(FormKey.OPPORTUNITY.getKey(), "test-org")).thenReturn(form);
        StageSortRequest drag = sortRequest("SUCCESS");
        drag.setFields(List.of(new BaseModuleFieldValue(field.getId(), 1700000000123L)));

        service.sortWithApproval(drag, "sales-user");

        var writes = inOrder(mapper, extMapper);
        writes.verify(mapper).updateById(any(Opportunity.class));
        ArgumentCaptor<BatchUpdateDbParam> saved = ArgumentCaptor.forClass(BatchUpdateDbParam.class);
        writes.verify(extMapper).batchUpdate(saved.capture());
        assertEquals(List.of(opportunity.getId()), saved.getValue().getIds());
        assertEquals("actualEndTime", saved.getValue().getFieldName());
        assertEquals(1700000000123L, saved.getValue().getFieldValue());
    }

    @Test
    void dragCannotCloseWhenStageTransitionIsDisallowed() {
        when(stageAdvancedConfigService.checkStage("CREATE", "SUCCESS", FormKey.OPPORTUNITY.getKey()))
                .thenReturn(false);
        StageSortRequest drag = dragToNode("test-org", "SUCCESS");
        assertThrows(GenericException.class, () -> service.sortWithApproval(drag, "sales-user"));
        verify(mapper, never()).updateById(any(Opportunity.class));
        verifyNoInteractions(extMapper);
    }

    @ParameterizedTest
    @CsvSource({ ",", "other-org, SUCCESS", "test-org, CREATE" })
    void invalidDropNodeCannotMoveTheTargetColumn(String orgId, String stage) {
        StageSortRequest drag = dragToNode(orgId, stage);
        assertThrows(GenericException.class, () -> service.sortWithApproval(drag, "sales-user"));
        verify(mapper, never()).updateById(any(Opportunity.class));
        verifyNoInteractions(extMapper);
    }

    @ParameterizedTest
    @CsvSource({ "-1, 91", "1, 90" })
    void validDropShiftsOnlyTheTargetStageInTheCurrentOrganization(int direction, long expectedPosition) {
        StageSortRequest drag = dragToNode("test-org", "SUCCESS");
        drag.setDropPosition(direction);

        service.sortWithApproval(drag, "sales-user");

        var writes = inOrder(extMapper, mapper);
        if (direction == -1) {
            writes.verify(extMapper).moveUpStageOpportunity(90L, "SUCCESS", 1L, "test-org");
        } else {
            writes.verify(extMapper).moveDownStageOpportunity(90L, "SUCCESS", 1L, "test-org");
        }
        var saved = ArgumentCaptor.forClass(Opportunity.class);
        writes.verify(mapper).updateById(saved.capture());
        assertEquals(expectedPosition, saved.getValue().getPos());
        assertNotNull(saved.getValue().getActualEndTime());
    }

    private StageSortRequest dragToNode(String orgId, String stage) {
        StageSortRequest drag = sortRequest("SUCCESS");
        drag.setDropNodeId("target");
        drag.setDropPosition(1);
        if (orgId != null) {
            Opportunity node = new Opportunity();
            node.setOrganizationId(orgId);
            node.setStage(stage);
            node.setPos(90L);
            when(mapper.selectByPrimaryKey(drag.getDropNodeId())).thenReturn(node);
        }
        return drag;
    }

    @ParameterizedTest
    @ValueSource(strings = { "CREATE", "SUCCESS" })
    void dragInsideTheSameStageOnlySorts(String stage) {
        opportunity.setStage(stage);
        when(stageAdvancedConfigService.checkStage(stage, stage, FormKey.OPPORTUNITY.getKey()))
                .thenReturn(true);
        try (MockedStatic<CommonBeanFactory> beanFactory = mockStatic(CommonBeanFactory.class)) {
            service.sort(sortRequest(stage), "sales-user");

            beanFactory.verifyNoInteractions();
        }
        ArgumentCaptor<Opportunity> saved = ArgumentCaptor.forClass(Opportunity.class);
        verify(mapper).updateById(saved.capture());
        assertEquals(stage, saved.getValue().getStage());
        assertNull(saved.getValue().getActualEndTime());
    }

    private StageSortRequest sortRequest(String stage) {
        StageSortRequest sortRequest = new StageSortRequest();
        sortRequest.setDragNodeId(opportunity.getId());
        sortRequest.setStage(stage);
        return sortRequest;
    }
}
