package cn.cordys.crm.customer.controller;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.InternalUserView;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.dto.BasePageRequest;
import cn.cordys.common.dto.ChartAnalysisRequest;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.dto.ResourceTabEnableDTO;
import cn.cordys.common.dto.chart.ChartCategoryAxisConfig;
import cn.cordys.common.dto.chart.ChartConfig;
import cn.cordys.common.dto.chart.ChartValueAxisConfig;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.base.BaseTest;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.domain.CustomerField;
import cn.cordys.crm.customer.dto.request.CustomerAddRequest;
import cn.cordys.crm.customer.dto.request.CustomerBatchTransferRequest;
import cn.cordys.crm.customer.dto.request.CustomerContractPageRequest;
import cn.cordys.crm.customer.dto.request.CustomerContractPaymentPlanPageRequest;
import cn.cordys.crm.customer.dto.request.CustomerMergeRequest;
import cn.cordys.crm.customer.dto.request.CustomerOpportunityPageRequest;
import cn.cordys.crm.customer.dto.request.CustomerPageRequest;
import cn.cordys.crm.customer.dto.request.CustomerUpdateRequest;
import cn.cordys.crm.customer.dto.response.CustomerGetResponse;
import cn.cordys.crm.customer.dto.response.CustomerListResponse;
import cn.cordys.crm.system.domain.ExportTask;
import cn.cordys.crm.system.domain.ModuleField;
import cn.cordys.crm.system.domain.ModuleForm;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.request.BatchPoolReasonRequest;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.ExportTaskCenterService;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.Strings;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class CustomerControllerTests extends BaseTest {
    protected static final String MODULE_FORM = "module/form";
    protected static final String BATCH_TRANSFER = "batch/transfer";
    protected static final String TAB = "tab";
    protected static final String BATCH_TO_POOL = "batch/to-pool";
    protected static final String OPTION = "option";
    protected static final String OPPORTUNITY_PAGE = "opportunity/page";
    protected static final String EXPORT_ALL = "export-all";
    protected static final String EXPORT_SELECT = "export-select";
    protected static final String MERGE = "merge";
    protected static final String CHART = "chart";
    protected static final String CONTRACT_PAGE = "contract/page";
    protected static final String CONTRACT_PAYMENT_PLAN_PAGE = "contract/payment-plan/page";
    private static final String BASE_PATH = "/account/";
    private static Customer addCustomer;
    private static Customer anotherCustomer;
    private static ModuleFormConfigDTO moduleFormConfig;
    @Resource
    private BaseMapper<Customer> customerMapper;
    @Resource
    private JdbcTemplate jdbc;
    @Resource
    private BaseMapper<CustomerField> customerFieldMapper;
    @Resource
    private BaseMapper<ModuleField> moduleFieldMapper;
    @Resource
    private BaseMapper<ModuleForm> moduleFormMapper;
    @Resource
    private BaseMapper<ExportTask> exportTaskBaseMapper;
    @Resource
    private ExportTaskCenterService exportTaskCenterService;

    @Override
    protected String getBasePath() {
        return BASE_PATH;
    }

    @Test
    @Order(0)
    void testModuleField() throws Exception {
        MvcResult mvcResult = this.requestGetWithOkAndReturn(MODULE_FORM);
        moduleFormConfig = getResultData(mvcResult, ModuleFormConfigDTO.class);
    }

    @Test
    @Order(0)
    void testPageEmpty() throws Exception {
        CustomerPageRequest request = new CustomerPageRequest();
        request.setCurrent(1);
        request.setPageSize(10);

        this.requestPostWithOkAndReturn(DEFAULT_PAGE, request);

        // 校验权限
        requestPostPermissionTest(PermissionConstants.CUSTOMER_MANAGEMENT_READ, DEFAULT_PAGE, request);
    }

    @Test
    @Order(1)
    void testAdd() throws Exception {
        ModuleForm moduleForm = getModuleForm();

        ModuleField example = new ModuleField();
        example.setFormId(moduleForm.getId());
        ModuleField moduleField = moduleFieldMapper.select(example)
                .stream()
                .filter(field -> Strings.CS.equals(field.getInternalKey(), "customerLevel"))
                .findFirst().orElse(null);

        // 请求成功
        CustomerAddRequest request = new CustomerAddRequest();
        request.setName("aa");
        request.setOwner("bb");
        Assertions.assertNotNull(moduleField);
        request.setModuleFields(List.of(new BaseModuleFieldValue(moduleField.getId(), "1")));

        MvcResult mvcResult = this.requestPostWithOkAndReturn(DEFAULT_ADD, request);
        Customer resultData = getResultData(mvcResult, Customer.class);
        Customer customer = customerMapper.selectByPrimaryKey(resultData.getId());
        Assertions.assertEquals(request.getName(), customer.getName());
        Assertions.assertEquals(request.getOwner(), customer.getOwner());

        // 校验字段
        List<BaseModuleFieldValue> fieldValues = getCustomerFields(customer.getId())
                .stream().map(customerField -> {
                    BaseModuleFieldValue baseModuleFieldValue = BeanUtils.copyBean(new BaseModuleFieldValue(),
                            customerField);
                    baseModuleFieldValue.setFieldValue(customerField.getFieldValue().toString());
                    return baseModuleFieldValue;
                })
                .toList();
        Assertions.assertEquals(request.getModuleFields(), fieldValues);

        // 创建另一个客户
        request.setName("another");
        request.setOwner(InternalUser.ADMIN.getValue());
        mvcResult = this.requestPostWithOkAndReturn(DEFAULT_ADD, request);
        resultData = getResultData(mvcResult, Customer.class);
        anotherCustomer = customerMapper.selectByPrimaryKey(resultData.getId());

        // 校验请求成功数据
        addCustomer = customer;

        // 校验权限
        requestPostPermissionTest(PermissionConstants.CUSTOMER_MANAGEMENT_ADD, DEFAULT_ADD, request);
    }

    private ModuleForm getModuleForm() {
        ModuleForm example = new ModuleForm();
        example.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        example.setFormKey(FormKey.CUSTOMER.getKey());
        return moduleFormMapper.selectOne(example);
    }

    @Test
    @Order(2)
    void testUpdate() throws Exception {
        // 请求成功
        CustomerUpdateRequest request = new CustomerUpdateRequest();
        request.setId(addCustomer.getId());
        request.setName("aa11");
        request.setOwner(InternalUser.ADMIN.getValue());
        this.requestPostWithOk(DEFAULT_UPDATE, request);
        // 校验请求成功数据
        Customer customerResult = customerMapper.selectByPrimaryKey(request.getId());
        Assertions.assertEquals(request.getName(), customerResult.getName());
        Assertions.assertEquals(request.getOwner(), customerResult.getOwner());

        // 不修改信息
        CustomerUpdateRequest emptyRequest = new CustomerUpdateRequest();
        emptyRequest.setId(addCustomer.getId());
        this.requestPostWithOk(DEFAULT_UPDATE, emptyRequest);

        addCustomer = customerMapper.selectByPrimaryKey(addCustomer.getId());

        // 校验权限
        requestPostPermissionTest(PermissionConstants.CUSTOMER_MANAGEMENT_UPDATE, DEFAULT_UPDATE, request);
    }

    @Test
    @Order(3)
    void testGet() throws Exception {
        MvcResult mvcResult = this.requestGetWithOkAndReturn(DEFAULT_GET, addCustomer.getId());
        CustomerGetResponse getResponse = getResultData(mvcResult, CustomerGetResponse.class);

        // 校验请求成功数据
        Customer customer = customerMapper.selectByPrimaryKey(addCustomer.getId());
        Customer responseCustomer = BeanUtils.copyBean(new Customer(), getResponse);
        responseCustomer.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        responseCustomer.setInSharedPool(false);
        responseCustomer.setCollectionTime(addCustomer.getCollectionTime());
        Assertions.assertEquals(responseCustomer, customer);
        Assertions.assertNotNull(getResponse.getOwnerName());
        if (!getResponse.getOwner().equals(InternalUser.ADMIN.getValue())) {
            Assertions.assertNotNull(getResponse.getDepartmentId());
            Assertions.assertNotNull(getResponse.getDepartmentName());
        }

        // 校验权限
        requestGetPermissionTest(PermissionConstants.CUSTOMER_MANAGEMENT_READ, DEFAULT_GET, addCustomer.getId());
    }

    @Test
    @Order(3)
    void testPage() throws Exception {
        CustomerPageRequest request = new CustomerPageRequest();
        request.setCurrent(1);
        request.setPageSize(10);

        request.setViewId(InternalUserView.ALL.name());
        MvcResult mvcResult = this.requestPostWithOkAndReturn(DEFAULT_PAGE, request);
        Pager<List<CustomerListResponse>> pageResult = getPageResult(mvcResult, CustomerListResponse.class);
        List<CustomerListResponse> customerList = pageResult.getList();

        Customer example = new Customer();
        example.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        example.setInSharedPool(false);
        Map<String, Customer> customerMap = customerMapper.select(example)
                .stream()
                .collect(Collectors.toMap(Customer::getId, Function.identity()));

        customerList.forEach(customerListResponse -> {
            Customer customer = customerMap.get(customerListResponse.getId());
            Customer responseCustomer = BeanUtils.copyBean(new Customer(), customerListResponse);
            responseCustomer.setOrganizationId(DEFAULT_ORGANIZATION_ID);
            responseCustomer.setInSharedPool(false);
            Assertions.assertEquals(customer.getName(), responseCustomer.getName());
        });

        request.setViewId(InternalUserView.SELF.name());
        this.requestPostWithOk(DEFAULT_PAGE, request);

        request.setViewId(InternalUserView.DEPARTMENT.name());
        this.requestPostWithOk(DEFAULT_PAGE, request);

        request.setViewId(InternalUserView.CUSTOMER_COLLABORATION.name());
        this.requestPostWithOk(DEFAULT_PAGE, request);

        // 校验权限
        requestPostPermissionTest(PermissionConstants.CUSTOMER_MANAGEMENT_READ, DEFAULT_PAGE, request);
    }

    @Test
    @Order(3)
    void testContractPage() throws Exception {
        CustomerContractPageRequest request = new CustomerContractPageRequest();
        request.setCurrent(1);
        request.setPageSize(10);
        request.setCustomerId(addCustomer.getId());

        request.setViewId(InternalUserView.ALL.name());
        this.requestPostWithOkAndReturn(CONTRACT_PAGE, request);

        // 校验权限
        requestPostPermissionsTest(
                List.of(PermissionConstants.CUSTOMER_MANAGEMENT_READ, PermissionConstants.CONTRACT_READ), CONTRACT_PAGE,
                request);
    }

    @Test
    @Order(3)
    void testContractPaymentPlanPage() throws Exception {
        CustomerContractPaymentPlanPageRequest request = new CustomerContractPaymentPlanPageRequest();
        request.setCurrent(1);
        request.setPageSize(10);
        request.setCustomerId(addCustomer.getId());

        request.setViewId(InternalUserView.ALL.name());
        this.requestPostWithOkAndReturn(CONTRACT_PAYMENT_PLAN_PAGE, request);

        // 校验权限
        requestPostPermissionsTest(
                List.of(PermissionConstants.CUSTOMER_MANAGEMENT_READ, PermissionConstants.CONTRACT_PAYMENT_PLAN_READ),
                CONTRACT_PAYMENT_PLAN_PAGE, request);
    }

    @Test
    @Order(4)
    void testChart() throws Exception {
        ChartAnalysisRequest request = new ChartAnalysisRequest();

        for (BaseField field : moduleFormConfig.getFields().subList(0, 5)) {
            ChartConfig chartConfig = new ChartConfig();
            ChartCategoryAxisConfig chartCategoryAxisConfig = new ChartCategoryAxisConfig();
            chartCategoryAxisConfig.setFieldId(field.getId());
            chartConfig.setCategoryAxis(chartCategoryAxisConfig);
            ChartValueAxisConfig chartValueAxisConfig = new ChartValueAxisConfig();
            chartValueAxisConfig.setFieldId(field.getId());
            chartConfig.setValueAxis(chartValueAxisConfig);
            request.setChartConfig(chartConfig);
            this.requestPostWithOkAndReturn(CHART, request);
        }

        // 校验权限
        requestPostPermissionTest(PermissionConstants.CUSTOMER_MANAGEMENT_READ, CHART, request);
    }

    @Test
    @Order(6)
    void testTransfer() throws Exception {
        CustomerBatchTransferRequest request = new CustomerBatchTransferRequest();
        request.setIds(List.of(addCustomer.getId()));
        request.setOwner(PERMISSION_USER_NAME);
        MvcResult mvcResult = this.requestPostWithOkAndReturn(BATCH_TRANSFER, request);

        getResultData(mvcResult, CustomerGetResponse.class);

        // 校验请求成功数据
        Customer customer = customerMapper.selectByPrimaryKey(addCustomer.getId());
        Assertions.assertEquals(PERMISSION_USER_NAME, customer.getOwner());

        // 校验权限
        requestPostPermissionTest(PermissionConstants.CUSTOMER_MANAGEMENT_TRANSFER, BATCH_TRANSFER, request);
    }

    @Test
    @Order(7)
    void testOption() throws Exception {
        BasePageRequest request = new BasePageRequest();
        request.setCurrent(1);
        request.setPageSize(10);
        MvcResult mvcResult = this.requestPostWithOkAndReturn(OPTION, request);

        List<OptionDTO> options = getPageResult(mvcResult, OptionDTO.class).getList();

        Assertions.assertTrue(CollectionUtils.isNotEmpty(options));

        request.setKeyword(addCustomer.getName());
        mvcResult = this.requestPostWithOkAndReturn(OPTION, request);
        options = getPageResult(mvcResult, OptionDTO.class).getList();

        Assertions.assertEquals(1, options.size());
        Assertions.assertEquals(addCustomer.getId(), options.getFirst().getId());
        Assertions.assertEquals(addCustomer.getName(), options.getFirst().getName());

        // 校验权限
        requestPostPermissionTest(PermissionConstants.CUSTOMER_MANAGEMENT_READ, OPTION, request);
    }

    @Test
    @Order(8)
    void testTab() throws Exception {
        MvcResult mvcResult = this.requestGetWithOkAndReturn(TAB);
        ResourceTabEnableDTO resultData = getResultData(mvcResult, ResourceTabEnableDTO.class);
        // 校验请求成功数据
        Assertions.assertTrue(resultData.getAll());
        Assertions.assertTrue(resultData.getDept());

        // 校验权限
        requestGetPermissionTest(PermissionConstants.CUSTOMER_MANAGEMENT_READ, TAB);
    }

    @Test
    @Order(10)
    void testDelete() throws Exception {
        requestGetPermissionTest(PermissionConstants.CUSTOMER_MANAGEMENT_DELETE, DEFAULT_DELETE, addCustomer.getId());
        Assertions.assertNull(customerMapper.selectByPrimaryKey(addCustomer.getId()));

        List<CustomerField> fields = getCustomerFields(addCustomer.getId());
        Assertions.assertTrue(CollectionUtils.isEmpty(fields));
    }

    @Test
    @Order(11)
    void testBatchDelete() throws Exception {
        requestPostPermissionTest(PermissionConstants.CUSTOMER_MANAGEMENT_DELETE, DEFAULT_BATCH_DELETE,
                List.of(anotherCustomer.getId()));
        Assertions.assertNull(customerMapper.selectByPrimaryKey(anotherCustomer.getId()));

        List<CustomerField> fields = getCustomerFields(anotherCustomer.getId());
        Assertions.assertTrue(CollectionUtils.isEmpty(fields));
    }

    @Test
    @Order(12)
    @Sql(scripts = {
            "/dml/init_customer_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    @Sql(scripts = {
            "/dml/cleanup_customer_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
    void testPageReservedDay() throws Exception {
        CustomerAddRequest addRequest = new CustomerAddRequest();
        addRequest.setName("reserved-day-customer");
        addRequest.setOwner(InternalUser.ADMIN.getValue());
        Customer customer = getResultData(requestPostWithOkAndReturn(DEFAULT_ADD, addRequest), Customer.class);
        CustomerPageRequest request = new CustomerPageRequest();
        request.setCurrent(1);
        request.setPageSize(10);
        request.setViewId(InternalUserView.ALL.name());
        request.setKeyword(customer.getName());
        MvcResult mvcResult = this.requestPostWithOkAndReturn(DEFAULT_PAGE, request);
        Pager<List<CustomerListResponse>> pageResult = getPageResult(mvcResult, CustomerListResponse.class);
        Assertions.assertTrue(pageResult.getList().stream().anyMatch(item -> customer.getId().equals(item.getId())));
        BatchPoolReasonRequest reasonRequest = new BatchPoolReasonRequest();
        reasonRequest.setIds(List.of(customer.getId()));
        this.requestPostWithOk(BATCH_TO_POOL, reasonRequest);
    }

    @Test
    @Order(13)
    @Sql(scripts = {
            "/dml/init_customer_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
    @Sql(scripts = {
            "/dml/cleanup_customer_test.sql" }, config = @SqlConfig(encoding = "utf-8", transactionMode = SqlConfig.TransactionMode.ISOLATED), executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
    void testBatchToPool() throws Exception {
        CustomerAddRequest addRequest = new CustomerAddRequest();
        addRequest.setName("pool-permission-test");
        addRequest.setOwner(InternalUser.ADMIN.getValue());
        Customer resource = getResultData(requestPostWithOkAndReturn(DEFAULT_ADD, addRequest), Customer.class);
        BatchPoolReasonRequest reasonRequest = new BatchPoolReasonRequest();
        reasonRequest.setIds(List.of(resource.getId()));
        reasonRequest.setPoolId("test_pool_id");
        requestPostPermissionTest(PermissionConstants.CUSTOMER_MANAGEMENT_RECYCLE, BATCH_TO_POOL, reasonRequest);
        Assertions.assertTrue(customerMapper.selectByPrimaryKey(resource.getId()).getInSharedPool());
    }

    @Test
    @Order(2)
    void testOpportunityPage() throws Exception {
        CustomerOpportunityPageRequest request = new CustomerOpportunityPageRequest();
        request.setCurrent(1);
        request.setPageSize(10);
        request.setCustomerId(addCustomer.getId());
        this.requestPostWithOk(OPPORTUNITY_PAGE, request);
        // check permission
        requestPostPermissionsTest(
                List.of(PermissionConstants.CUSTOMER_MANAGEMENT_READ, PermissionConstants.OPPORTUNITY_MANAGEMENT_READ),
                OPPORTUNITY_PAGE, request);
    }

    @Test
    @Order(15)
    void testMerge() throws Exception {
        CustomerMergeRequest mergeRequest = new CustomerMergeRequest();
        mergeRequest.setMergeIds(List.of("test-id"));
        mergeRequest.setToMergeId("test-id");
        mergeRequest.setOwnerId("admin");
        MvcResult mvcResult = this.requestPost(MERGE, mergeRequest).andExpect(status().is5xxServerError()).andReturn();
        assert mvcResult.getResponse().getContentAsString().contains(Translator.get("no.customer.merge.data"));
        Customer targetCustomer = addMergeCustomer("merge-target");
        Customer sourceCustomer = addMergeCustomer("merge-source");
        mergeRequest.setMergeIds(List.of(sourceCustomer.getId()));
        mergeRequest.setToMergeId(targetCustomer.getId());
        this.requestPostWithOk(MERGE, mergeRequest);
        Assertions.assertNull(customerMapper.selectByPrimaryKey(sourceCustomer.getId()));

        // 每次权限请求使用独立来源，避免合并删除来源后影响后续校验。
        Customer permissionSource = addMergeCustomer("merge-permission-source");
        Customer deniedSource = addMergeCustomer("merge-denied-source");
        var permissionSourceIterator = List.of(permissionSource.getId(), deniedSource.getId()).iterator();
        requestPermissionTest(PermissionConstants.CUSTOMER_MANAGEMENT_MERGE, MERGE, () -> {
            mergeRequest.setMergeIds(List.of(permissionSourceIterator.next()));
            return getPermissionPostRequestBuilder(MERGE, mergeRequest);
        });
        Assertions.assertNull(customerMapper.selectByPrimaryKey(permissionSource.getId()));
        Assertions.assertNotNull(customerMapper.selectByPrimaryKey(deniedSource.getId()));
    }

    @Test
    @Transactional
    void mergeMovesContactsWithMissingOrDistinctPhonesAndKeepsTheExistingPhoneUnique() throws Exception {
        String target = addMergeCustomer("merge-contact-target").getId();
        String source = addMergeCustomer("merge-contact-source").getId();
        // 默认手机号唯一。模拟历史记录中的空值，以及启用查重前已有的重复手机号。
        insertMergeContact("target-null", target, null);
        insertMergeContact("target-empty", target, "");
        insertMergeContact("target-phone", target, "13800000001");
        insertMergeContact("source-null", source, null);
        insertMergeContact("source-empty", source, "");
        insertMergeContact("source-distinct", source, "13800000002");
        insertMergeContact("source-duplicate", source, "13800000001");
        CustomerMergeRequest request = new CustomerMergeRequest();
        request.setMergeIds(List.of(source));
        request.setToMergeId(target);
        request.setOwnerId(InternalUser.ADMIN.getValue());

        requestPostWithOk(MERGE, request);

        Assertions.assertNull(customerMapper.selectByPrimaryKey(source));
        Assertions.assertEquals(List.of("source-distinct", "source-empty", "source-null", "target-empty",
                "target-null", "target-phone"), jdbc.queryForList(
                "select id from customer_contact where customer_id = ? order by id", String.class, target));
    }

    private void insertMergeContact(String id, String customerId, String phone) {
        jdbc.update("""
                insert into customer_contact (id, customer_id, name, phone, owner, organization_id,
                                              create_user, update_user, create_time, update_time)
                values (?, ?, ?, ?, 'admin', ?, 'admin', 'admin', 1, 1)
                """, id, customerId, id, phone, DEFAULT_ORGANIZATION_ID);
    }

    private Customer addMergeCustomer(String name) throws Exception {
        CustomerAddRequest addRequest = new CustomerAddRequest();
        addRequest.setName(name);
        addRequest.setOwner(InternalUser.ADMIN.getValue());
        return getResultData(requestPostWithOkAndReturn(DEFAULT_ADD, addRequest), Customer.class);
    }

    private List<CustomerField> getCustomerFields(String customerId) {
        CustomerField example = new CustomerField();
        example.setResourceId(customerId);
        return customerFieldMapper.select(example);
    }

}
