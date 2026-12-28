package cn.cordys.crm.follow.service;

import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.base.TestUidGenerators;
import cn.cordys.crm.customer.constants.CustomerCollaborationType;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.domain.CustomerCollaboration;
import cn.cordys.crm.customer.service.CustomerCollaborationService;
import cn.cordys.crm.follow.domain.FollowUpRecord;
import cn.cordys.crm.follow.dto.request.FollowUpRecordAddRequest;
import cn.cordys.crm.follow.dto.request.FollowUpRecordUpdateRequest;
import cn.cordys.crm.follow.mapper.ExtFollowUpRecordMapper;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.opportunity.domain.Opportunity;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.EntityTableMapper;
import cn.cordys.security.SessionUtils;
import org.apache.ibatis.scripting.xmltags.XMLLanguageDriver;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.BeanUtils;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class FollowUpRecordAddPermissionTest {
    private static final String USER = "user-a";
    private static final String ORG = "org-a";
    private static final String CUSTOMER = "customer-a";
    private static final String LEAD = "clue-a";
    private static final String OPPORTUNITY = "opportunity-a";

    private final FollowUpRecordService service = new FollowUpRecordService();
    private final DataScopeService dataScope = mock(DataScopeService.class);
    private final CustomerCollaborationService collaborations = mock(CustomerCollaborationService.class);
    private final BaseMapper<FollowUpRecord> records = mock(BaseMapper.class);
    private final ExtFollowUpRecordMapper queries = mock(ExtFollowUpRecordMapper.class);
    private FollowUpRecord inserted;
    private final FollowUpRecord updated = new FollowUpRecord();
    private final BaseMapper<Customer> customers = mock(BaseMapper.class);
    private final BaseMapper<Lead> leads = mock(BaseMapper.class);
    private final BaseMapper<Opportunity> opportunities = mock(BaseMapper.class);
    private final FollowUpRecordFieldService fields = mock(FollowUpRecordFieldService.class);
    private final FollowUpPlanService planService = mock(FollowUpPlanService.class);
    private final StatisticFieldService statistics = mock(StatisticFieldService.class);
    private final CommonNoticeSendService notices = mock(CommonNoticeSendService.class);

    @BeforeEach
    void configureDependencies() {
        ReflectionTestUtils.setField(service, "dataScopeService", dataScope);
        ReflectionTestUtils.setField(service, "customerCollaborationService", collaborations);
        ReflectionTestUtils.setField(service, BaseFollowUpService.class, "customerMapper", customers, null);
        ReflectionTestUtils.setField(service, "followUpRecordMapper", records);
        ReflectionTestUtils.setField(service, "extFollowUpRecordMapper", queries);
        ReflectionTestUtils.setField(service, "customerMapper", customers);
        ReflectionTestUtils.setField(service, "leadMapper", leads);
        ReflectionTestUtils.setField(service, "opportunityMapper", opportunities);
        ReflectionTestUtils.setField(service, "followUpRecordFieldService", fields);
        ReflectionTestUtils.setField(service, "followUpPlanService", planService);
        ReflectionTestUtils.setField(service, "statisticFieldService", statistics);
        ReflectionTestUtils.setField(service, "commonNoticeSendService", notices);
        ReflectionTestUtils.setField(service, "baseService", mock(BaseService.class));
        // 默认只有本次插入的记录，补录用例再为关联资源单独指定时间更晚的记录。
        when(records.insert(any())).thenAnswer(call -> {
            inserted = call.getArgument(0);
            return 1;
        });
        // 服务在写完后会为日志补回省略的时间，绑定断言须以调用 Mapper 时的字段为准。
        when(records.update(any())).thenAnswer(call -> {
            BeanUtils.copyProperties(call.getArgument(0), updated);
            return 1;
        });
        when(queries.selectRecord(CUSTOMER, null, null, ORG, "CUSTOMER")).thenAnswer(call -> inserted);
        when(queries.selectRecord(null, OPPORTUNITY, null, ORG, "CUSTOMER")).thenAnswer(call -> inserted);
        when(queries.selectRecord(null, null, LEAD, ORG, "CLUE")).thenAnswer(call -> inserted);
    }

    @ParameterizedTest
    @CsvSource({ "other-user,org-a,false", "user-a,other-org,false", "user-a,org-a,true" })
    void rejectsCustomerWithoutWriteAccess(String owner, String orgId, boolean sharedPool) {
        FollowUpRecordAddRequest request = customerRequest();
        request.setOwner(USER);
        stubCustomer(owner, orgId, sharedPool);

        assertForbiddenBeforeWrites(request);
    }

    @Test
    void rejectsReadOnlyCollaboratorForAnotherUsersCustomer() {
        stubCustomer("other-user", ORG, false);
        stubCollaboration(CustomerCollaborationType.READ_ONLY);

        assertForbiddenBeforeWrites(customerRequest());
    }

    @Test
    void rejectsLeadOutsideRoleScopeEvenWhenCustomerIsOwnedByCurrentUser() {
        FollowUpRecordAddRequest request = customerRequest();
        request.setClueId(LEAD);
        stubCustomer(USER, ORG, false);
        stubLead("other-user");

        assertForbiddenBeforeWrites(request);
    }

    @Test
    void rejectsOpportunityOutsideRoleScopeEvenWhenCustomerIsOwnedByCurrentUser() {
        FollowUpRecordAddRequest request = customerRequest();
        request.setOpportunityId(OPPORTUNITY);
        stubCustomer(USER, ORG, false);
        stubOpportunity("other-user", CUSTOMER);

        assertForbiddenBeforeWrites(request);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", CUSTOMER })
    void addsRecordForOwnedOpportunityWithReadOnlyCustomer(String customerId) {
        FollowUpRecordAddRequest request = customerRequest();
        request.setCustomerId(customerId);
        request.setOpportunityId(OPPORTUNITY);
        stubOpportunity(USER, CUSTOMER);
        stubCustomer("other-user", ORG, false);
        stubCollaboration(CustomerCollaborationType.READ_ONLY);

        assertRecordAdded(request);
        verifyNoInteractions(collaborations);
    }

    @ParameterizedTest
    @CsvSource({ "user-a,", "user-a,''", "admin," })
    void addsRecordForOpportunityWithoutCustomer(String userId, String boundCustomerId) {
        FollowUpRecordAddRequest request = customerRequest();
        request.setCustomerId("");
        request.setOpportunityId(OPPORTUNITY);
        request.setContactId("contact-a");
        stubOpportunity(USER, boundCustomerId);

        try (var beans = mockStatic(CommonBeanFactory.class);
                var ids = TestUidGenerators.mockIds(beans);
                var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            ids.when(IDGenerator::nextStr).thenReturn("record-a");
            FollowUpRecord result = service.add(request, userId, ORG);

            assertEquals(OPPORTUNITY, result.getOpportunityId());
            assertNull(result.getCustomerId());
            assertNull(result.getContactId());
            verify(records).insert(result);
            verify(opportunities).update(argThat(opportunity -> OPPORTUNITY.equals(opportunity.getId())));
            verifyNoInteractions(customers, collaborations);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "other-customer")
    void preservesSelectedCustomerForOwnedOpportunity(String boundCustomerId) {
        FollowUpRecordAddRequest request = customerRequest();
        request.setOpportunityId(OPPORTUNITY);
        stubOpportunity(USER, boundCustomerId);
        stubCustomer(USER, ORG, false);

        FollowUpRecord result = assertRecordAdded(request);

        assertEquals(CUSTOMER, result.getCustomerId());
        verify(customers).update(argThat(customer -> CUSTOMER.equals(customer.getId())));
        verify(opportunities).update(argThat(opportunity -> OPPORTUNITY.equals(opportunity.getId())
                && opportunity.getCustomerId() == null));
    }

    @ParameterizedTest
    @CsvSource({ "user-a,other-org", "other-user,org-a" })
    void rejectsSelectedCustomerOutsideWriteScopeForUnboundOpportunity(String owner, String orgId) {
        FollowUpRecordAddRequest request = customerRequest();
        request.setOpportunityId(OPPORTUNITY);
        stubOpportunity(USER, null);
        stubCustomer(owner, orgId, false);

        assertForbiddenBeforeWrites(request);
    }

    @Test
    void rejectsCrossOrganizationCustomerForOwnedOpportunity() {
        FollowUpRecordAddRequest request = customerRequest();
        request.setOpportunityId(OPPORTUNITY);
        stubOpportunity(USER, CUSTOMER);
        stubCustomer(USER, "other-org", false);

        assertForbiddenBeforeWrites(request);
    }

    @ParameterizedTest
    @ValueSource(strings = { "", CUSTOMER })
    void rejectsMissingRelatedResource(String customerId) {
        FollowUpRecordAddRequest request = customerRequest();
        request.setCustomerId(customerId);

        assertForbiddenBeforeWrites(request);
    }

    @ParameterizedTest
    @ValueSource(strings = { "COLLABORATION", "JOINT_FOLLOW" })
    void addsRecordForWritableCollaboratingCustomer(String collaborationType) {
        stubCustomer("other-user", ORG, false);
        stubCollaboration(CustomerCollaborationType.valueOf(collaborationType));

        assertRecordAdded(customerRequest());
    }

    @Test
    void rejectsReadOnlyCollaboratorEvenWithCustomerRoleScope() {
        FollowUpRecordAddRequest request = customerRequest();
        request.setOwner("assigned-user");
        stubCustomer("other-user", ORG, false);
        stubCollaboration(CustomerCollaborationType.READ_ONLY);
        when(dataScope.hasDataPermission(USER, ORG, "other-user", PermissionConstants.CUSTOMER_MANAGEMENT_READ))
                .thenReturn(true);

        assertForbiddenBeforeWrites(request);
    }

    @Test
    void rejectsConversionBeforeRecordWritesIfPlanCannotBeUpdated() {
        FollowUpRecordAddRequest request = customerRequest();
        request.setSourcePlanId("plan-a");
        stubCustomer(USER, ORG, false);
        doThrow(new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR))
                .when(planService).markConverted("plan-a", USER, ORG);

        assertForbiddenBeforeWrites(request);
    }

    @Test
    void createsRecordWhenPlanCanBeConverted() {
        FollowUpRecordAddRequest request = customerRequest();
        request.setSourcePlanId("plan-a");
        stubCustomer(USER, ORG, false);

        assertRecordAdded(request);
        verify(planService).markConverted("plan-a", USER, ORG);
    }

    @Test
    void canAddForLeadInRoleScope() {
        FollowUpRecordAddRequest request = new FollowUpRecordAddRequest();
        request.setType("CLUE");
        request.setClueId(LEAD);
        stubLead("other-user");
        when(dataScope.hasDataPermission(USER, ORG, "other-user", PermissionConstants.LEAD_MANAGEMENT_READ))
                .thenReturn(true);

        assertRecordAdded(request);
    }

    @Test
    void canAddForOpportunityInRoleScope() {
        FollowUpRecordAddRequest request = customerRequest();
        request.setOpportunityId(OPPORTUNITY);
        stubOpportunity("other-user", CUSTOMER);
        stubCustomer("another-customer-owner", ORG, false);
        when(dataScope.hasDataPermission(USER, ORG, "other-user", PermissionConstants.OPPORTUNITY_MANAGEMENT_READ))
                .thenReturn(true);

        assertRecordAdded(request);
    }

    @ParameterizedTest
    @CsvSource({ "CUSTOMER,", "CLUE,", "CUSTOMER,assigned-user", "CLUE,assigned-user" })
    void addsRecordForMyRelatedResources(String type, String owner) {
        FollowUpRecordAddRequest request = new FollowUpRecordAddRequest();
        request.setType(type);
        request.setOwner(owner);
        request.setFollowTime(123456789L);
        if ("CUSTOMER".equals(type)) {
            request.setCustomerId(CUSTOMER);
            request.setOpportunityId(OPPORTUNITY);
            stubCustomer(USER, ORG, false);
            stubOpportunity(USER, CUSTOMER);
        } else {
            request.setClueId(LEAD);
            stubLead(USER);
        }

        FollowUpRecord record = assertRecordAdded(request);
        if ("CUSTOMER".equals(type)) {
            verify(customers).update(argThat(customer -> CUSTOMER.equals(customer.getId())
                    && record.getOwner().equals(customer.getFollower())
                    && request.getFollowTime().equals(customer.getFollowTime())));
            verify(opportunities).update(argThat(opportunity -> OPPORTUNITY.equals(opportunity.getId())
                    && record.getOwner().equals(opportunity.getFollower())
                    && request.getFollowTime().equals(opportunity.getFollowTime())));
        } else {
            verify(leads).update(argThat(lead -> LEAD.equals(lead.getId())
                    && record.getOwner().equals(lead.getFollower())
                    && request.getFollowTime().equals(lead.getFollowTime())));
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = 1000L)
    void earlierOrUndatedRecordCannotReplaceTheCustomersMoreRecentFollowUp(Long followTime) {
        var request = customerRequest();
        request.setOpportunityId(OPPORTUNITY);
        request.setFollowTime(followTime);
        stubCustomer(USER, ORG, false);
        stubOpportunity(USER, CUSTOMER);
        var latest = new FollowUpRecord();
        latest.setCustomerId(CUSTOMER);
        latest.setOwner("other-user");
        latest.setFollowTime(2000L);
        when(queries.selectRecord(CUSTOMER, null, null, ORG, "CUSTOMER")).thenReturn(latest);

        assertRecordAdded(request);

        verify(customers).update(argThat(customer -> CUSTOMER.equals(customer.getId())
                && latest.getOwner().equals(customer.getFollower())
                && latest.getFollowTime().equals(customer.getFollowTime())));
        verify(opportunities).update(argThat(opportunity -> OPPORTUNITY.equals(opportunity.getId())
                && USER.equals(opportunity.getFollower())));
    }

    @Test
    void reschedulingALeadFollowUpUsesItsPersistedLinkAndTheNextLatestOwner() {
        var existing = new FollowUpRecord();
        existing.setId("record-a");
        existing.setOrganizationId(ORG);
        existing.setType("CLUE");
        existing.setClueId(LEAD);
        existing.setOwner(USER);
        existing.setFollowTime(3000L);
        when(records.selectByPrimaryKey(existing.getId())).thenReturn(existing);
        var latest = new FollowUpRecord();
        latest.setClueId(LEAD);
        latest.setOwner("other-user");
        latest.setFollowTime(2000L);
        when(queries.selectRecord(null, null, LEAD, ORG, "CLUE")).thenReturn(latest);
        var request = new FollowUpRecordUpdateRequest();
        request.setId(existing.getId());
        request.setType(existing.getType());
        request.setFollowTime(1000L);

        try (var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            service.update(request, USER, ORG);
        }

        verify(leads).update(argThat(lead -> LEAD.equals(lead.getId())
                && latest.getOwner().equals(lead.getFollower())
                && latest.getFollowTime().equals(lead.getFollowTime())));
        verifyNoInteractions(customers, opportunities);
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void editingOnlyFollowUpContentDoesNotWriteCustomerSummary(boolean includeUnchangedFields) {
        FollowUpRecord existing = new FollowUpRecord();
        existing.setId("record-a");
        existing.setType("CUSTOMER");
        existing.setCustomerId(CUSTOMER);
        existing.setOwner(USER);
        existing.setFollowTime(123456789L);
        when(records.selectByPrimaryKey(existing.getId())).thenReturn(existing);
        FollowUpRecordUpdateRequest request = new FollowUpRecordUpdateRequest();
        request.setId(existing.getId());
        request.setType(existing.getType());
        request.setCustomerId(CUSTOMER);
        request.setContent("客户已确认下周演示");
        if (includeUnchangedFields) {
            request.setOwner(USER);
            request.setFollowTime(existing.getFollowTime());
        }

        try (var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            service.update(request, USER, ORG);
        }

        verify(records).update(argThat(record -> existing.getId().equals(record.getId())
                && request.getContent().equals(record.getContent())));
        verify(customers, never()).update(any());
        verifyNoInteractions(queries);
    }

    @Test
    void clearingOnlyTheDateRestoresTheSummaryAfterKeepingTheUndatedRecord() {
        var old = new FollowUpRecord();
        old.setId("record-a");
        old.setOrganizationId(ORG);
        old.setType("CUSTOMER");
        old.setCustomerId(CUSTOMER);
        old.setOwner(USER);
        old.setFollowTime(123456789L);
        when(records.selectByPrimaryKey(old.getId())).thenReturn(old);
        var request = new FollowUpRecordUpdateRequest();
        request.setId(old.getId());
        request.setType(old.getType());
        request.setClearFields(Set.of("followTime"));

        try (var translator = mockStatic(Translator.class, call -> call.getArgument(0))) {
            service.update(request, USER, ORG);
        }

        var writes = inOrder(queries);
        writes.verify(queries).clearFollowTime(old.getId());
        writes.verify(queries).restoreCustomerIfLatest(old);
        verify(records, never()).deleteByIds(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void movingACustomerFollowUpRestoresThePreviousCustomerAndRefreshesTheNewOne(boolean clearTime) {
        var old = linkedRecord("CUSTOMER", "old-customer", null);
        var saved = linkedRecord("CUSTOMER", CUSTOMER, null);
        var request = moveRequest(old);
        request.setCustomerId(CUSTOMER);
        if (clearTime) {
            request.setClearFields(Set.of("followTime"));
            saved.setFollowTime(null);
        }
        stubCustomer(USER, ORG, false);
        when(records.selectByPrimaryKey(old.getId())).thenReturn(old, saved);
        when(queries.selectRecord(CUSTOMER, null, null, ORG, "CUSTOMER")).thenReturn(saved);

        try (var translator = mockStatic(Translator.class, call -> call.getArgument(0))) {
            service.update(request, USER, ORG);
        }

        var writes = inOrder(records, queries, customers);
        writes.verify(records).update(argThat(record -> CUSTOMER.equals(record.getCustomerId())));
        if (clearTime) {
            writes.verify(queries).clearFollowTime(old.getId());
        }
        writes.verify(queries).restoreCustomerIfLatest(old);
        writes.verify(customers).update(argThat(customer -> CUSTOMER.equals(customer.getId())
                && USER.equals(customer.getFollower())
                && Objects.equals(saved.getFollowTime(), customer.getFollowTime())));
    }

    @Test
    void changingOnlyTheOpportunityDoesNotRewriteTheUnchangedCustomer() {
        var old = linkedRecord("CUSTOMER", CUSTOMER, "old-opportunity");
        var saved = linkedRecord("CUSTOMER", CUSTOMER, OPPORTUNITY);
        var request = moveRequest(old);
        request.setOpportunityId(OPPORTUNITY);
        stubCustomer(USER, ORG, false);
        stubOpportunity(USER, CUSTOMER);
        when(records.selectByPrimaryKey(old.getId())).thenReturn(old, saved);
        when(queries.selectRecord(null, OPPORTUNITY, null, ORG, "CUSTOMER")).thenReturn(saved);

        try (var translator = mockStatic(Translator.class, call -> call.getArgument(0))) {
            service.update(request, USER, ORG);
        }

        verify(queries).restoreOpportunityIfLatest(argThat(record -> ORG.equals(record.getOrganizationId())
                && old.getOpportunityId().equals(record.getOpportunityId())
                && old.getFollowTime().equals(record.getFollowTime()) && USER.equals(record.getOwner())));
        verify(opportunities).update(argThat(opportunity -> OPPORTUNITY.equals(opportunity.getId())
                && old.getFollowTime().equals(opportunity.getFollowTime())));
        verify(queries, never()).restoreCustomerIfLatest(any());
        verify(queries, never()).selectRecord(CUSTOMER, null, null, ORG, "CUSTOMER");
        verify(customers, never()).update(any());
    }

    @ParameterizedTest
    @CsvSource({ "user-a,other-org", "other-user,org-a" })
    void rejectsUnauthorizedReassignmentBeforeWritingTheRecord(String owner, String orgId) {
        var old = linkedRecord("CUSTOMER", "old-customer", null);
        var request = moveRequest(old);
        request.setCustomerId(CUSTOMER);
        stubCustomer(owner, orgId, false);
        when(records.selectByPrimaryKey(old.getId())).thenReturn(old);

        var error = assertThrows(GenericException.class, () -> service.update(request, USER, ORG));

        assertEquals(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR, error.getErrorCode());
        verify(records, never()).update(any());
        verifyNoInteractions(queries, fields, statistics, notices);
        verify(customers, never()).update(any());
    }

    @ParameterizedTest
    @NullAndEmptySource
    void changingFromCustomerToLeadRestoresBothPreviousRelations(String inactiveId) {
        var old = linkedRecord("CUSTOMER", CUSTOMER, OPPORTUNITY);
        old.setContactId("old-contact");
        var saved = linkedRecord("CLUE", "", "");
        saved.setClueId(LEAD);
        var request = moveRequest(old);
        request.setType("CLUE");
        request.setClueId(LEAD);
        request.setCustomerId(inactiveId);
        request.setOpportunityId(inactiveId);
        request.setContactId(inactiveId);
        stubLead(USER);
        when(records.selectByPrimaryKey(old.getId())).thenReturn(old, saved);
        when(queries.selectRecord(null, null, LEAD, ORG, "CLUE")).thenReturn(saved);

        try (var translator = mockStatic(Translator.class, call -> call.getArgument(0))) {
            service.update(request, USER, ORG);
        }

        assertEquals("", updated.getCustomerId());
        assertEquals("", updated.getOpportunityId());
        assertEquals("", updated.getContactId());
        assertEquals(LEAD, updated.getClueId());
        assertTrue(boundFields().containsAll(List.of("customerId", "opportunityId", "contactId", "clueId")));
        verify(queries).restoreCustomerIfLatest(old);
        verify(queries).restoreOpportunityIfLatest(old);
        verify(leads).update(argThat(lead -> LEAD.equals(lead.getId()) && USER.equals(lead.getFollower())));
    }

    @Test
    void movingToCustomerClearsTheOldLeadEvenIfTheClientEchoesIt() {
        var old = linkedRecord("CLUE", null, null);
        old.setClueId(LEAD);
        var saved = linkedRecord("CUSTOMER", CUSTOMER, null);
        var request = moveRequest(old);
        request.setType("CUSTOMER");
        request.setCustomerId(CUSTOMER);
        request.setClueId(LEAD);
        stubCustomer(USER, ORG, false);
        when(records.selectByPrimaryKey(old.getId())).thenReturn(old, saved);
        when(queries.selectRecord(CUSTOMER, null, null, ORG, "CUSTOMER")).thenReturn(saved);

        try (var translator = mockStatic(Translator.class, call -> call.getArgument(0))) {
            service.update(request, USER, ORG);
        }

        assertEquals("", updated.getClueId());
        assertEquals(CUSTOMER, updated.getCustomerId());
        assertTrue(boundFields().containsAll(List.of("clueId", "customerId")));
        verify(queries).restoreLeadIfLatest(old);
        verify(customers).update(argThat(customer -> CUSTOMER.equals(customer.getId())));
    }

    @ParameterizedTest
    @CsvSource({ "CUSTOMER,other-lead,,,", "CLUE,,other-customer,,", "CLUE,,,other-opportunity,",
            "CLUE,,,,other-contact" })
    void rejectsUnrelatedTargetsBeforeWriting(String type, String leadId, String customerId, String opportunityId,
            String contactId) {
        var old = linkedRecord(type, "CUSTOMER".equals(type) ? CUSTOMER : null, null);
        old.setClueId("CLUE".equals(type) ? LEAD : null);
        var request = moveRequest(old);
        request.setClueId(leadId);
        request.setCustomerId(customerId);
        request.setOpportunityId(opportunityId);
        request.setContactId(contactId);
        when(records.selectByPrimaryKey(old.getId())).thenReturn(old);

        var error = assertThrows(GenericException.class, () -> service.update(request, USER, ORG));
        assertEquals(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR, error.getErrorCode());
        verify(records, never()).update(any());
        verifyNoInteractions(queries, fields, statistics, notices);
    }

    @ParameterizedTest
    @ValueSource(strings = { "customer", "UNKNOWN" })
    void invalidTypeCannotBypassReassignmentChecks(String type) {
        var old = linkedRecord("CUSTOMER", CUSTOMER, null);
        var request = moveRequest(old);
        request.setType(type);
        request.setCustomerId("other-customer");
        when(records.selectByPrimaryKey(old.getId())).thenReturn(old);

        var error = assertThrows(GenericException.class, () -> service.update(request, USER, ORG));
        assertEquals(CrmHttpResultCode.VALIDATE_FAILED, error.getErrorCode());
        verify(records, never()).update(any());
        verifyNoInteractions(queries, fields, statistics, notices);
    }

    @Test
    void editingOnlyContentLeavesOmittedActiveRelationsOutOfTheSql() {
        var old = linkedRecord("CUSTOMER", CUSTOMER, OPPORTUNITY);
        old.setContactId("original-contact");
        var request = moveRequest(old);
        request.setContent("新的跟进内容");
        when(records.selectByPrimaryKey(old.getId())).thenReturn(old);

        try (var translator = mockStatic(Translator.class, call -> call.getArgument(0))) {
            service.update(request, USER, ORG);
        }

        var bindings = boundFields();
        assertTrue(bindings.contains("content"));
        assertFalse(bindings.contains("customerId"));
        assertFalse(bindings.contains("opportunityId"));
        assertFalse(bindings.contains("contactId"));
        assertFalse(bindings.contains("followTime"));
        verifyNoInteractions(queries, customers, opportunities);
    }

    private List<String> boundFields() {
        var provider = new BaseMapper.UpdateSelectiveSqlProvider();
        ReflectionTestUtils.setField(provider, "table", EntityTableMapper.extractTableInfo(FollowUpRecord.class));
        var sql = new XMLLanguageDriver().createSqlSource(new Configuration(), provider.updateSQL(),
                FollowUpRecord.class).getBoundSql(updated);
        return sql.getParameterMappings().stream().map(parameter -> parameter.getProperty()).toList();
    }

    private FollowUpRecord linkedRecord(String type, String customerId, String opportunityId) {
        var record = new FollowUpRecord();
        record.setId("record-a");
        record.setOrganizationId(ORG);
        record.setType(type);
        record.setCustomerId(customerId);
        record.setOpportunityId(opportunityId);
        record.setOwner(USER);
        record.setFollowTime(123456789L);
        return record;
    }

    private FollowUpRecordUpdateRequest moveRequest(FollowUpRecord old) {
        var request = new FollowUpRecordUpdateRequest();
        request.setId(old.getId());
        request.setType(old.getType());
        return request;
    }

    @ParameterizedTest
    @ValueSource(strings = { "CUSTOMER", "CLUE" })
    void deletionRestoresOnlyTheOriginalRelationsAfterRemovingTheRecord(String type) {
        var old = new FollowUpRecord();
        old.setId("record-a");
        old.setOrganizationId(ORG);
        old.setType(type);
        old.setOwner(USER);
        old.setCustomerId(CUSTOMER);
        old.setOpportunityId(OPPORTUNITY);
        old.setClueId(LEAD);
        when(records.selectByPrimaryKey(old.getId())).thenReturn(old);
        try (var session = mockStatic(SessionUtils.class);
                var translator = mockStatic(Translator.class, call -> call.getArgument(0))) {
            session.when(SessionUtils::getUserId).thenReturn(USER);
            service.delete(old.getId());
        } finally {
            OperationLogContext.clear();
        }

        var writes = inOrder(records, queries);
        writes.verify(records).deleteByIds(List.of(old.getId()));
        if ("CUSTOMER".equals(type)) {
            writes.verify(queries).restoreCustomerIfLatest(old);
            writes.verify(queries).restoreOpportunityIfLatest(old);
            verify(queries, never()).restoreLeadIfLatest(any());
        } else {
            writes.verify(queries).restoreLeadIfLatest(old);
            verify(queries, never()).restoreCustomerIfLatest(any());
            verify(queries, never()).restoreOpportunityIfLatest(any());
        }
    }

    private FollowUpRecord assertRecordAdded(FollowUpRecordAddRequest request) {
        try (var beans = mockStatic(CommonBeanFactory.class);
                var ids = TestUidGenerators.mockIds(beans);
                var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            ids.when(IDGenerator::nextStr).thenReturn("record-a");
            FollowUpRecord result = service.add(request, USER, ORG);

            assertEquals(request.getOwner() == null ? USER : request.getOwner(), result.getOwner());
            verify(records).insert(result);
            return result;
        }
    }

    private FollowUpRecordAddRequest customerRequest() {
        FollowUpRecordAddRequest request = new FollowUpRecordAddRequest();
        request.setType("CUSTOMER");
        request.setCustomerId(CUSTOMER);
        return request;
    }

    private void stubCustomer(String owner, String orgId, boolean sharedPool) {
        Customer customer = new Customer();
        customer.setOrganizationId(orgId);
        customer.setOwner(owner);
        customer.setInSharedPool(sharedPool);
        when(customers.selectByPrimaryKey(CUSTOMER)).thenReturn(customer);
    }

    private void stubLead(String owner) {
        Lead lead = new Lead();
        lead.setOrganizationId(ORG);
        lead.setOwner(owner);
        when(leads.selectByPrimaryKey(LEAD)).thenReturn(lead);
    }

    private void stubCollaboration(CustomerCollaborationType type) {
        CustomerCollaboration member = new CustomerCollaboration();
        member.setUserId(USER);
        member.setCollaborationType(type.name());
        when(collaborations.selectByCustomerIdAndUserId(CUSTOMER, USER)).thenReturn(List.of(member));
    }

    private void stubOpportunity(String owner, String customerId) {
        Opportunity opportunity = new Opportunity();
        opportunity.setOrganizationId(ORG);
        opportunity.setOwner(owner);
        opportunity.setCustomerId(customerId);
        when(opportunities.selectByPrimaryKey(OPPORTUNITY)).thenReturn(opportunity);
    }

    private void assertForbiddenBeforeWrites(FollowUpRecordAddRequest request) {
        GenericException exception = assertThrows(GenericException.class, () -> service.add(request, USER, ORG));

        assertEquals(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR, exception.getErrorCode());
        verifyNoInteractions(records, fields, statistics, notices);
        verify(customers, never()).update(any());
        verify(leads, never()).update(any());
        verify(opportunities, never()).update(any());
    }
}
