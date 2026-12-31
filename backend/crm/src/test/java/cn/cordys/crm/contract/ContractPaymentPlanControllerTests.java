package cn.cordys.crm.contract;

import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.crm.base.BaseTest;
import cn.cordys.crm.contract.constants.ContractPaymentPlanStatus;
import cn.cordys.crm.contract.domain.ContractPaymentPlan;
import cn.cordys.crm.contract.dto.request.ContractPaymentPlanAddRequest;
import cn.cordys.crm.contract.dto.request.ContractPaymentPlanPageRequest;
import cn.cordys.crm.contract.dto.request.ContractPaymentPlanUpdateRequest;
import cn.cordys.crm.contract.dto.response.ContractPaymentPlanGetResponse;
import cn.cordys.crm.contract.dto.response.ContractPaymentPlanListResponse;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@Sql(scripts = "/dml/init_payment_plan_parent_test.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
@Sql(scripts = "/dml/cleanup_payment_plan_parent_test.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_CLASS)
class ContractPaymentPlanControllerTests extends BaseTest {
    private static final String BASE_PATH = "/contract/payment-plan/";
    private static final String TAB = "tab";

    private static ContractPaymentPlan addContractPaymentPlan;

    @Resource
    private BaseMapper<ContractPaymentPlan> contractPaymentPlanMapper;

    @Override
    protected String getBasePath() {
        return BASE_PATH;
    }

    @Test
    @Order(0)
    void testPageEmpty() throws Exception {
        ContractPaymentPlanPageRequest request = new ContractPaymentPlanPageRequest();
        request.setCurrent(1);
        request.setPageSize(10);

        MvcResult mvcResult = this.requestPostWithOkAndReturn(DEFAULT_PAGE, request);
        Pager<List<ContractPaymentPlanListResponse>> pageResult = getPageResult(mvcResult,
                ContractPaymentPlanListResponse.class);

        // 校验权限
        requestPostPermissionTest(PermissionConstants.CONTRACT_PAYMENT_PLAN_READ, DEFAULT_PAGE, request);
    }

    @Test
    @Order(0)
    void testTab() throws Exception {
        this.requestGetWithOkAndReturn(TAB);
        // 校验权限
        requestGetPermissionTest(PermissionConstants.CONTRACT_PAYMENT_PLAN_READ, TAB);
    }

    @Test
    @Order(1)
    void testAdd() throws Exception {
        // 请求成功
        ContractPaymentPlanAddRequest request = new ContractPaymentPlanAddRequest();
        request.setName("test");
        request.setOwner(InternalUser.ADMIN.getValue());
        request.setPlanStatus(ContractPaymentPlanStatus.PENDING.name());
        ModuleFormConfigDTO config = getResultData(requestGetWithOkAndReturn("module/form"), ModuleFormConfigDTO.class);
        var contract = config.getFields().stream()
                .filter(field -> "contractPaymentPlanContract".equals(field.getInternalKey())).findFirst().orElseThrow();
        Assertions.assertNull(contract.getBusinessKey());
        request.setModuleFields(List.of(new BaseModuleFieldValue(contract.getId(), "test-contract")));
        MvcResult mvcResult = this.requestPostWithOkAndReturn(DEFAULT_ADD, request);
        ContractPaymentPlan resultData = getResultData(mvcResult, ContractPaymentPlan.class);
        ContractPaymentPlan contractPaymentPlan = contractPaymentPlanMapper.selectByPrimaryKey(resultData.getId());

        // 校验请求成功数据
        addContractPaymentPlan = contractPaymentPlan;
        Assertions.assertEquals(request.getName(), contractPaymentPlan.getName());

        // 校验权限
        requestPostPermissionsTest(List.of(PermissionConstants.CONTRACT_PAYMENT_PLAN_ADD,
                PermissionConstants.CONTRACT_READ), DEFAULT_ADD, request);
    }

    @Test
    @Order(2)
    void testUpdate() throws Exception {
        // 请求成功
        ContractPaymentPlanUpdateRequest request = new ContractPaymentPlanUpdateRequest();
        request.setId(addContractPaymentPlan.getId());
        request.setName("updated-test");
        this.requestPostWithOk(DEFAULT_UPDATE, request);
        // 校验请求成功数据
        ContractPaymentPlan userContractPaymentPlanResult = contractPaymentPlanMapper
                .selectByPrimaryKey(request.getId());
        Assertions.assertEquals(request.getName(), userContractPaymentPlanResult.getName());

        // 不修改信息
        ContractPaymentPlanUpdateRequest emptyRequest = new ContractPaymentPlanUpdateRequest();
        emptyRequest.setId(addContractPaymentPlan.getId());
        emptyRequest.setName(request.getName());
        this.requestPostWithOk(DEFAULT_UPDATE, emptyRequest);

        // 校验权限
        requestPostPermissionTest(PermissionConstants.CONTRACT_PAYMENT_PLAN_UPDATE, DEFAULT_UPDATE, request);
    }

    @Test
    @Order(3)
    void testGet() throws Exception {
        MvcResult mvcResult = this.requestGetWithOkAndReturn(DEFAULT_GET, addContractPaymentPlan.getId());
        ContractPaymentPlanGetResponse getResponse = getResultData(mvcResult, ContractPaymentPlanGetResponse.class);

        // 校验请求成功数据
        ContractPaymentPlan contractPaymentPlan = contractPaymentPlanMapper
                .selectByPrimaryKey(addContractPaymentPlan.getId());
        ContractPaymentPlan responseContractPaymentPlan = BeanUtils.copyBean(new ContractPaymentPlan(), getResponse);
        Assertions.assertEquals(responseContractPaymentPlan, contractPaymentPlan);
        Assertions.assertTrue(getResponse.getModuleFields().stream()
                .anyMatch(field -> "test-contract".equals(field.getFieldValue())));

        // 校验权限
        requestGetPermissionTest(PermissionConstants.CONTRACT_PAYMENT_PLAN_READ, DEFAULT_GET,
                addContractPaymentPlan.getId());
    }

    @Test
    @Order(4)
    void testPage() throws Exception {
        ContractPaymentPlanPageRequest request = new ContractPaymentPlanPageRequest();
        request.setCurrent(1);
        request.setPageSize(10);

        MvcResult mvcResult = this.requestPostWithOkAndReturn(DEFAULT_PAGE, request);
        Pager<List<ContractPaymentPlanListResponse>> pageResult = getPageResult(mvcResult,
                ContractPaymentPlanListResponse.class);
        List<ContractPaymentPlanListResponse> contractPaymentPlanList = pageResult.getList();

        // 校验权限
        requestPostPermissionTest(PermissionConstants.CONTRACT_PAYMENT_PLAN_READ, DEFAULT_PAGE, request);
    }

    @Test
    @Order(10)
    void delete() throws Exception {
        requestGetPermissionTest(PermissionConstants.CONTRACT_PAYMENT_PLAN_DELETE, DEFAULT_DELETE,
                addContractPaymentPlan.getId());
        ContractPaymentPlan contractPaymentPlan = contractPaymentPlanMapper
                .selectByPrimaryKey(addContractPaymentPlan.getId());
        Assertions.assertNull(contractPaymentPlan);
    }
}
