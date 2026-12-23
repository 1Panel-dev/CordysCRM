package cn.cordys.crm.lead.controller;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.base.BaseTest;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.domain.LeadCapacity;
import cn.cordys.crm.lead.domain.LeadOwner;
import cn.cordys.crm.lead.domain.LeadPool;
import cn.cordys.crm.lead.domain.LeadPoolPickRule;
import cn.cordys.crm.lead.dto.request.LeadPageRequest;
import cn.cordys.crm.lead.dto.request.PoolLeadAssignRequest;
import cn.cordys.crm.lead.dto.request.PoolLeadPickRequest;
import cn.cordys.crm.lead.dto.response.LeadListResponse;
import cn.cordys.crm.lead.service.LeadPoolService;
import cn.cordys.crm.lead.service.PoolLeadService;
import cn.cordys.crm.system.domain.ExportTask;
import cn.cordys.crm.system.dto.request.PoolBatchAssignRequest;
import cn.cordys.crm.system.dto.request.PoolBatchPickRequest;
import cn.cordys.crm.system.dto.request.PoolFreezeRequest;
import cn.cordys.crm.system.dto.request.PoolUnfreezeRequest;
import cn.cordys.crm.system.service.ExportTaskCenterService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class PoolLeadControllerTests extends BaseTest {

    public static final String BASE_PATH = "/pool/lead";
    public static final String GET_OPTIONS = "/options";
    public static final String PAGE = "/page";
    public static final String PICK = "/pick";
    public static final String ASSIGN = "/assign";
    public static final String DELETE = "/delete/";
    public static final String GET_DETAIL = "/get/";
    public static final String BATCH_PICK = "/batch-pick";
    public static final String BATCH_ASSIGN = "/batch-assign";
    public static final String BATCH_DELETE = "/batch-delete";
    public static final String FREEZE = "/freeze";
    public static final String UNFREEZE = "/unfreeze";

    public static String testDataId;
    public static String testPoolId;

    @Resource
    private BaseMapper<Lead> leadMapper;
    @Resource
    private BaseMapper<LeadOwner> leadOwnerMapper;
    @Resource
    private BaseMapper<LeadCapacity> leadCapacityMapper;
    @Resource
    private BaseMapper<LeadPoolPickRule> leadPoolPickRuleMapper;
    @Resource
    private BaseMapper<LeadPool> leadPoolMapper;
    @Resource
    private BaseMapper<ExportTask> exportTaskBaseMapper;
    @Resource
    private ExportTaskCenterService exportTaskCenterService;
    @Resource
    private LeadPoolService leadPoolService;
    @Resource
    private PoolLeadService poolLeadService;

    @Override
    protected String getBasePath() {
        return BASE_PATH;
    }

    @Test
    @Order(1)
    void prepareTestData() {
        LeadPool pool = createPool();
        leadPoolMapper.insert(pool);
        testPoolId = pool.getId();

        Lead lead = createLead();
        testDataId = lead.getId();
        lead.setApprovalStatus(ApprovalStatus.NONE.name());
        Lead ownLead = createLead();
        LeadCapacity capacity = createCapacity();
        ownLead.setInSharedPool(false);
        ownLead.setOwner("admin");
        ownLead.setApprovalStatus(ApprovalStatus.NONE.name());
        leadMapper.batchInsert(List.of(ownLead, lead));
        leadCapacityMapper.insert(capacity);
    }

    @Test
    @Order(2)
    void getOptions() throws Exception {
        this.requestGetWithOk(GET_OPTIONS);
        requestGetPermissionTest(PermissionConstants.LEAD_MANAGEMENT_POOL_READ, GET_OPTIONS);
    }

    @Test
    @Order(3)
    void page() throws Exception {
        LeadPageRequest request = new LeadPageRequest();
        request.setPoolId(testPoolId);
        request.setCurrent(1);
        request.setPageSize(10);
        MvcResult mvcResult = this.requestPostWithOkAndReturn(PAGE, request);
        Pager<List<LeadListResponse>> pageResult = getPageResult(mvcResult, LeadListResponse.class);
        requestPostPermissionTest(PermissionConstants.LEAD_MANAGEMENT_POOL_READ, PAGE, request);
    }

    @Test
    @Order(4)
    void pickFailWithOverCapacity() throws Exception {
        PoolLeadPickRequest request = new PoolLeadPickRequest();
        request.setClueId(testDataId);
        request.setPoolId(testPoolId);
        MvcResult mvcResult = this.requestPost(PICK, request).andExpect(status().is5xxServerError()).andReturn();
        assert mvcResult.getResponse().getContentAsString()
                .contains(Translator.getWithArgs("customer.capacity.over", 0));
        // 清理测试组织的库容，避免残留限制影响后续用例。
        leadCapacityMapper.deleteByLambda(new LambdaQueryWrapper<LeadCapacity>()
                .eq(LeadCapacity::getOrganizationId, DEFAULT_ORGANIZATION_ID));
        LeadPoolPickRule pickRule = createPickRule();
        pickRule.setLimitOnNumber(false);
        pickRule.setPoolId(testPoolId);
        leadPoolPickRuleMapper.insert(pickRule);
        this.requestPost(PICK, request);
        leadPoolPickRuleMapper.deleteByPrimaryKey(pickRule.getId());
        requestPostPermissionTest(PermissionConstants.LEAD_MANAGEMENT_POOL_PICK, PICK, request);

        resetPoolLead();
    }

    private void resetPoolLead() {
        Lead lead = new Lead();
        lead.setId(testDataId);
        lead.setPoolId(testPoolId);
        lead.setInSharedPool(true);
        leadMapper.updateById(lead);
    }

    @Test
    @Order(5)
    void assignSuccess() throws Exception {
        PoolLeadAssignRequest request = new PoolLeadAssignRequest();
        request.setClueId(testDataId);
        request.setAssignUserId("aa");
        this.requestPostWithOk(ASSIGN, request);
        requestPostPermissionTest(PermissionConstants.LEAD_MANAGEMENT_POOL_ASSIGN, ASSIGN, request);

        resetPoolLead();
    }

    @Test
    @Order(6)
    void getDetail() throws Exception {
        this.requestGetWithOk(GET_DETAIL + testDataId);
        requestGetPermissionTest(PermissionConstants.LEAD_MANAGEMENT_POOL_READ, GET_DETAIL + testDataId);
    }

    @Test
    @Order(7)
    void freezeAndUnfreeze() throws Exception {
        PoolFreezeRequest freezeRequest = new PoolFreezeRequest();
        freezeRequest.setId(testDataId);
        freezeRequest.setFreezeDays(7);
        freezeRequest.setReason("线索要求暂停联系");
        this.requestPostWithOk(FREEZE, freezeRequest);

        Lead frozenLead = leadMapper.selectByPrimaryKey(testDataId);
        Assertions.assertTrue(frozenLead.getFrozen());
        Assertions.assertEquals(freezeRequest.getReason(), frozenLead.getFreezeReason());
        Assertions.assertNotNull(frozenLead.getUnfreezeTime());

        PoolLeadPickRequest pickRequest = new PoolLeadPickRequest();
        pickRequest.setClueId(testDataId);
        pickRequest.setPoolId(testPoolId);
        MvcResult result = this.requestPost(PICK, pickRequest).andExpect(status().is5xxServerError()).andReturn();
        Assertions.assertTrue(result.getResponse().getContentAsString()
                .contains(Translator.getWithArgs("pool.resource.frozen", frozenLead.getName())));

        Lead anotherFrozenLead = createLead();
        anotherFrozenLead.setName("another-frozen-clue");
        anotherFrozenLead.setFrozen(true);
        anotherFrozenLead.setFreezeReason("暂停联系");
        anotherFrozenLead.setApprovalStatus(ApprovalStatus.NONE.name());
        leadMapper.insert(anotherFrozenLead);
        PoolBatchAssignRequest batchAssignRequest = new PoolBatchAssignRequest();
        batchAssignRequest.setBatchIds(List.of(frozenLead.getId(), anotherFrozenLead.getId()));
        batchAssignRequest.setAssignUserId("cc");
        MvcResult batchResult = this.requestPost(BATCH_ASSIGN, batchAssignRequest)
                .andExpect(status().isBadRequest()).andReturn();
        Map<?, ?> messageDetail = (Map<?, ?>) parseResponse(batchResult).get("messageDetail");
        Assertions.assertEquals(2, messageDetail.size());
        Assertions.assertEquals(Translator.getWithArgs("pool.resource.frozen", frozenLead.getName()),
                messageDetail.get(frozenLead.getId()));
        Assertions.assertEquals(Translator.getWithArgs("pool.resource.frozen", anotherFrozenLead.getName()),
                messageDetail.get(anotherFrozenLead.getId()));
        requestPostPermissionTest(PermissionConstants.LEAD_MANAGEMENT_POOL_FREEZE, FREEZE, freezeRequest);

        PoolUnfreezeRequest unfreezeRequest = new PoolUnfreezeRequest();
        unfreezeRequest.setId(testDataId);
        unfreezeRequest.setReason("恢复联系");
        this.requestPostWithOk(UNFREEZE, unfreezeRequest);
        Assertions.assertFalse(leadMapper.selectByPrimaryKey(testDataId).getFrozen());
        requestPostPermissionTest(PermissionConstants.LEAD_MANAGEMENT_POOL_FREEZE, UNFREEZE, unfreezeRequest);

        Lead expiredLead = leadMapper.selectByPrimaryKey(testDataId);
        expiredLead.setFrozen(true);
        expiredLead.setFreezeReason("临时冻结");
        expiredLead.setUnfreezeTime(System.currentTimeMillis() - 1);
        leadMapper.updateById(expiredLead);
        poolLeadService.unfreezeExpired();
        Assertions.assertFalse(leadMapper.selectByPrimaryKey(testDataId).getFrozen());
    }

    @Test
    @Order(8)
    void deleteSuccess() throws Exception {
        this.requestGetWithOk(DELETE + testDataId);
        requestGetPermissionTest(PermissionConstants.LEAD_MANAGEMENT_POOL_DELETE, DELETE + testDataId);
    }

    @Test
    @Order(9)
    void batchPickFailWithOverDailyOrPreOwnerLimit() throws Exception {
        Lead lead = createLead();
        lead.setOwner("admin");
        lead.setInSharedPool(false);
        lead.setApprovalStatus(ApprovalStatus.NONE.name());
        leadMapper.insert(lead);
        LeadPoolPickRule rule = createPickRule();
        rule.setLimitOnNumber(true);
        rule.setPickNumber(1);
        leadPoolPickRuleMapper.insert(rule);
        leadCapacityMapper.deleteByLambda(new LambdaQueryWrapper<LeadCapacity>()
                .eq(LeadCapacity::getOrganizationId, DEFAULT_ORGANIZATION_ID));
        PoolBatchPickRequest request = new PoolBatchPickRequest();
        request.setBatchIds(List.of(testDataId));
        request.setPoolId(testPoolId);
        this.requestPost(BATCH_PICK, request);
        requestPostPermissionTest(PermissionConstants.LEAD_MANAGEMENT_POOL_PICK, BATCH_PICK, request);

        resetPoolLead();
    }

    @Test
    @Order(10)
    void batchAssignFailWithNotExit() throws Exception {
        PoolBatchAssignRequest request = new PoolBatchAssignRequest();
        request.setBatchIds(List.of("aaa"));
        request.setAssignUserId("cc");
        MvcResult mvcResult = this.requestPost(BATCH_ASSIGN, request).andExpect(status().is5xxServerError())
                .andReturn();
        assert mvcResult.getResponse().getContentAsString().contains(Translator.get("clue.not.exist"));
        requestPostPermissionTest(PermissionConstants.LEAD_MANAGEMENT_POOL_ASSIGN, BATCH_ASSIGN, request);

        resetPoolLead();
    }

    @Test
    @Order(11)
    void batchDeleteSuccess() throws Exception {
        Lead lead = createLead();
        lead.setApprovalStatus(ApprovalStatus.NONE.name());
        leadMapper.insert(lead);
        this.requestPostWithOk(BATCH_DELETE, List.of(lead.getId()));
        requestPostPermissionTest(PermissionConstants.LEAD_MANAGEMENT_POOL_DELETE, BATCH_DELETE, List.of(lead.getId()));
    }

    @Test
    @Order(12)
    void cleanup() {
        leadPoolMapper.deleteByLambda(new LambdaQueryWrapper<LeadPool>().eq(LeadPool::getId, testPoolId));
    }

    private LeadPool createPool() {
        LeadPool pool = new LeadPool();
        pool.setId(IDGenerator.nextStr());
        pool.setName("test-pool");
        pool.setScopeId("[\"admin\"]");
        pool.setOwnerId("[\"admin\"]");
        pool.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        pool.setEnable(true);
        pool.setAuto(false);
        pool.setCreateTime(System.currentTimeMillis());
        pool.setCreateUser("admin");
        pool.setUpdateTime(System.currentTimeMillis());
        pool.setUpdateUser("admin");
        return pool;
    }

    private Lead createLead() {
        Lead lead = new Lead();
        lead.setId(IDGenerator.nextStr());
        lead.setStage("test");
        lead.setName("ct");
        lead.setOwner("cc");
        lead.setProducts(List.of("cc"));
        lead.setCollectionTime(System.currentTimeMillis());
        lead.setPoolId(testPoolId);
        lead.setInSharedPool(true);
        lead.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        lead.setCreateTime(System.currentTimeMillis());
        lead.setCreateUser("admin");
        lead.setUpdateTime(System.currentTimeMillis());
        lead.setUpdateUser("admin");
        return lead;
    }

    private LeadCapacity createCapacity() {
        LeadCapacity capacity = new LeadCapacity();
        capacity.setId(IDGenerator.nextStr());
        capacity.setScopeId("admin");
        capacity.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        capacity.setCapacity(1);
        capacity.setCreateTime(System.currentTimeMillis());
        capacity.setCreateUser("admin");
        capacity.setUpdateTime(System.currentTimeMillis());
        capacity.setUpdateUser("admin");
        return capacity;
    }

    private LeadPoolPickRule createPickRule() {
        LeadPoolPickRule rule = new LeadPoolPickRule();
        rule.setId(IDGenerator.nextStr());
        rule.setPoolId(testPoolId);
        rule.setLimitOnNumber(false);
        rule.setLimitPreOwner(false);
        rule.setLimitNew(false);
        rule.setCreateTime(System.currentTimeMillis());
        rule.setCreateUser("admin");
        rule.setUpdateTime(System.currentTimeMillis());
        rule.setUpdateUser("admin");
        return rule;
    }

    private void insertOwnerHis() {
        LeadOwner leadOwner = new LeadOwner();
        leadOwner.setId(IDGenerator.nextStr());
        leadOwner.setClueId(testDataId);
        leadOwner.setOwner("admin");
        leadOwner.setCollectionTime(System.currentTimeMillis());
        leadOwner.setOperator("admin");
        leadOwner.setEndTime(System.currentTimeMillis());
        leadOwnerMapper.insert(leadOwner);
    }
}
