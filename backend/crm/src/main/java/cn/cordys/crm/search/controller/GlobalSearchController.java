package cn.cordys.crm.search.controller;

import cn.cordys.aspectj.constants.GlobalSearchModule;
import cn.cordys.common.dto.BasePageRequest;
import cn.cordys.common.dto.OptionCountDTO;
import cn.cordys.common.pager.Pager;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.search.response.global.GlobalCustomerContactResponse;
import cn.cordys.crm.search.response.global.GlobalCustomerPoolResponse;
import cn.cordys.crm.search.response.global.GlobalCustomerResponse;
import cn.cordys.crm.search.response.global.GlobalLeadPoolResponse;
import cn.cordys.crm.search.response.global.GlobalLeadResponse;
import cn.cordys.crm.search.response.global.GlobalOpportunityResponse;
import cn.cordys.crm.search.service.BaseSearchService;
import cn.cordys.crm.search.service.global.GlobalSearchCountService;
import cn.cordys.crm.search.service.global.GlobalSearchServiceFactory;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/global/search")
@Tag(name = "全局搜索")
public class GlobalSearchController {

    @Resource
    private GlobalSearchCountService globalSearchCountService;

    @PostMapping("/opportunity")
    @Operation(summary = "全局搜索-商机")
    public Pager<List<GlobalOpportunityResponse>> globalSearchOpportunity(
            @Validated @RequestBody BasePageRequest request) {
        BaseSearchService<BasePageRequest, GlobalOpportunityResponse> searchService = GlobalSearchServiceFactory
                .getSearchService(GlobalSearchModule.OPPORTUNITY);
        return searchService.startSearchNoOption(request, OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }

    @PostMapping("/customer_pool")
    @Operation(summary = "全局搜索-公海")
    public Pager<List<GlobalCustomerPoolResponse>> globalSearchCustomerPool(
            @Validated @RequestBody BasePageRequest request) {
        BaseSearchService<BasePageRequest, GlobalCustomerPoolResponse> searchService = GlobalSearchServiceFactory
                .getSearchService(GlobalSearchModule.CUSTOMER_POOL);
        return searchService.startSearchNoOption(request, OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }

    @PostMapping("/lead")
    @Operation(operationId = "globalSearchClue", summary = "全局搜索-线索")
    public Pager<List<GlobalLeadResponse>> globalSearchLead(@Validated @RequestBody BasePageRequest request) {
        BaseSearchService<BasePageRequest, GlobalLeadResponse> searchService = GlobalSearchServiceFactory
                .getSearchService(GlobalSearchModule.LEAD);
        return searchService.startSearchNoOption(request, OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }

    @PostMapping("/clue_pool")
    @Operation(operationId = "globalSearchCluePool", summary = "全局搜索-线索池")
    public Pager<List<GlobalLeadPoolResponse>> globalSearchLeadPool(@Validated @RequestBody BasePageRequest request) {
        BaseSearchService<BasePageRequest, GlobalLeadPoolResponse> searchService = GlobalSearchServiceFactory
                .getSearchService(GlobalSearchModule.LEAD_POOL);
        return searchService.startSearchNoOption(request, OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }

    @PostMapping("/account")
    @Operation(summary = "全局搜索-客户")
    public Pager<List<GlobalCustomerResponse>> globalSearchCustomer(@Validated @RequestBody BasePageRequest request) {
        BaseSearchService<BasePageRequest, GlobalCustomerResponse> searchService = GlobalSearchServiceFactory
                .getSearchService(GlobalSearchModule.CUSTOMER);
        return searchService.startSearchNoOption(request, OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }

    @PostMapping("/contact")
    @Operation(summary = "全局搜索-联系人")
    public Pager<List<GlobalCustomerContactResponse>> globalSearchContact(
            @Validated @RequestBody BasePageRequest request) {
        BaseSearchService<BasePageRequest, GlobalCustomerContactResponse> searchService = GlobalSearchServiceFactory
                .getSearchService(GlobalSearchModule.CUSTOMER_CONTACT);
        return searchService.startSearchNoOption(request, OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }

    @PostMapping("/module/count")
    @Operation(summary = "全局搜索-模块数量统计")
    public List<OptionCountDTO> globalSearchCount(@Validated @RequestParam String keyword) {
        return globalSearchCountService.startSearchModuleCount(keyword, OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }
}
