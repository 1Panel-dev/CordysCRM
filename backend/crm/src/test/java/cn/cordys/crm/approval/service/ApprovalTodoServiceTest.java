package cn.cordys.crm.approval.service;

import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.dto.request.ApprovalTaskPageRequest;
import cn.cordys.crm.approval.dto.request.ApprovalTodoPageRequest;
import cn.cordys.crm.approval.dto.response.ApprovalTodoItemResponse;
import cn.cordys.crm.approval.dto.response.ApprovalTodoTypeCount;
import cn.cordys.crm.approval.mapper.ExtApprovalCommentMapper;
import cn.cordys.crm.approval.mapper.ExtApprovalTaskMapper;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.mybatis.BaseMapper;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.validation.Validation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockMakers;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

class ApprovalTodoServiceTest {

    private ApprovalTodoService service;
    private ExtApprovalCommentMapper mapper;
    private ExtApprovalTaskMapper taskMapper;
    private BaseMapper<Customer> customerMapper;
    private BaseMapper<Lead> leadMapper;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        service = new ApprovalTodoService();
        mapper = mock(ExtApprovalCommentMapper.class);
        taskMapper = mock(ExtApprovalTaskMapper.class);
        customerMapper = mock(BaseMapper.class);
        leadMapper = mock(BaseMapper.class);
        ReflectionTestUtils.setField(service, "extApprovalCommentMapper", mapper);
        ReflectionTestUtils.setField(service, "extApprovalTaskMapper", taskMapper);
        ReflectionTestUtils.setField(service, "customerMapper", customerMapper);
        ReflectionTestUtils.setField(service, "leadMapper", leadMapper);
    }

    @AfterEach
    void clearPage() {
        PageHelper.clearPage();
    }

    @Test
    void exactTaskFilterIsOptionalAndRequiresOneToOneHundredDistinctIds() {
        ApprovalTaskPageRequest request = new ApprovalTaskPageRequest();
        request.setCurrent(1);
        request.setPageSize(100);
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertTrue(validator.validate(request).isEmpty());
            for (int count : List.of(0, 1, 100, 101)) {
                request.setTaskIds(IntStream.range(0, count).mapToObj(String::valueOf).toList());
                assertEquals(count == 1 || count == 100, validator.validate(request).isEmpty());
            }
            request.setTaskIds(List.of("task-a", "task-a"));
            assertEquals(1, validator.validate(request).size());
            request.setTaskIds(List.of(" "));
            assertEquals(1, validator.validate(request).size());
        }
    }

    @Test
    void exactTaskPagesRequireCurrentOrganizationAndKeepApproverScope() {
        ApprovalTaskPageRequest request = new ApprovalTaskPageRequest();
        request.setCurrent(1);
        request.setPageSize(100);
        request.setTaskIds(List.of("task-a", "task-b"));
        try (var organization = mockStatic(OrganizationContext.class);
                var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            assertTrue(service.getTodoPage(request, "user-a").getList().isEmpty());
            assertTrue(service.getProcessedPage(request, "user-a").getList().isEmpty());
            verifyNoInteractions(taskMapper);
            assertNull(PageHelper.getLocalPage());

            organization.when(OrganizationContext::getOrganizationId).thenReturn("org-a");
            service.getTodoPage(request, "user-a");
            service.getProcessedPage(request, "user-a");
            verify(taskMapper).selectPendingTasks("user-a", "APPROVING", null, null, request.getTaskIds(), "org-a");
            verify(taskMapper).selectProcessedTasks("user-a", null, null, request.getTaskIds(), "org-a");
        }
    }

    @Test
    void pendingCountRequiresSameOrganizationForFormsAndTasks() {
        var flows = mock(ApprovalFlowService.class);
        ReflectionTestUtils.setField(service, "approvalFlowService", flows);
        try (var organization = mockStatic(OrganizationContext.class);
                var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            assertTrue(service.getPendingCount("user-a").isEmpty());
            verifyNoInteractions(flows, taskMapper);

            organization.when(OrganizationContext::getOrganizationId).thenReturn("org-a");
            when(flows.getFlowFormOptions("org-a")).thenReturn(List.of(
                    new OptionDTO("contract", "合同"), new OptionDTO("custom-form-a", "自定义表单")));
            var count = new ApprovalTodoTypeCount();
            count.setType("contract");
            count.setCount(2);
            when(taskMapper.countPendingGroupByType("user-a", "APPROVING", "org-a")).thenReturn(List.of(count));

            assertEquals(Map.of("contract", 2, "custom-form-a", 0), service.getPendingCount("user-a"));
        }
    }

    @Test
    void taskPagesSkipQueriesForBlankUsers() {
        ApprovalTodoPageRequest request = new ApprovalTodoPageRequest();
        request.setCurrent(2);
        request.setPageSize(7);

        for (var page : List.of(service.getTodoPage(request, null), service.getProcessedPage(request, ""),
                service.getInitiatedPage(request, " "), service.getCcPage(request, null))) {
            assertTrue(page.getList().isEmpty());
            assertEquals(0, page.getTotal());
            assertEquals(2, page.getCurrent());
            assertEquals(7, page.getPageSize());
        }
        assertNull(PageHelper.getLocalPage());
        verifyNoInteractions(taskMapper, mapper, customerMapper);
    }

    @Test
    void ordinaryPagesRequireAnOrganizationBeforeStartingPagination() {
        try (var organization = mockStatic(OrganizationContext.class)) {
            organization.when(OrganizationContext::getOrganizationId).thenReturn("  ");
            var request = new ApprovalTodoPageRequest();
            assertTrue(service.getTodoPage(request, "user-a").getList().isEmpty());
            assertTrue(service.getProcessedPage(request, "user-a").getList().isEmpty());
            assertTrue(service.getInitiatedPage(request, "user-a").getList().isEmpty());
            assertTrue(service.getCcPage(request, "user-a").getList().isEmpty());
            assertNull(PageHelper.getLocalPage());
            verifyNoInteractions(taskMapper, mapper, customerMapper, leadMapper);
        }
    }

    @Test
    void pendingPagePreservesTotalOnEmptyPageAndFiltersApprovingTasks() {
        ApprovalTodoPageRequest request = new ApprovalTodoPageRequest();
        request.setCurrent(3);
        request.setPageSize(5);
        request.setKeyword("  ");
        when(taskMapper.selectPendingTasks("user-a", "APPROVING", null, null, null, "org-a")).thenAnswer(invocation -> {
            PageHelper.getLocalPage().setTotal(8);
            return List.of();
        });

        try (var organization = mockStatic(OrganizationContext.class);
                var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            organization.when(OrganizationContext::getOrganizationId).thenReturn("org-a");
            var result = service.getTodoPage(request, "user-a");

            assertTrue(result.getList().isEmpty());
            assertEquals(8, result.getTotal());
            assertEquals(3, result.getCurrent());
            assertEquals(5, result.getPageSize());
            verifyNoInteractions(customerMapper);
        }
    }

    @Test
    void processedPageNormalizesFiltersAndFillsSharedPool() {
        ApprovalTodoPageRequest request = new ApprovalTodoPageRequest();
        request.setResourceType("CUSTOMER");
        request.setKeyword("  客户  ");
        ApprovalTodoItemResponse item = new ApprovalTodoItemResponse();
        item.setResourceType("customer");
        item.setResourceId("customer-a");
        Customer customer = new Customer();
        customer.setId("customer-a");
        customer.setInSharedPool(true);
        customer.setPoolId("pool-a");
        when(taskMapper.selectProcessedTasks("user-a", "customer", "客户", null, "org-a")).thenReturn(List.of(item));
        when(customerMapper.selectListByLambda(argThat(query -> query.getParams().equals(
                Map.of("organization_id_eq", "org-a", "array_id", List.of("customer-a")))))).thenReturn(List.of(customer));

        try (var organization = mockStatic(OrganizationContext.class)) {
            organization.when(OrganizationContext::getOrganizationId).thenReturn("org-a");
            var result = service.getProcessedPage(request, "user-a").getList().getFirst();
            assertTrue(result.getInSharedPool());
            assertEquals("pool-a", result.getPoolId());
        }
    }

    @Test
    void initiatedAndCcPagesUseTheirOwnQueriesAndPreserveCustomFormIds() {
        ApprovalTodoPageRequest request = new ApprovalTodoPageRequest();
        request.setResourceType("customForm-A");
        request.setKeyword(" 申请 ");

        try (var organization = mockStatic(OrganizationContext.class)) {
            organization.when(OrganizationContext::getOrganizationId).thenReturn("org-a", "org-b");
            service.getInitiatedPage(request, "user-a");
            service.getCcPage(request, "user-b");

            verify(taskMapper).selectInitiatedTasks("user-a", "customForm-A", "申请", "org-a");
            verify(taskMapper).selectCcTasks("user-b", "customForm-A", "申请", "org-b");
        }
    }

    @ParameterizedTest
    @CsvSource(value = {"ALL,NULL", "CONTRACT,contract", "custom-form-a,custom-form-a"}, nullValues = "NULL")
    void mentionPagePreservesDifferentCommentsOnSameInstanceAndPassesFilters(String resourceType, String expectedType) {
        ApprovalTodoPageRequest request = new ApprovalTodoPageRequest();
        request.setCurrent(3);
        request.setPageSize(5);
        request.setResourceType(resourceType);
        request.setKeyword(" 合同 ");
        ApprovalTodoItemResponse first = mention("mention-a", "comment-a");
        ApprovalTodoItemResponse second = mention("mention-b", "comment-b");
        when(mapper.selectMentionTodos("user-a", "org-a", expectedType, "合同")).thenAnswer(invocation -> {
            Page<?> page = PageHelper.getLocalPage();
            assertEquals(3, page.getPageNum());
            assertEquals(5, page.getPageSize());
            page.setTotal(12);
            return List.of(first, second);
        });
        try (var organization = mockStatic(OrganizationContext.class, withSettings().mockMaker(MockMakers.INLINE))) {
            organization.when(OrganizationContext::getOrganizationId).thenReturn("org-a");

            Pager<List<ApprovalTodoItemResponse>> result = service.getMentionPage(request, "user-a");

            assertEquals(List.of(first, second), result.getList());
            assertEquals(12, result.getTotal());
            assertEquals(3, result.getCurrent());
            assertEquals(5, result.getPageSize());
            assertEquals(first.getApprovalInstanceId(), second.getApprovalInstanceId());
            assertNull(first.getApprovalTaskId());
            assertNull(second.getApprovalTaskId());
            verify(mapper).selectMentionTodos("user-a", "org-a", expectedType, "合同");
        }
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL,org-a", "user-a,NULL"}, nullValues = "NULL")
    void mentionPageWithoutCurrentUserOrOrganizationIsEmpty(String userId, String organizationId) {
        try (var organization = mockStatic(OrganizationContext.class, withSettings().mockMaker(MockMakers.INLINE))) {
            organization.when(OrganizationContext::getOrganizationId).thenReturn(organizationId);

            Pager<List<ApprovalTodoItemResponse>> result = service.getMentionPage(new ApprovalTodoPageRequest(), userId);

            assertTrue(result.getList().isEmpty());
            assertEquals(0, result.getTotal());
            verifyNoInteractions(mapper, customerMapper);
        }
    }

    @Test
    void mentionPageKeepsSharedPoolInformationForCustomerEntries() {
        ApprovalTodoItemResponse item = mention("mention-a", "comment-a");
        item.setResourceType("CUSTOMER");
        Customer customer = new Customer();
        customer.setId(item.getResourceId());
        customer.setInSharedPool(true);
        customer.setPoolId("pool-a");
        var clue = new ApprovalTodoItemResponse();
        clue.setResourceType("CLUE");
        clue.setResourceId("clue-b");
        when(mapper.selectMentionTodos("user-a", "org-a", null, null)).thenReturn(List.of(item, clue));
        when(customerMapper.selectListByLambda(argThat(query -> query.getParams().equals(
                Map.of("organization_id_eq", "org-a", "array_id", List.of(item.getResourceId()))))))
                .thenReturn(List.of(customer));
        try (var organization = mockStatic(OrganizationContext.class, withSettings().mockMaker(MockMakers.INLINE))) {
            organization.when(OrganizationContext::getOrganizationId).thenReturn("org-a");

            ApprovalTodoItemResponse result = service.getMentionPage(new ApprovalTodoPageRequest(), "user-a").getList().getFirst();

            assertTrue(result.getInSharedPool());
            assertEquals("pool-a", result.getPoolId());
            verify(leadMapper).selectListByLambda(argThat(query -> query.getParams().equals(
                    Map.of("organization_id_eq", "org-a", "array_id", List.of("clue-b")))));
            assertNull(clue.getPoolId());
        }
    }

    private ApprovalTodoItemResponse mention(String mentionId, String commentId) {
        ApprovalTodoItemResponse item = new ApprovalTodoItemResponse();
        item.setCommentMentionId(mentionId);
        item.setCommentId(commentId);
        item.setMentionTime(100L);
        item.setApprovalInstanceId("instance-a");
        item.setResourceId("resource-a");
        item.setResourceType("CONTRACT");
        return item;
    }
}
