package cn.cordys.crm.approval.controller;

import cn.cordys.common.pager.Pager;
import cn.cordys.crm.approval.domain.ApprovalTask;
import cn.cordys.crm.approval.dto.response.ApprovalTodoItemResponse;
import cn.cordys.crm.approval.service.ApprovalTodoService;
import cn.cordys.crm.base.BaseTest;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.Strings;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MvcResult;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class ApprovalTodoControllerTests extends BaseTest {

    private static final String TODO_LIST = "/pending/page";
    private static final String PROCESSED_PAGE = "/processed/page";
    private static final String INITIATED_PAGE = "/initiated/page";
    private static final String CC_PAGE = "/cc/page";
    private static final String PENDING_COUNT = "/pending/count";

    @Resource
    private ApprovalTodoService approvalTodoService;
    @Resource
    private BaseMapper<ApprovalTask> approvalTaskMapper;

    @Override
    protected String getBasePath() {
        return "/approval-todo";
    }

    private void assertOriginalResponse(MvcResult result) throws Exception {
        jsonPath("$.data.list[*].approvalName").doesNotHaveJsonPath().match(result);
        jsonPath("$.data.list[*].approvalTaskStatus").doesNotHaveJsonPath().match(result);
    }

    @Sql(scripts = {
            "/dml/init_approval_todo_list_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)

    @Test
    @Order(1)
    void testTodoListPageWithAllType() throws Exception {
        Map<String, Object> request = new HashMap<>();
        request.put("current", 1);
        request.put("pageSize", 10);
        request.put("resourceType", "ALL");

        MvcResult mvcResult = requestPostWithOkAndReturn(TODO_LIST, request);
        assertOriginalResponse(mvcResult);
        Pager<List<ApprovalTodoItemResponse>> pager = getPageResult(mvcResult, ApprovalTodoItemResponse.class);
        Assertions.assertNotNull(pager);
        Assertions.assertEquals(2, pager.getTotal());
        Assertions.assertEquals(2, pager.getList().size());
        Assertions.assertTrue(pager.getList().stream()
                .allMatch(item -> Strings.CS.equals("APPROVING", item.getApprovalOperation())));
        Assertions.assertTrue(pager.getList().stream()
                .noneMatch(item -> Strings.CS.equals("node_contract_old", item.getApprovalNodeId())));

        request.put("taskIds", List.of("todo_list_task_contract", "todo_list_task_old_node"));
        var filtered = getPageResult(requestPostWithOkAndReturn(TODO_LIST, request), ApprovalTodoItemResponse.class);
        Assertions.assertEquals(1, filtered.getTotal());
        var task = filtered.getList().getFirst();
        Assertions.assertEquals("todo_list_task_contract", task.getApprovalTaskId());
        Assertions.assertEquals("APPROVING", task.getApprovalTaskStatus());
        Assertions.assertNotNull(task.getApprovalName());
    }

    @Sql(scripts = {
            "/dml/init_approval_todo_list_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    @Test
    @Order(2)
    void testTodoListPageWithContractType() throws Exception {
        Map<String, Object> request = new HashMap<>();
        request.put("current", 1);
        request.put("pageSize", 10);
        request.put("resourceType", "CONTRACT");

        MvcResult mvcResult = requestPostWithOkAndReturn(TODO_LIST, request);
        Pager<List<ApprovalTodoItemResponse>> pager = getPageResult(mvcResult, ApprovalTodoItemResponse.class);

        Assertions.assertNotNull(pager);
        Assertions.assertEquals(1, pager.getTotal());
        Assertions.assertEquals(1, pager.getList().size());
        Assertions.assertEquals("CONTRACT", pager.getList().getFirst().getResourceType());
    }

    @Sql(scripts = {
            "/dml/init_approval_todo_processed_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    @Test
    @Order(3)
    void testProcessedPage() throws Exception {
        Map<String, Object> request = new HashMap<>();
        request.put("current", 1);
        request.put("pageSize", 10);

        MvcResult mvcResult = requestPostWithOkAndReturn(PROCESSED_PAGE, request);
        assertOriginalResponse(mvcResult);
        Pager<List<ApprovalTodoItemResponse>> pager = getPageResult(mvcResult, ApprovalTodoItemResponse.class);

        Assertions.assertNotNull(pager);
        Assertions.assertEquals(4, pager.getTotal());
        Assertions.assertEquals(4, pager.getList().size());
        Assertions.assertTrue(pager.getList().stream()
                .anyMatch(item -> Strings.CS.equals("todo_processed_resource_001", item.getResourceId())));

        var secondPage = requestPostWithOkAndReturn(PROCESSED_PAGE,
                Map.of("current", 2, "pageSize", 1, "keyword", "Todo Processed"));
        assertOriginalResponse(secondPage);
        var original = getPageResult(secondPage, ApprovalTodoItemResponse.class);
        Assertions.assertEquals(4, original.getTotal());
        Assertions.assertEquals(1, original.getList().size());
        Assertions.assertEquals("todo_processed_task_003", original.getList().getFirst().getApprovalTaskId());

        request.put("taskIds", List.of("todo_processed_task_001"));
        var filtered = getPageResult(requestPostWithOkAndReturn(PROCESSED_PAGE, request), ApprovalTodoItemResponse.class);
        Assertions.assertEquals(1, filtered.getTotal());
        var task = filtered.getList().getFirst();
        Assertions.assertEquals("todo_processed_task_001", task.getApprovalTaskId());
        Assertions.assertEquals("APPROVED", task.getApprovalTaskStatus());
        Assertions.assertEquals("APPROVED", task.getDataResult());
        Assertions.assertNotNull(task.getApprovalName());
    }

    @Sql(scripts = {
            "/dml/init_approval_todo_cc_initiated_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    @Test
    @Order(4)
    void testInitiatedPage() throws Exception {
        Map<String, Object> request = new HashMap<>();
        request.put("current", 1);
        request.put("pageSize", 10);

        MvcResult mvcResult = requestPostWithOkAndReturn(INITIATED_PAGE, request);
        assertOriginalResponse(mvcResult);
        Pager<List<ApprovalTodoItemResponse>> pager = getPageResult(mvcResult, ApprovalTodoItemResponse.class);

        Assertions.assertNotNull(pager);
    }

    @Sql(scripts = {
            "/dml/init_approval_todo_cc_initiated_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    @Test
    @Order(5)
    void testCcPage() throws Exception {
        Map<String, Object> request = new HashMap<>();
        request.put("current", 1);
        request.put("pageSize", 10);

        MvcResult mvcResult = requestPostWithOkAndReturn(CC_PAGE, request);
        assertOriginalResponse(mvcResult);
        Pager<List<ApprovalTodoItemResponse>> pager = getPageResult(mvcResult, ApprovalTodoItemResponse.class);

        Assertions.assertNotNull(pager);
        Assertions.assertEquals(2, pager.getTotal());
        Assertions.assertEquals(2, pager.getList().size());
        Assertions.assertTrue(
                pager.getList().stream().allMatch(item -> Strings.CS.equals("READ", item.getApprovalOperation())));
    }

    @Sql(scripts = {
            "/dml/init_approval_todo_list_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    @Test
    @Order(6)
    void testPendingCount() throws Exception {
        MvcResult mvcResult = requestGetWithOkAndReturn(PENDING_COUNT);
    }

    @Sql(scripts = {
            "/dml/init_approval_todo_list_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    @Test
    @Order(7)
    void testDeleteApprovalTaskByInstanceId() {
        approvalTodoService.deleteApprovalTaskByInstanceId("todo_list_inst_contract");

        List<ApprovalTask> remain = approvalTaskMapper.selectListByLambda(new LambdaQueryWrapper<ApprovalTask>()
                .eq(ApprovalTask::getInstanceId, "todo_list_inst_contract"));
        Assertions.assertTrue(remain.isEmpty());
    }

    @Sql(scripts = {
            "/dml/init_approval_todo_list_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    @Test
    @Order(8)
    void testDeleteApprovalTaskByInstanceIds() {
        approvalTodoService.deleteApprovalTaskByInstanceIds(List.of("todo_list_inst_contract", "todo_list_inst_quote"));

        List<ApprovalTask> remain = approvalTaskMapper.selectListByLambda(new LambdaQueryWrapper<ApprovalTask>()
                .in(ApprovalTask::getInstanceId, List.of("todo_list_inst_contract", "todo_list_inst_quote")));
        Assertions.assertTrue(remain.isEmpty());
    }

    @Sql(scripts = {
            "/dml/init_approval_todo_resource_cleanup_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    @Test
    @Order(9)
    void testDeletePendingTasksByResourceIds() {
        approvalTodoService.deletePendingTasksByResourceIds(List.of("todo_cleanup_resource"));

        // 待处理任务被删除
        List<ApprovalTask> pendingRemain = approvalTaskMapper.selectListByLambda(new LambdaQueryWrapper<ApprovalTask>()
                .eq(ApprovalTask::getId, "todo_cleanup_task_pending"));
        Assertions.assertTrue(pendingRemain.isEmpty());
        // 已处理任务保留
        List<ApprovalTask> processedRemain = approvalTaskMapper.selectListByLambda(
                new LambdaQueryWrapper<ApprovalTask>().eq(ApprovalTask::getId, "todo_cleanup_task_processed"));
        Assertions.assertEquals(1, processedRemain.size());
        // 抄送等其他任务保留
        List<ApprovalTask> ccRemain = approvalTaskMapper.selectListByLambda(
                new LambdaQueryWrapper<ApprovalTask>().eq(ApprovalTask::getId, "todo_cleanup_task_cc"));
        Assertions.assertEquals(1, ccRemain.size());
    }
}
