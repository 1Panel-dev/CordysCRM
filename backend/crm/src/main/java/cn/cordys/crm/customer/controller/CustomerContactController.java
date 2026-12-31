package cn.cordys.crm.customer.controller;

import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.FormKeyConstants;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.ChartAnalysisRequest;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.ExportDTO;
import cn.cordys.common.dto.ExportSelectRequest;
import cn.cordys.common.dto.ResourceTabEnableDTO;
import cn.cordys.common.dto.chart.ChartResult;
import cn.cordys.common.dto.condition.BaseCondition;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.permission.CsBatchPermission;
import cn.cordys.common.permission.CsPermission;
import cn.cordys.common.permission.ParentResourcePermissionService;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticResponse;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.customer.domain.CustomerContact;
import cn.cordys.crm.customer.dto.request.CustomerContactAddRequest;
import cn.cordys.crm.customer.dto.request.CustomerContactDisableRequest;
import cn.cordys.crm.customer.dto.request.CustomerContactExportRequest;
import cn.cordys.crm.customer.dto.request.CustomerContactPageRequest;
import cn.cordys.crm.customer.dto.request.CustomerContactUpdateRequest;
import cn.cordys.crm.customer.dto.response.CustomerContactGetResponse;
import cn.cordys.crm.customer.dto.response.CustomerContactListAllResponse;
import cn.cordys.crm.customer.dto.response.CustomerContactListResponse;
import cn.cordys.crm.customer.service.CustomerContactExportService;
import cn.cordys.crm.customer.service.CustomerContactService;
import cn.cordys.crm.system.constants.ExportConstants;
import cn.cordys.crm.system.dto.request.ImportRequest;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.response.BatchAffectReasonResponse;
import cn.cordys.crm.system.dto.response.BatchAffectResponse;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotEmpty;
import org.apache.shiro.authz.annotation.Logical;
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

import java.util.List;

/**
 * @author jianxing
 */
@Tag(name = "客户联系人")
@RestController
@RequestMapping("/account/contact")
public class CustomerContactController {
    @Resource
    private ParentResourcePermissionService parentPermissions;
    @Resource
    private CustomerContactService customerContactService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private CustomerContactExportService customerContactExportService;

    @GetMapping("/module/form")
    @Operation(summary = "获取表单配置")
    public ModuleFormConfigDTO getModuleFormConfig() {
        return moduleFormCacheService.getBusinessFormConfig(FormKey.CONTACT.getKey(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/page")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_READ)
    @Operation(summary = "联系人列表")
    public PagerWithOption<List<CustomerContactListResponse>> list(
            @Validated @RequestBody CustomerContactPageRequest request) {
        DeptDataPermissionDTO deptDataPermission = prepareList(request);
        return customerContactService.list(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                deptDataPermission);
    }

    @PostMapping("/statistic")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_READ)
    @Operation(summary = "联系人列表统计")
    public ListStatisticResponse searchStatistic(@Validated @RequestBody ListStatisticRequest request) {
        DeptDataPermissionDTO deptDataPermission = prepareList(request);
        return customerContactService.searchStatistic(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), deptDataPermission);
    }

    private DeptDataPermissionDTO prepareList(BaseCondition request) {
        ConditionFilterUtils.parseCondition(request, FormKey.CONTACT.getKey());
        return dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_READ);
    }

    @PostMapping("/chart")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_READ)
    @Operation(summary = "联系人图表生成")
    public List<ChartResult> chart(@Validated @RequestBody ChartAnalysisRequest request) {
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_READ);
        return customerContactService.chart(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                deptDataPermission);
    }

    @GetMapping("/list/{customerId}")
    @Operation(summary = "客户下的联系人列表")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_READ, resourceId = "{#customerId}", formType = FormKeyConstants.CUSTOMER)
    public CustomerContactListAllResponse list(@Validated @PathVariable String customerId) {
        String userId = SessionUtils.getUserId();
        String orgId = OrganizationContext.getOrganizationId();
        DeptDataPermissionDTO roleScope = dataScopeService.getDeptDataPermission(userId, orgId,
                PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_READ);
        return customerContactService.listByCustomerId(customerId, userId, orgId, roleScope);
    }

    @GetMapping("/get/{id}")
    @Operation(summary = "客户联系人详情")
    public CustomerContactGetResponse get(@PathVariable String id) {
        return customerContactService.get(id);
    }

    @PostMapping("/add")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_ADD)
    @Operation(summary = "添加客户联系人")
    public CustomerContact add(@Validated @RequestBody CustomerContactAddRequest request) {
        parentPermissions.checkParent(BusinessModuleField.CUSTOMER_CONTACT_CUSTOMER, null, request.getCustomerId());
        return customerContactService.add(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/update")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_UPDATE, resourceId = "{#request.id}", formType = FormKeyConstants.CONTACT)
    @Operation(summary = "更新客户联系人")
    public CustomerContact update(@Validated @RequestBody CustomerContactUpdateRequest request) {
        parentPermissions.checkParent(BusinessModuleField.CUSTOMER_CONTACT_CUSTOMER, request.getId(),
                request.getCustomerId());
        return customerContactService.update(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @GetMapping("/enable/{id}")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_UPDATE, resourceId = "{#id}", formType = FormKeyConstants.CONTACT)
    @Operation(summary = "启用联系人")
    public void enable(@PathVariable String id) {
        customerContactService.enable(id, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/disable/{id}")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_UPDATE, resourceId = "{#id}", formType = FormKeyConstants.CONTACT)
    @Operation(summary = "禁用联系人")
    public void disable(@PathVariable String id, @RequestBody CustomerContactDisableRequest request) {
        customerContactService.disable(id, request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @GetMapping("/delete/{id}")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_DELETE, resourceId = "{#id}", formType = FormKeyConstants.CONTACT)
    @Operation(summary = "删除客户联系人")
    public void delete(@PathVariable String id) {
        customerContactService.delete(id, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch/delete")
    @CsBatchPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_DELETE, resourceId = "{#ids}", formType = FormKeyConstants.CONTACT)
    @Operation(summary = "批量删除客户联系人")
    public BatchAffectResponse batchDelete(@RequestBody @NotEmpty List<String> ids) {
        return customerContactService.batchDelete(ids, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/opportunity/check/{id}")
    @RequiresPermissions(value = { PermissionConstants.CUSTOMER_MANAGEMENT_DELETE,
            PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_DELETE }, logical = Logical.OR)
    @Operation(summary = "检查客户联系人是否有关联商机")
    public boolean checkOpportunity(@PathVariable String id) {
        return customerContactService.checkOpportunity(id);
    }

    @GetMapping("/tab")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_READ)
    @Operation(summary = "所有所有和部门联系人tab是否显示")
    public ResourceTabEnableDTO getTabEnableConfig() {
        return customerContactService.getTabEnableConfig(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/export-all")
    @Operation(summary = "联系人导出全部")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_EXPORT)
    public String customerContactExportAll(@Validated @RequestBody CustomerContactExportRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.CONTACT.getKey());
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_READ);
        ExportDTO exportDTO = ExportDTO.builder()
                .exportType(ExportConstants.ExportType.CUSTOMER_CONTACT.name())
                .fileName(request.getFileName())
                .headList(request.getHeadList())
                .logModule(LogModule.CUSTOMER_CONTACT)
                .locale(LocaleContextHolder.getLocale())
                .orgId(OrganizationContext.getOrganizationId())
                .userId(SessionUtils.getUserId())
                .deptDataPermission(deptDataPermission)
                .pageRequest(request)
                .formKey(FormKey.CONTACT.getKey())
                .build();
        return customerContactExportService.exportAllWithMergeStrategy(exportDTO);
    }

    @PostMapping("/export-select")
    @Operation(summary = "导出选中联系人")
    @CsBatchPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_EXPORT, resourceId = "{#request.ids}", formType = FormKeyConstants.CONTACT)
    public String customerContactExportSelect(@Validated @RequestBody ExportSelectRequest request) {
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_READ);
        ExportDTO exportDTO = ExportDTO.builder()
                .exportType(ExportConstants.ExportType.CUSTOMER_CONTACT.name())
                .fileName(request.getFileName())
                .headList(request.getHeadList())
                .logModule(LogModule.CUSTOMER_CONTACT)
                .locale(LocaleContextHolder.getLocale())
                .orgId(OrganizationContext.getOrganizationId())
                .userId(SessionUtils.getUserId())
                .deptDataPermission(deptDataPermission)
                .selectIds(request.getIds())
                .selectRequest(request)
                .formKey(FormKey.CONTACT.getKey())
                .build();
        return customerContactExportService.exportSelectWithMergeStrategy(exportDTO);
    }

    @GetMapping("/template/download")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_IMPORT)
    @Operation(summary = "下载导入模板")
    public void downloadImportTpl(HttpServletResponse response) {
        customerContactService.downloadImportTpl(response, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import/pre-check")
    @Operation(summary = "导入检查")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_IMPORT)
    public ImportResponse preCheck(@Validated @RequestPart("request") ImportRequest request,
            @RequestPart(value = "file") MultipartFile file) {
        return customerContactService.importPreCheck(file, request.getImportType(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import")
    @Operation(summary = "导入")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_IMPORT)
    public ImportResponse realImport(@Validated @RequestPart("request") ImportRequest request,
            @RequestPart(value = "file") MultipartFile file) {
        return customerContactService.realImport(file, request, OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }

    @PostMapping("/batch/update")
    @CsBatchPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_UPDATE, resourceId = "{#request.ids}", formType = FormKeyConstants.CONTACT)
    @Operation(summary = "批量更新客户联系人")
    public BatchAffectReasonResponse batchUpdate(@Validated @RequestBody ResourceBatchEditRequest request) {
        return customerContactService.batchUpdate(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }
}
