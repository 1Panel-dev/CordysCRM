package cn.cordys.crm.lead.controller;

import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.crm.base.BaseTest;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.domain.LeadOwner;
import cn.cordys.crm.lead.dto.request.LeadAddRequest;
import cn.cordys.crm.lead.dto.request.LeadBatchTransferRequest;
import cn.cordys.crm.lead.dto.response.LeadOwnerListResponse;
import cn.cordys.crm.lead.service.LeadOwnerHistoryService;
import cn.cordys.crm.lead.service.LeadService;
import jakarta.annotation.Resource;
import org.apache.commons.collections4.CollectionUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LeadOwnerHistoryControllerTests extends BaseTest {
    protected static final String LIST = "list/{0}";
    private static final String BASE_PATH = "/lead/owner/history/";
    private static Lead addLead;

    @Resource
    private LeadOwnerHistoryService leadOwnerHistoryService;

    @Resource
    private LeadService leadService;

    @Override
    protected String getBasePath() {
        return BASE_PATH;
    }

    @Test
    @Order(0)
    void testListEmpty() throws Exception {
        MvcResult mvcResult = this.requestGetWithOkAndReturn(LIST, "111");
        List<LeadOwnerListResponse> list = getResultDataArray(mvcResult, LeadOwnerListResponse.class);
        Assertions.assertTrue(CollectionUtils.isEmpty(list));

        // 校验权限
        requestGetPermissionTest(PermissionConstants.LEAD_MANAGEMENT_READ, LIST, "111");
    }

    @Test
    @Order(1)
    void testAdd() {
        LeadAddRequest leadAddRequest = new LeadAddRequest();
        leadAddRequest.setName(UUID.randomUUID().toString());
        leadAddRequest.setOwner(InternalUser.ADMIN.getValue());
        leadAddRequest.setProducts(List.of("cc"));
        addLead = leadService.add(leadAddRequest, InternalUser.ADMIN.getValue(), DEFAULT_ORGANIZATION_ID);

        LeadOwner leadOwner = leadOwnerHistoryService.add(addLead, InternalUser.ADMIN.getValue(), false);
        // 校验成功数据
        Assertions.assertEquals(leadOwner.getClueId(), addLead.getId());
        Assertions.assertEquals(leadOwner.getOperator(), InternalUser.ADMIN.getValue());
        Assertions.assertEquals(leadOwner.getCollectionTime(), addLead.getCollectionTime());
        Assertions.assertEquals(leadOwner.getOwner(), addLead.getOwner());
    }

    @Test
    @Order(2)
    void testBatchAdd() throws Exception {
        LeadBatchTransferRequest transferRequest = new LeadBatchTransferRequest();
        transferRequest.setIds(List.of(addLead.getId()));
        transferRequest.setOwner(PERMISSION_USER_NAME);
        leadOwnerHistoryService.batchAdd(transferRequest, InternalUser.ADMIN.getValue());

        List<LeadOwnerListResponse> list = getResultDataArray(
                requestGetWithOkAndReturn(LIST, addLead.getId()), LeadOwnerListResponse.class);
        for (LeadOwnerListResponse leadOwner : list) {
            // 校验成功数据
            Assertions.assertEquals(leadOwner.getClueId(), addLead.getId());
            Assertions.assertEquals(leadOwner.getOperator(), InternalUser.ADMIN.getValue());
            Assertions.assertEquals(leadOwner.getCollectionTime(), addLead.getCollectionTime());
            Assertions.assertEquals(leadOwner.getOwner(), addLead.getOwner());
        }
    }

    @Test
    @Order(3)
    void testList() throws Exception {
        MvcResult mvcResult = this.requestGetWithOkAndReturn(LIST, addLead.getId());
        List<LeadOwnerListResponse> list = getResultDataArray(mvcResult, LeadOwnerListResponse.class);
        list.forEach(leadOwner -> {
            // 校验成功数据
            Assertions.assertEquals(leadOwner.getClueId(), addLead.getId());
            Assertions.assertEquals(leadOwner.getOperator(), InternalUser.ADMIN.getValue());
            Assertions.assertEquals(leadOwner.getCollectionTime(), addLead.getCollectionTime());
            Assertions.assertEquals(leadOwner.getOwner(), addLead.getOwner());
            Assertions.assertNotNull(leadOwner.getOwnerName());
            Assertions.assertNotNull(leadOwner.getOwnerName());
        });

        // 校验权限
        requestGetPermissionTest(PermissionConstants.LEAD_MANAGEMENT_READ, LIST, "111");
    }

    @Test
    @Order(10)
    void batchDelete() throws Exception {
        leadOwnerHistoryService.deleteByLeadIds(List.of(addLead.getId()));
        List<LeadOwnerListResponse> list = getResultDataArray(
                requestGetWithOkAndReturn(LIST, addLead.getId()), LeadOwnerListResponse.class);
        Assertions.assertTrue(list.isEmpty());
    }
}
