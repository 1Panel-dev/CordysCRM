package cn.cordys.crm.customer.controller;

import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.FormKeyConstants;
import cn.cordys.common.constants.InternalUserView;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.BasePageRequest;
import cn.cordys.common.dto.ChartAnalysisRequest;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.ExportDTO;
import cn.cordys.common.dto.ExportSelectRequest;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.dto.ResourceTabEnableDTO;
import cn.cordys.common.dto.chart.ChartResult;
import cn.cordys.common.dto.condition.BaseCondition;
import cn.cordys.common.dto.condition.FilterCondition;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.permission.CsBatchPermission;
import cn.cordys.common.permission.CsPermission;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticResponse;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.contract.dto.request.ContractPaymentRecordPageRequest;
import cn.cordys.crm.contract.dto.response.ContractInvoiceListResponse;
import cn.cordys.crm.contract.dto.response.ContractListResponse;
import cn.cordys.crm.contract.dto.response.ContractPaymentPlanListResponse;
import cn.cordys.crm.contract.dto.response.ContractPaymentRecordResponse;
import cn.cordys.crm.contract.dto.response.CustomerContractStatisticResponse;
import cn.cordys.crm.contract.dto.response.CustomerInvoiceStatisticResponse;
import cn.cordys.crm.contract.dto.response.CustomerPaymentRecordStatisticResponse;
import cn.cordys.crm.contract.service.ContractInvoiceService;
import cn.cordys.crm.contract.service.ContractPaymentPlanService;
import cn.cordys.crm.contract.service.ContractPaymentRecordService;
import cn.cordys.crm.contract.service.ContractService;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.dto.request.CustomerAddRequest;
import cn.cordys.crm.customer.dto.request.CustomerBatchTransferRequest;
import cn.cordys.crm.customer.dto.request.CustomerContractInvoicePageRequest;
import cn.cordys.crm.customer.dto.request.CustomerContractPageRequest;
import cn.cordys.crm.customer.dto.request.CustomerContractPaymentPlanPageRequest;
import cn.cordys.crm.customer.dto.request.CustomerContractPaymentRecordStatisticRequest;
import cn.cordys.crm.customer.dto.request.CustomerExportRequest;
import cn.cordys.crm.customer.dto.request.CustomerMergeRequest;
import cn.cordys.crm.customer.dto.request.CustomerOpportunityPageRequest;
import cn.cordys.crm.customer.dto.request.CustomerOrderPageRequest;
import cn.cordys.crm.customer.dto.request.CustomerPageRequest;
import cn.cordys.crm.customer.dto.request.CustomerTransferRequest;
import cn.cordys.crm.customer.dto.request.CustomerUpdateRequest;
import cn.cordys.crm.customer.dto.response.CustomerGetResponse;
import cn.cordys.crm.customer.dto.response.CustomerListResponse;
import cn.cordys.crm.customer.service.CustomerExportService;
import cn.cordys.crm.customer.service.CustomerService;
import cn.cordys.crm.opportunity.dto.response.OpportunityListResponse;
import cn.cordys.crm.opportunity.service.OpportunityService;
import cn.cordys.crm.order.dto.response.OrderListResponse;
import cn.cordys.crm.order.dto.response.OrderStatisticResponse;
import cn.cordys.crm.order.service.OrderService;
import cn.cordys.crm.system.constants.ExportConstants;
import cn.cordys.crm.system.dto.request.BatchPoolReasonRequest;
import cn.cordys.crm.system.dto.request.ImportRequest;
import cn.cordys.crm.system.dto.request.PoolReasonRequest;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.response.BatchAffectReasonResponse;
import cn.cordys.crm.system.dto.response.BatchAffectResponse;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.security.SessionUtils;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * @author jianxing
 */
@Tag(name = "客户")
@RestController
@RequestMapping("/account")
public class CustomerController {

    @Resource
    private CustomerService customerService;
    @Resource
    private OpportunityService opportunityService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private CustomerExportService customerExportService;
    @Resource
    private ContractService contractService;
    @Resource
    private ContractPaymentPlanService contractPaymentPlanService;
    @Resource
    private ContractPaymentRecordService contractPaymentRecordService;
    @Resource
    private ContractInvoiceService contractInvoiceService;
    @Resource
    private OrderService orderService;
    @Resource
    private RelatedResourcePermissionService relatedResourcePermissionService;
    @Resource
    private ResourcePermissionService resourcePermissionService;

    @GetMapping("/module/form")
    @Operation(summary = "获取表单配置")
    public ModuleFormConfigDTO getModuleFormConfig() {
        return moduleFormCacheService.getBusinessFormConfig(FormKey.CUSTOMER.getKey(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/page")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ)
    @Operation(summary = "客户列表")
    public PagerWithOption<List<CustomerListResponse>> list(@Validated @RequestBody CustomerPageRequest request) {
        DeptDataPermissionDTO deptDataPermission = prepareList(request);
        return customerService.list(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                deptDataPermission);
    }

    @PostMapping("/statistic")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ)
    @Operation(summary = "客户列表统计")
    public ListStatisticResponse searchStatistic(@Validated @RequestBody ListStatisticRequest request) {
        DeptDataPermissionDTO deptDataPermission = prepareList(request);
        return customerService.searchStatistic(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                deptDataPermission);
    }

    private DeptDataPermissionDTO prepareList(BaseCondition request) {
        ConditionFilterUtils.parseCondition(request, FormKey.CUSTOMER.getKey());
        return dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.CUSTOMER_MANAGEMENT_READ);
    }

    /**
     * 不校验数据权限，service 还需校验协作人权限
     */
    @GetMapping("/get/{id}")
    @Operation(summary = "客户详情")
    public CustomerGetResponse get(@PathVariable String id) {
        return customerService.getWithDataPermissionCheck(id, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/add")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_ADD)
    @Operation(summary = "添加客户")
    public Customer add(@Validated @RequestBody CustomerAddRequest request) {
        return customerService.add(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/update")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_UPDATE, resourceId = "{#request.id}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "更新客户")
    public Customer update(@Validated @RequestBody CustomerUpdateRequest request) {
        return customerService.update(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/delete/{id}")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_DELETE, resourceId = "{#id}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "删除客户")
    public void delete(@PathVariable String id) {
        customerService.deleteWithApprovalCheck(id, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch/transfer")
    @CsBatchPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_TRANSFER, resourceId = "{#request.ids}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "批量转移客户")
    public BatchAffectReasonResponse batchTransfer(@Validated @RequestBody CustomerBatchTransferRequest request) {
        return customerService.batchTransfer(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    /**
     * 单独转移客户
     * <p>
     * 与批量转移同一套权限码和转移逻辑, 但走单资源入口: 除了角色权限位和数据权限, 还会校验该客户当前
     * 审批状态是否允许转移, 并接收提交人填写的变更说明。
     */
    @PostMapping("/transfer")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_TRANSFER, resourceId = "{#request.id}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "转移客户")
    public BatchAffectReasonResponse transfer(@Validated @RequestBody CustomerTransferRequest request) {
        return customerService.transfer(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch/update")
    @CsBatchPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_UPDATE, resourceId = "{#request.ids}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "批量更新客户")
    public BatchAffectReasonResponse batchUpdate(@Validated @RequestBody ResourceBatchEditRequest request) {
        return customerService.batchUpdate(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch/delete")
    @CsBatchPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_DELETE, resourceId = "{#ids}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "批量删除客户")
    public void batchDelete(@RequestBody @NotEmpty List<String> ids) {
        customerService.batchDelete(ids, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch/to-pool")
    @CsBatchPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_RECYCLE, resourceId = "{#request.ids}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "批量移入公海")
    public BatchAffectResponse batchToPool(@Validated @RequestBody BatchPoolReasonRequest request) {
        return customerService.batchToPool(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/to-pool")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_RECYCLE, resourceId = "{#request.id}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "移入公海")
    public BatchAffectResponse toPool(@Validated @RequestBody PoolReasonRequest request) {
        return customerService.toPool(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/option")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ)
    @Operation(summary = "客户选项")
    public Pager<List<OptionDTO>> getCustomerOptions(@Validated @RequestBody BasePageRequest request) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        return PageUtils.setPageInfo(page,
                customerService.getCustomerOptions(request.getKeyword(), OrganizationContext.getOrganizationId()));
    }

    @GetMapping("/tab")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ)
    @Operation(summary = "所有客户和部门客户tab是否显示")
    public ResourceTabEnableDTO getTabEnableConfig() {
        return customerService.getTabEnableConfig(SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/opportunity/page")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_READ, resourceId = "{#request.customerId}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "客户详情-商机列表")
    public PagerWithOption<List<OpportunityListResponse>> list(
            @Validated @RequestBody CustomerOpportunityPageRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.OPPORTUNITY.getKey());
        request.setViewId("ALL");
        return relatedPage(request.getCustomerId(), PermissionConstants.OPPORTUNITY_MANAGEMENT_READ,
                scope -> opportunityService.list(request, SessionUtils.getUserId(),
                        OrganizationContext.getOrganizationId(), scope, false));
    }

    @PostMapping("/export-all")
    @Operation(summary = "客户导出全部")
    @RequiresPermissions({ PermissionConstants.CUSTOMER_MANAGEMENT_READ, PermissionConstants.CUSTOMER_MANAGEMENT_EXPORT })
    public String opportunityExportAll(@Validated @RequestBody CustomerExportRequest request) {
        request.setPoolId(null);
        request.setTransition(false);
        ConditionFilterUtils.parseCondition(request, FormKey.CUSTOMER.getKey());
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        ExportDTO exportDTO = ExportDTO.builder()
                .exportType(ExportConstants.ExportType.CUSTOMER.name())
                .fileName(request.getFileName())
                .headList(request.getHeadList())
                .logModule(LogModule.CUSTOMER_INDEX)
                .locale(LocaleContextHolder.getLocale())
                .orgId(OrganizationContext.getOrganizationId())
                .userId(SessionUtils.getUserId())
                .deptDataPermission(deptDataPermission)
                .pageRequest(request)
                .formKey(FormKey.CUSTOMER.getKey())
                .build();
        return customerExportService.exportAllWithMergeStrategy(exportDTO);
    }

    @PostMapping("/export-select")
    @Operation(summary = "导出选中客户")
    @RequiresPermissions({ PermissionConstants.CUSTOMER_MANAGEMENT_READ, PermissionConstants.CUSTOMER_MANAGEMENT_EXPORT })
    public String opportunityExportSelect(@Validated @RequestBody ExportSelectRequest request) {
        String userId = SessionUtils.getUserId();
        String orgId = OrganizationContext.getOrganizationId();
        boolean collaborationView = InternalUserView.CUSTOMER_COLLABORATION.name().equals(request.getViewId());
        if (!collaborationView) {
            resourcePermissionService.checkBatchResourcePermission(PermissionConstants.CUSTOMER_MANAGEMENT_EXPORT,
                    request.getIds(), FormKeyConstants.CUSTOMER, userId, orgId);
        }
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(userId, orgId,
                collaborationView ? request.getViewId() : null, PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        ExportDTO exportDTO = ExportDTO.builder()
                .exportType(ExportConstants.ExportType.CUSTOMER.name())
                .fileName(request.getFileName())
                .headList(request.getHeadList())
                .logModule(LogModule.CUSTOMER_INDEX)
                .locale(LocaleContextHolder.getLocale())
                .orgId(orgId)
                .userId(userId)
                .deptDataPermission(deptDataPermission)
                .selectIds(request.getIds())
                .selectRequest(request)
                .formKey(FormKey.CUSTOMER.getKey())
                .build();
        return customerExportService.exportSelectWithMergeStrategy(exportDTO);
    }

    @GetMapping("/template/download")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_IMPORT)
    @Operation(summary = "下载导入模板")
    public void downloadImportTpl(HttpServletResponse response) {
        customerService.downloadImportTpl(response, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import/pre-check")
    @Operation(summary = "导入检查")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_IMPORT)
    public ImportResponse preCheck(@Validated @RequestPart("request") ImportRequest request,
            @RequestPart(value = "file") MultipartFile file) {
        return customerService.importPreCheck(file, request.getImportType(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import")
    @Operation(summary = "导入")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_IMPORT)
    public ImportResponse realImport(@Validated @RequestPart("request") ImportRequest request,
            @RequestPart(value = "file") MultipartFile file) {
        return customerService.realImport(file, request, OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }

    @PostMapping("/merge/page")
    @Operation(summary = "分页获取合并客户列表")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ)
    public Pager<List<CustomerListResponse>> sourceCustomerPage(@Valid @RequestBody CustomerPageRequest request) {
        request.setCombineSearch(request.getCombineSearch().convert());
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(),
                "ALL", PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        return customerService.sourceList(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                deptDataPermission);
    }

    @PostMapping("/merge")
    @Operation(summary = "合并客户")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_MERGE)
    public void merge(@Valid @RequestBody CustomerMergeRequest request) {
        customerService.merge(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/chart")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ)
    @Operation(summary = "客户图表生成")
    public List<ChartResult> chart(@Validated @RequestBody ChartAnalysisRequest request) {
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.CUSTOMER_MANAGEMENT_READ);
        return customerService.chart(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                deptDataPermission);
    }

    @PostMapping("/contract/page")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_READ, resourceId = "{#request.customerId}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "客户详情-合同列表")
    public PagerWithOption<List<ContractListResponse>> contractList(
            @Validated @RequestBody CustomerContractPageRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.CONTRACT.getKey());
        request.setViewId(InternalUserView.ALL.name());
        return relatedPage(request.getCustomerId(), PermissionConstants.CONTRACT_READ,
                scope -> contractService.list(request, SessionUtils.getUserId(),
                        OrganizationContext.getOrganizationId(), scope, false));
    }

    @GetMapping("/contract/statistic/{accountId}")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_READ, resourceId = "{#accountId}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "客户详情-合同列表统计")
    public CustomerContractStatisticResponse calculateCustomerContractStatistic(@PathVariable String accountId) {
        DeptDataPermissionDTO deptDataPermission = getRelatedDataPermission(accountId, null,
                PermissionConstants.CONTRACT_READ);
        return contractService.calculateContractStatisticByCustomerId(accountId, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), deptDataPermission);
    }

    @PostMapping("/contract/statistic/{accountId}")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_READ, resourceId = "{#accountId}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "客户详情-合同列表筛选汇总")
    public CustomerContractStatisticResponse customerContractStatistic(@PathVariable String accountId,
            @Validated @RequestBody ListStatisticRequest request) {
        prepareCustomerStatistic(accountId, request, FormKey.CONTRACT);
        DeptDataPermissionDTO scope = getRelatedDataPermission(accountId, request.getViewId(),
                PermissionConstants.CONTRACT_READ);
        return contractService.customerListStatistic(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), scope);
    }

    @PostMapping("/contract/payment-plan/page")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_READ, resourceId = "{#request.customerId}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "客户详情-合同回款计划列表")
    public PagerWithOption<List<ContractPaymentPlanListResponse>> contractList(
            @Validated @RequestBody CustomerContractPaymentPlanPageRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.CONTRACT_PAYMENT_PLAN.getKey());
        request.setViewId(InternalUserView.ALL.name());
        return relatedPage(request.getCustomerId(), PermissionConstants.CONTRACT_PAYMENT_PLAN_READ,
                scope -> contractPaymentPlanService.list(request, SessionUtils.getUserId(),
                        OrganizationContext.getOrganizationId(), scope));
    }

    @PostMapping("/contract/payment-record/page")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_READ, resourceId = "{#request.customerId}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "客户详情-合同回款记录列表")
    public PagerWithOption<List<ContractPaymentRecordResponse>> recordList(
            @Validated @RequestBody ContractPaymentRecordPageRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.CONTRACT_PAYMENT_RECORD.getKey());
        request.setViewId(InternalUserView.ALL.name());
        return relatedPage(request.getCustomerId(), PermissionConstants.CONTRACT_PAYMENT_RECORD_READ,
                scope -> contractPaymentRecordService.list(request, SessionUtils.getUserId(),
                        OrganizationContext.getOrganizationId(), scope));
    }

    @PostMapping("/contract/payment-record/statistic")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_READ, resourceId = "{#request.customerId}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "客户详情-合同回款记录列表统计")
    public CustomerPaymentRecordStatisticResponse calculateCustomerPaymentRecordStatistic(
            @Validated @RequestBody CustomerContractPaymentRecordStatisticRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.CONTRACT_PAYMENT_RECORD.getKey());
        request.setViewId(InternalUserView.ALL.name());
        DeptDataPermissionDTO deptDataPermission = getRelatedDataPermission(request.getCustomerId(), request.getViewId(),
                PermissionConstants.CONTRACT_PAYMENT_RECORD_READ);
        return contractPaymentRecordService.sumCustomerPaymentAmount(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), deptDataPermission);
    }

    @PostMapping("/invoice/page")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_READ, resourceId = "{#request.customerId}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "客户详情-发票列表")
    public PagerWithOption<List<ContractInvoiceListResponse>> invoiceList(
            @Validated @RequestBody CustomerContractInvoicePageRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.INVOICE.getKey());
        request.setViewId(InternalUserView.ALL.name());
        return relatedPage(request.getCustomerId(), PermissionConstants.CONTRACT_INVOICE_READ,
                scope -> contractInvoiceService.list(request, SessionUtils.getUserId(),
                        OrganizationContext.getOrganizationId(), scope));
    }

    @PostMapping("/order/page")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_READ, resourceId = "{#request.customerId}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "客户详情-订单列表")
    public PagerWithOption<List<OrderListResponse>> invoiceList(
            @Validated @RequestBody CustomerOrderPageRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.ORDER.getKey());
        request.setViewId(InternalUserView.ALL.name());
        return relatedPage(request.getCustomerId(), PermissionConstants.ORDER_READ,
                scope -> orderService.list(request, SessionUtils.getUserId(),
                        OrganizationContext.getOrganizationId(), scope, false));
    }

    @PostMapping("/order/statistic/{accountId}")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_READ, resourceId = "{#accountId}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "客户详情-订单列表统计")
    public OrderStatisticResponse calculateCustomerOrderStatistic(@PathVariable String accountId,
            @Validated @RequestBody ListStatisticRequest request) {
        prepareCustomerStatistic(accountId, request, FormKey.ORDER);
        DeptDataPermissionDTO deptDataPermission = getRelatedDataPermission(accountId, request.getViewId(),
                PermissionConstants.ORDER_READ);
        return orderService.searchStatistic(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                deptDataPermission);
    }

    /**
     * 路径客户与用户筛选同时生效。和详情列表一样，先解析视图条件，再按 ALL 获取标签权限。
     */
    private void prepareCustomerStatistic(String accountId, ListStatisticRequest request, FormKey form) {
        FilterCondition customer = new FilterCondition();
        customer.setName("customerId");
        customer.setOperator(FilterCondition.CombineConditionOperator.EQUALS.name());
        customer.setValue(accountId);
        List<FilterCondition> filters = new ArrayList<>(request.getFilters());
        filters.add(customer);
        request.setFilters(filters);
        ConditionFilterUtils.parseCondition(request, form.getKey());
        request.setViewId(InternalUserView.ALL.name());
    }

    private DeptDataPermissionDTO getRelatedDataPermission(String customerId, String viewId, String permission) {
        String userId = SessionUtils.getUserId();
        String organizationId = OrganizationContext.getOrganizationId();
        DeptDataPermissionDTO permissionScope = relatedResourcePermissionService.getCustomerTabDataPermission(
                customerId, userId, organizationId);
        if (permissionScope == null || !relatedResourcePermissionService.isOwner(FormKey.CUSTOMER.getKey(),
                customerId, userId, organizationId)) {
            resourcePermissionService.checkPermission(permission);
        }
        DeptDataPermissionDTO roleScope = dataScopeService.getDeptDataPermission(userId, organizationId,
                viewId == null ? InternalUserView.ALL.name() : viewId, permission);
        return permissionScope == null ? roleScope
                : relatedResourcePermissionService.mergeCustomerTabDataPermission(roleScope, permissionScope,
                        organizationId);
    }

    private <T> PagerWithOption<List<T>> relatedPage(String customerId, String permission,
            Function<DeptDataPermissionDTO, PagerWithOption<List<T>>> query) {
        return query.apply(getRelatedDataPermission(customerId, InternalUserView.ALL.name(), permission));
    }

    @GetMapping("/invoice/statistic/{accountId}")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_READ, resourceId = "{#accountId}", formType = FormKeyConstants.CUSTOMER)
    @Operation(summary = "客户详情-发票列表统计")
    public CustomerInvoiceStatisticResponse calculateCustomerInvoiceStatistic(@PathVariable String accountId) {
        DeptDataPermissionDTO invoicePermission = getRelatedDataPermission(accountId, null,
                PermissionConstants.CONTRACT_INVOICE_READ);
        DeptDataPermissionDTO contractPermission = getRelatedDataPermission(accountId, null,
                PermissionConstants.CONTRACT_READ);
        BigDecimal invoiceAmount = contractInvoiceService.calculateCustomerInvoiceAmount(accountId,
                SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), invoicePermission);

        CustomerInvoiceStatisticResponse response = new CustomerInvoiceStatisticResponse();
        response.setContractAmount(contractService.calculateContractStatisticByCustomerId(accountId,
                SessionUtils.getUserId(), OrganizationContext.getOrganizationId(), contractPermission).getTotalAmount());
        response.setInvoicedAmount(invoiceAmount);
        response.setUninvoicedAmount(response.getContractAmount().subtract(invoiceAmount));
        return response;
    }
}
