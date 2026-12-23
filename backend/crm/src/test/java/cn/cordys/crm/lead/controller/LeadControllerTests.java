package cn.cordys.crm.lead.controller;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.InternalUserView;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.ResourceTabEnableDTO;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.crm.base.BaseTest;
import cn.cordys.crm.lead.constants.LeadStatus;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.domain.LeadField;
import cn.cordys.crm.lead.dto.request.LeadAddRequest;
import cn.cordys.crm.lead.dto.request.LeadBatchTransferRequest;
import cn.cordys.crm.lead.dto.request.LeadPageRequest;
import cn.cordys.crm.lead.dto.request.LeadStatusUpdateRequest;
import cn.cordys.crm.lead.dto.request.LeadTransitionCustomerRequest;
import cn.cordys.crm.lead.dto.request.LeadUpdateRequest;
import cn.cordys.crm.lead.dto.response.LeadGetResponse;
import cn.cordys.crm.lead.dto.response.LeadListResponse;
import cn.cordys.crm.system.domain.ModuleField;
import cn.cordys.crm.system.domain.ModuleForm;
import cn.cordys.crm.system.dto.request.BatchPoolReasonRequest;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.apache.commons.collections4.CollectionUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LeadControllerTests extends BaseTest {
    protected static final String MODULE_FORM = "module/form";
    protected static final String STATUS_UPDATE = "status/update";
    protected static final String BATCH_TRANSFER = "batch/transfer";
    protected static final String TAB = "tab";
    protected static final String BATCH_TO_POOL = "batch/to-pool";
    protected static final String TRANSITION_CUSTOMER = "transition/account";
    protected static final String EXPORT = "export";
    protected static final String EXPORT_SELECT = "export-select";
    private static final String BASE_PATH = "/lead/";
    private static final List<String> batchIds = new ArrayList<>();
    private static Lead addLead;
    private static Lead anotherLead;
    @Resource
    private BaseMapper<Lead> leadMapper;

    @Resource
    private BaseMapper<LeadField> leadFieldMapper;

    @Resource
    private BaseMapper<ModuleForm> moduleFormMapper;

    @Override
    protected String getBasePath() {
        return BASE_PATH;
    }

    @Test
    @Order(0)
    void testModuleField() throws Exception {
        this.requestGetWithOkAndReturn(MODULE_FORM);
    }

    @Test
    @Order(0)
    void testPageEmpty() throws Exception {
        LeadPageRequest request = new LeadPageRequest();
        request.setCurrent(1);
        request.setPageSize(10);

        this.requestPostWithOkAndReturn(DEFAULT_PAGE, request);

        // 校验权限
        requestPostPermissionTest(PermissionConstants.LEAD_MANAGEMENT_READ, DEFAULT_PAGE, request);
    }

    @Test
    @Order(1)
    void testAdd() throws Exception {
        ModuleForm moduleForm = getModuleForm();

        ModuleField example = new ModuleField();
        example.setFormId(moduleForm.getId());
        //        ModuleField moduleField = moduleFieldMapper.select(example)
        //                .stream()
        //                .filter(field -> Strings.CS.equals(field.getInternalKey(), "clueSource"))
        //                .findFirst().orElse(null);

        // 请求成功
        LeadAddRequest request = new LeadAddRequest();
        request.setName("aa");
        request.setOwner("bb");
        request.setContact("test111");
        request.setPhone("18750920048");
        request.setProducts(List.of("cc"));
        //        request.setModuleFields(List.of(new BaseModuleFieldValue(moduleField.getId(), "1")));

        MvcResult mvcResult = this.requestPostWithOkAndReturn(DEFAULT_ADD, request);
        Lead resultData = getResultData(mvcResult, Lead.class);
        Lead lead = leadMapper.selectByPrimaryKey(resultData.getId());
        Assertions.assertEquals(request.getName(), lead.getName());
        Assertions.assertEquals(request.getOwner(), lead.getOwner());

        // 校验字段
        //        List<BaseModuleFieldValue> fieldValues = getLeadFields(lead.getId())
        //                .stream().map(leadField -> {
        //                    BaseModuleFieldValue baseModuleFieldValue = BeanUtils.copyBean(new BaseModuleFieldValue(), leadField);
        //                    baseModuleFieldValue.setFieldValue(leadField.getFieldValue());
        //                    return baseModuleFieldValue;
        //                })
        //                .toList();
        //        Assertions.assertEquals(request.getModuleFields(), fieldValues);

        // 创建另一个客户
        request.setName("another");
        request.setPhone("18750920049");
        request.setOwner(InternalUser.ADMIN.getValue());
        mvcResult = this.requestPostWithOkAndReturn(DEFAULT_ADD, request);
        resultData = getResultData(mvcResult, Lead.class);
        anotherLead = leadMapper.selectByPrimaryKey(resultData.getId());

        // 校验请求成功数据
        addLead = lead;

        // 校验权限
        requestPostPermissionTest(PermissionConstants.LEAD_MANAGEMENT_ADD, DEFAULT_ADD, request);
    }

    private ModuleForm getModuleForm() {
        ModuleForm example = new ModuleForm();
        example.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        example.setFormKey(FormKey.CLUE.getKey());
        return moduleFormMapper.selectOne(example);
    }

    @Test
    @Order(2)
    void testUpdate() throws Exception {
        // 请求成功
        LeadUpdateRequest request = new LeadUpdateRequest();
        request.setId(addLead.getId());
        request.setName("aa11");
        request.setOwner(InternalUser.ADMIN.getValue());
        request.setProducts(List.of("cc", "dd"));
        this.requestPostWithOk(DEFAULT_UPDATE, request);
        // 校验请求成功数据
        Lead leadResult = leadMapper.selectByPrimaryKey(request.getId());
        Assertions.assertEquals(request.getName(), leadResult.getName());
        Assertions.assertEquals(request.getOwner(), leadResult.getOwner());

        // 不修改信息
        LeadUpdateRequest emptyRequest = new LeadUpdateRequest();
        emptyRequest.setId(addLead.getId());
        emptyRequest.setProducts(List.of("cc", "dd"));
        this.requestPostWithOk(DEFAULT_UPDATE, emptyRequest);

        // 校验权限
        requestPostPermissionTest(PermissionConstants.LEAD_MANAGEMENT_UPDATE, DEFAULT_UPDATE, request);
    }

    @Test
    @Order(2)
    void testUpdateStatus() throws Exception {
        // 请求成功
        LeadStatusUpdateRequest request = new LeadStatusUpdateRequest();
        request.setId(addLead.getId());
        request.setStage(LeadStatus.INTERESTED.name());
        this.requestPostWithOk(STATUS_UPDATE, request);
        // 校验请求成功数据
        Lead leadResult = leadMapper.selectByPrimaryKey(request.getId());
        Assertions.assertEquals(request.getStage(), leadResult.getStage());
        Assertions.assertEquals(addLead.getStage(), leadResult.getLastStage());
        addLead.setStage(request.getStage());

        // 校验权限
        requestPostPermissionTest(PermissionConstants.LEAD_MANAGEMENT_UPDATE, STATUS_UPDATE, request);
    }

    @Test
    @Order(3)
    void testGet() throws Exception {
        MvcResult mvcResult = this.requestGetWithOkAndReturn(DEFAULT_GET, addLead.getId());
        LeadGetResponse getResponse = getResultData(mvcResult, LeadGetResponse.class);

        // 校验请求成功数据
        Assertions.assertNotNull(getResponse.getOwnerName());
        if (!getResponse.getOwner().equals(InternalUser.ADMIN.getValue())) {
            Assertions.assertNotNull(getResponse.getDepartmentId());
            Assertions.assertNotNull(getResponse.getDepartmentName());
        }
        Assertions.assertNotNull(getResponse.getOptionMap().get("owner"));

        // 校验权限
        requestGetPermissionTest(PermissionConstants.LEAD_MANAGEMENT_READ, DEFAULT_GET, addLead.getId());
    }

    @Test
    @Order(3)
    void testPage() throws Exception {
        LeadPageRequest request = new LeadPageRequest();
        request.setCurrent(1);
        request.setPageSize(10);

        request.setViewId(InternalUserView.ALL.name());
        MvcResult mvcResult = this.requestPostWithOkAndReturn(DEFAULT_PAGE, request);
        Pager<List<LeadListResponse>> pageResult = getPageResult(mvcResult, LeadListResponse.class);
        List<LeadListResponse> leadList = pageResult.getList();

        Lead example = new Lead();
        example.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        example.setInSharedPool(false);
        Map<String, Lead> leadMap = leadMapper.select(example)
                .stream()
                .collect(Collectors.toMap(Lead::getId, Function.identity()));

        leadList.forEach(leadListResponse -> {
            Lead lead = leadMap.get(leadListResponse.getId());
            lead.setFrozen(Boolean.TRUE.equals(lead.getFrozen()));
            Lead responseLead = BeanUtils.copyBean(new Lead(), leadListResponse);
            responseLead.setOrganizationId(DEFAULT_ORGANIZATION_ID);
            responseLead.setInSharedPool(false);
            Assertions.assertEquals(lead, responseLead);
            Assertions.assertNotNull(leadListResponse.getOwnerName());
            if (!responseLead.getOwner().equals(InternalUser.ADMIN.getValue())) {
                Assertions.assertNotNull(leadListResponse.getDepartmentId());
                Assertions.assertNotNull(leadListResponse.getDepartmentName());
            }
        });

        request.setViewId(InternalUserView.SELF.name());
        this.requestPostWithOk(DEFAULT_PAGE, request);

        request.setViewId(InternalUserView.DEPARTMENT.name());
        this.requestPostWithOk(DEFAULT_PAGE, request);

        // 校验权限
        requestPostPermissionTest(PermissionConstants.LEAD_MANAGEMENT_READ, DEFAULT_PAGE, request);
    }

    @Test
    @Order(4)
    void testTransfer() throws Exception {
        LeadBatchTransferRequest request = new LeadBatchTransferRequest();
        request.setIds(List.of(addLead.getId()));
        request.setOwner(PERMISSION_USER_NAME);
        MvcResult mvcResult = this.requestPostWithOkAndReturn(BATCH_TRANSFER, request);

        getResultData(mvcResult, LeadGetResponse.class);

        // 校验请求成功数据
        Lead lead = leadMapper.selectByPrimaryKey(addLead.getId());
        Assertions.assertEquals(PERMISSION_USER_NAME, lead.getOwner());

        // 校验权限
        requestPostPermissionTest(PermissionConstants.LEAD_MANAGEMENT_TRANSFER, BATCH_TRANSFER, request);
    }

    @Test
    @Order(4)
    void testTab() throws Exception {
        MvcResult mvcResult = this.requestGetWithOkAndReturn(TAB);
        ResourceTabEnableDTO resultData = getResultData(mvcResult, ResourceTabEnableDTO.class);
        // 校验请求成功数据
        Assertions.assertTrue(resultData.getAll());
        Assertions.assertTrue(resultData.getDept());

        // 校验权限
        requestGetPermissionTest(PermissionConstants.LEAD_MANAGEMENT_READ, TAB);
    }

    @Test
    @Order(5)
    void transitionCustomer() throws Exception {
        Lead lead = leadMapper.selectByPrimaryKey(addLead.getId());
        lead.setTransitionType("NONE");
        lead.setTransitionId(null);
        leadMapper.updateById(lead);

        LeadTransitionCustomerRequest request = new LeadTransitionCustomerRequest();
        request.setClueId(addLead.getId());
        request.setName("cc");
        request.setOwner("admin");
        this.requestPostWithOk(TRANSITION_CUSTOMER, request);

        Lead transitionedLead = leadMapper.selectByPrimaryKey(addLead.getId());
        Assertions.assertEquals(FormKey.CUSTOMER.name(), transitionedLead.getTransitionType());
        String transitionId = transitionedLead.getTransitionId();
        Assertions.assertNotNull(transitionId);

        // 已转化的线索不能再次转化: 否则会重复创建客户并覆盖线索原有的转化关系
        LeadTransitionCustomerRequest repeatRequest = new LeadTransitionCustomerRequest();
        repeatRequest.setClueId(addLead.getId());
        repeatRequest.setName("cc-repeat");
        repeatRequest.setOwner("admin");
        int status = this.requestPost(TRANSITION_CUSTOMER, repeatRequest).andReturn().getResponse().getStatus();
        Assertions.assertEquals(400, status);
        Assertions.assertEquals(transitionId, leadMapper.selectByPrimaryKey(addLead.getId()).getTransitionId());

        // 校验权限
        requestPostPermissionsTest(List.of(PermissionConstants.CUSTOMER_MANAGEMENT_ADD,
                PermissionConstants.LEAD_MANAGEMENT_UPDATE), TRANSITION_CUSTOMER, request);
    }

    @Test
    @Order(10)
    void testDelete() throws Exception {
        requestGetPermissionTest(PermissionConstants.LEAD_MANAGEMENT_DELETE, DEFAULT_DELETE, addLead.getId());
        Assertions.assertNull(leadMapper.selectByPrimaryKey(addLead.getId()));

        List<LeadField> fields = getLeadFields(addLead.getId());
        Assertions.assertTrue(CollectionUtils.isEmpty(fields));
    }

    @Test
    @Order(11)
    void testBatchDelete() throws Exception {
        requestPostPermissionTest(PermissionConstants.LEAD_MANAGEMENT_DELETE, DEFAULT_BATCH_DELETE,
                List.of(anotherLead.getId()));
        Assertions.assertNull(leadMapper.selectByPrimaryKey(anotherLead.getId()));

        List<LeadField> fields = getLeadFields(anotherLead.getId());
        Assertions.assertTrue(CollectionUtils.isEmpty(fields));
    }

    @Test
    @Order(12)
    @Sql(scripts = {
            "/dml/init_clue_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    @Sql(scripts = {
            "/dml/cleanup_clue_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
    void testPageReservedDay() throws Exception {
        LeadAddRequest addRequest = new LeadAddRequest();
        addRequest.setName("aa");
        addRequest.setOwner("admin");
        addRequest.setContact("test");
        addRequest.setPhone("11111111111");
        addRequest.setProducts(List.of("cc"));
        this.requestPostWithOk(DEFAULT_ADD, addRequest);
        LeadPageRequest request = new LeadPageRequest();
        request.setCurrent(1);
        request.setPageSize(10);
        request.setViewId(InternalUserView.ALL.name());
        MvcResult mvcResult = this.requestPostWithOkAndReturn(DEFAULT_PAGE, request);
        Pager<List<LeadListResponse>> pageResult = getPageResult(mvcResult, LeadListResponse.class);
        List<LeadListResponse> leadList = pageResult.getList();
        leadList.forEach(lead -> batchIds.add(lead.getId()));
        BatchPoolReasonRequest reasonRequest = new BatchPoolReasonRequest();
        reasonRequest.setIds(batchIds);
        this.requestPostWithOk(BATCH_TO_POOL, reasonRequest);
    }

    @Test
    @Order(13)
    @Sql(scripts = {
            "/dml/init_clue_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    @Sql(scripts = {
            "/dml/cleanup_clue_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
    void testBatchToPool() throws Exception {
        LeadAddRequest addRequest = new LeadAddRequest();
        addRequest.setName("pool-permission-test");
        addRequest.setOwner(InternalUser.ADMIN.getValue());
        addRequest.setContact("test");
        addRequest.setPhone("11111111146611");
        Lead resource = getResultData(requestPostWithOkAndReturn(DEFAULT_ADD, addRequest), Lead.class);
        BatchPoolReasonRequest reasonRequest = new BatchPoolReasonRequest();
        reasonRequest.setIds(List.of(resource.getId()));
        reasonRequest.setPoolId("test_pool_id");
        requestPostPermissionTest(PermissionConstants.LEAD_MANAGEMENT_RECYCLE, BATCH_TO_POOL, reasonRequest);
        Assertions.assertTrue(leadMapper.selectByPrimaryKey(resource.getId()).getInSharedPool());
    }

    private List<LeadField> getLeadFields(String leadId) {
        LeadField example = new LeadField();
        example.setResourceId(leadId);
        return leadFieldMapper.select(example);
    }
}
