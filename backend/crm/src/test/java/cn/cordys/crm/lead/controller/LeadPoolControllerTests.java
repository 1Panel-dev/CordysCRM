package cn.cordys.crm.lead.controller;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.dto.BasePageRequest;
import cn.cordys.common.dto.SortRequest;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.base.BaseTest;
import cn.cordys.crm.lead.domain.LeadPool;
import cn.cordys.crm.lead.dto.LeadPoolDTO;
import cn.cordys.crm.lead.dto.LeadPoolPickRuleDTO;
import cn.cordys.crm.lead.dto.LeadPoolRecycleRuleDTO;
import cn.cordys.crm.lead.dto.request.LeadPoolAddRequest;
import cn.cordys.crm.lead.dto.request.LeadPoolUpdateRequest;
import cn.cordys.crm.system.dto.RuleConditionDTO;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Set;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class LeadPoolControllerTests extends BaseTest {

    private static LeadPoolDTO testLeadPool;

    @Test
    @Order(1)
    void emptyPage() throws Exception {
        MvcResult mvcResult = this.requestPostWithOkAndReturn("/lead-pool/page", createPageRequest());
        Pager<List<LeadPoolDTO>> result = getPageResult(mvcResult, LeadPoolDTO.class);
        assert result.getList().isEmpty();
    }

    @Test
    @Order(2)
    void add() throws Exception {
        LeadPool leadPool = createLeadPool();
        LeadPoolAddRequest request = new LeadPoolAddRequest();
        BeanUtils.copyBean(request, leadPool);
        request.setOwnerIds(List.of("cc"));
        request.setScopeIds(List.of("cc"));
        LeadPoolPickRuleDTO pickRule = LeadPoolPickRuleDTO.builder()
                .pickNumber(1).limitOnNumber(true).pickIntervalDays(1).limitPreOwner(true).limitNew(false).build();
        request.setPickRule(pickRule);
        RuleConditionDTO condition = new RuleConditionDTO();
        condition.setColumn("name");
        condition.setOperator("=");
        condition.setValue("cc");
        LeadPoolRecycleRuleDTO recycleRule = LeadPoolRecycleRuleDTO.builder().conditions(List.of(condition)).build();
        request.setRecycleRule(recycleRule);
        request.setHiddenFieldIds(Set.of(BusinessModuleField.CLUE_NAME.getKey()));
        this.requestPostWithOk("/lead-pool/add", request);
    }

    @Test
    @Order(3)
    void page() throws Exception {
        BasePageRequest request = createPageRequest();
        request.setSort(new SortRequest("name", "desc"));
        MvcResult mvcResult = this.requestPostWithOkAndReturn("/lead-pool/page", request);
        Pager<List<LeadPoolDTO>> result = getPageResult(mvcResult, LeadPoolDTO.class);
        assert result.getList().size() == 1;
        testLeadPool = result.getList().getFirst();
    }

    @Test
    @Order(4)
    void update() throws Exception {
        LeadPool leadPool = createLeadPool();
        leadPool.setId(testLeadPool.getId());
        LeadPoolUpdateRequest request = new LeadPoolUpdateRequest();
        BeanUtils.copyBean(request, leadPool);
        request.setOwnerIds(List.of("cc"));
        request.setScopeIds(List.of("cc"));
        LeadPoolPickRuleDTO pickRule = LeadPoolPickRuleDTO.builder()
                .pickNumber(1).limitOnNumber(true).pickIntervalDays(1).limitPreOwner(true).build();
        pickRule.setLimitNew(false);
        request.setPickRule(pickRule);
        LeadPoolRecycleRuleDTO recycleRule = LeadPoolRecycleRuleDTO.builder().build();
        request.setRecycleRule(recycleRule);
        request.setHiddenFieldIds(Set.of(BusinessModuleField.CUSTOMER_OWNER.getKey()));
        this.requestPostWithOk("/lead-pool/update", request);
    }

    @Test
    @Order(5)
    void switchStatus() throws Exception {
        MvcResult mvcResult = this.requestGet("/lead-pool/switch/default-pool").andExpect(status().is5xxServerError())
                .andReturn();
        assert mvcResult.getResponse().getContentAsString().contains(Translator.get("clue_pool_not_exist"));
        this.requestGetWithOk("/lead-pool/switch/" + testLeadPool.getId());
    }

    @Test
    @Order(6)
    void delete() throws Exception {
        MvcResult mvcResult = this.requestGet("/lead-pool/delete/default-pool").andExpect(status().is5xxServerError())
                .andReturn();
        assert mvcResult.getResponse().getContentAsString().contains(Translator.get("clue_pool_not_exist"));
        this.requestGetWithOk("/lead-pool/delete/" + testLeadPool.getId());
    }

    private BasePageRequest createPageRequest() {
        BasePageRequest request = new BasePageRequest();
        request.setCurrent(1);
        request.setPageSize(10);
        return request;
    }

    private LeadPool createLeadPool() {
        LeadPool leadPool = new LeadPool();
        leadPool.setName("default-clue-pool");
        leadPool.setScopeId(JSON.toJSONString(List.of("default-dp")));
        leadPool.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        leadPool.setEnable(true);
        leadPool.setAuto(true);
        return leadPool;
    }
}
