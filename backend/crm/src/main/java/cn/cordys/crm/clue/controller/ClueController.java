package cn.cordys.crm.clue.controller;

import cn.cordys.aspectj.constants.LogModule;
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
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticResponse;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.clue.domain.Clue;
import cn.cordys.crm.clue.dto.request.ClueAddRequest;
import cn.cordys.crm.clue.dto.request.ClueBatchTransferRequest;
import cn.cordys.crm.clue.dto.request.ClueExportRequest;
import cn.cordys.crm.clue.dto.request.CluePageRequest;
import cn.cordys.crm.clue.dto.request.ClueStatusUpdateRequest;
import cn.cordys.crm.clue.dto.request.ClueTransferRequest;
import cn.cordys.crm.clue.dto.request.ClueTransitionCustomerRequest;
import cn.cordys.crm.clue.dto.request.ClueUpdateRequest;
import cn.cordys.crm.clue.dto.response.ClueGetResponse;
import cn.cordys.crm.clue.dto.response.ClueListResponse;
import cn.cordys.crm.clue.dto.response.ClueTransitionCustomerListResponse;
import cn.cordys.crm.clue.service.ClueExportService;
import cn.cordys.crm.clue.service.ClueService;
import cn.cordys.crm.customer.dto.request.BatchReTransitionCustomerRequest;
import cn.cordys.crm.customer.dto.request.ClueTransformRequest;
import cn.cordys.crm.customer.dto.request.CustomerPageRequest;
import cn.cordys.crm.customer.dto.response.CustomerListResponse;
import cn.cordys.crm.customer.service.CustomerService;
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
 * @author song-cc-rock
 */
@RestController
@Tag(name = "线索")
@RequestMapping("/lead")
public class ClueController {

    @Resource
    private ClueService clueService;
    @Resource
    private ClueExportService clueExportService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private CustomerService customerService;

    @GetMapping("/module/form")
    @Operation(summary = "获取表单配置")
    public ModuleFormConfigDTO getModuleFormConfig() {
        return moduleFormCacheService.getBusinessFormConfig(FormKey.CLUE.getKey(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/page")
    @CsPermission(PermissionConstants.CLUE_MANAGEMENT_READ)
    @Operation(summary = "线索列表")
    public PagerWithOption<List<ClueListResponse>> list(@Validated @RequestBody CluePageRequest request) {
        DeptDataPermissionDTO deptDataPermission = prepareList(request);
        return clueService.list(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                deptDataPermission, false);
    }

    @PostMapping("/statistic")
    @CsPermission(PermissionConstants.CLUE_MANAGEMENT_READ)
    @Operation(summary = "线索列表统计")
    public ListStatisticResponse searchStatistic(@Validated @RequestBody ListStatisticRequest request) {
        DeptDataPermissionDTO deptDataPermission = prepareList(request);
        return clueService.searchStatistic(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                deptDataPermission);
    }

    private DeptDataPermissionDTO prepareList(BaseCondition request) {
        ConditionFilterUtils.parseCondition(request, FormKey.CLUE.getKey());
        return dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(), PermissionConstants.CLUE_MANAGEMENT_READ);
    }

    @GetMapping("/get/{id}")
    @CsPermission(value = PermissionConstants.CLUE_MANAGEMENT_READ, resourceId = "{#id}", formType = FormKeyConstants.CLUE)
    @Operation(summary = "线索详情")
    public ClueGetResponse get(@PathVariable String id) {
        return clueService.get(id);
    }

    @PostMapping("/add")
    @CsPermission(PermissionConstants.CLUE_MANAGEMENT_ADD)
    @Operation(summary = "添加线索")
    public Clue add(@Validated @RequestBody ClueAddRequest request) {
        return clueService.add(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/update")
    @CsPermission(value = PermissionConstants.CLUE_MANAGEMENT_UPDATE, resourceId = "{#request.id}", formType = FormKeyConstants.CLUE)
    @Operation(summary = "更新线索")
    public Clue update(@Validated @RequestBody ClueUpdateRequest request) {
        return clueService.update(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/status/update")
    @CsPermission(value = PermissionConstants.CLUE_MANAGEMENT_UPDATE, resourceId = "{#request.id}", formType = FormKeyConstants.CLUE)
    @Operation(summary = "更新线索状态")
    public void updateStatus(@Validated @RequestBody ClueStatusUpdateRequest request) {
        clueService.updateStatus(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/delete/{id}")
    @CsPermission(value = PermissionConstants.CLUE_MANAGEMENT_DELETE, resourceId = "{#id}", formType = FormKeyConstants.CLUE)
    @Operation(summary = "删除线索")
    public void delete(@PathVariable String id) {
        clueService.deleteWithApprovalCheck(id, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/transition/account")
    @CsPermission(PermissionConstants.CUSTOMER_MANAGEMENT_ADD)
    @Operation(summary = "转为客户")
    public void transitionCustomer(@Validated @RequestBody ClueTransitionCustomerRequest request) {
        clueService.transitionCustomer(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch/transfer")
    @CsBatchPermission(value = PermissionConstants.CLUE_MANAGEMENT_TRANSFER, resourceId = "{#request.ids}", formType = FormKeyConstants.CLUE)
    @Operation(summary = "批量转移线索")
    public BatchAffectReasonResponse batchTransfer(@Validated @RequestBody ClueBatchTransferRequest request) {
        return clueService.batchTransfer(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    /**
     * 单独转移线索
     * <p>
     * 与批量转移同一套权限码和转移逻辑, 但走单资源入口: 除了角色权限位和数据权限, 还会校验该线索当前
     * 审批状态是否允许转移, 并接收提交人填写的变更说明。
     */
    @PostMapping("/transfer")
    @CsPermission(value = PermissionConstants.CLUE_MANAGEMENT_TRANSFER, resourceId = "{#request.id}", formType = FormKeyConstants.CLUE)
    @Operation(summary = "转移线索")
    public BatchAffectReasonResponse transfer(@Validated @RequestBody ClueTransferRequest request) {
        return clueService.transfer(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch/update")
    @CsBatchPermission(value = PermissionConstants.CLUE_MANAGEMENT_UPDATE, resourceId = "{#request.ids}", formType = FormKeyConstants.CLUE)
    @Operation(summary = "批量更新线索")
    public BatchAffectReasonResponse batchUpdate(@Validated @RequestBody ResourceBatchEditRequest request) {
        return clueService.batchUpdate(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch/delete")
    @CsBatchPermission(value = PermissionConstants.CLUE_MANAGEMENT_DELETE, resourceId = "{#ids}", formType = FormKeyConstants.CLUE)
    @Operation(summary = "批量删除线索")
    public void batchDelete(@RequestBody @NotEmpty List<String> ids) {
        clueService.batchDelete(ids, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch/to-pool")
    @CsBatchPermission(value = PermissionConstants.CLUE_MANAGEMENT_RECYCLE, resourceId = "{#request.ids}", formType = FormKeyConstants.CLUE)
    @Operation(summary = "批量移入线索池")
    public BatchAffectResponse batchToPool(@Validated @RequestBody BatchPoolReasonRequest request) {
        return clueService.batchToPool(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/to-pool")
    @CsPermission(value = PermissionConstants.CLUE_MANAGEMENT_RECYCLE, resourceId = "{#request.id}", formType = FormKeyConstants.CLUE)
    @Operation(summary = "移入线索池")
    public BatchAffectResponse toPool(@Validated @RequestBody PoolReasonRequest request) {
        return clueService.toPool(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/tab")
    @CsPermission(PermissionConstants.CLUE_MANAGEMENT_READ)
    @Operation(summary = "所有线索和部门线索tab是否显示")
    public ResourceTabEnableDTO getTabEnableConfig() {
        return clueService.getTabEnableConfig(SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/export")
    @CsPermission(PermissionConstants.CLUE_MANAGEMENT_EXPORT)
    @Operation(summary = "导出全部")
    public String exportAll(@Validated @RequestBody ClueExportRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.CLUE.getKey());
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(), PermissionConstants.CLUE_MANAGEMENT_READ);
        ExportDTO exportDTO = ExportDTO.builder()
                .exportType(ExportConstants.ExportType.CLUE.name())
                .fileName(request.getFileName())
                .headList(request.getHeadList())
                .logModule(LogModule.CLUE_INDEX)
                .locale(LocaleContextHolder.getLocale())
                .orgId(OrganizationContext.getOrganizationId())
                .userId(SessionUtils.getUserId())
                .deptDataPermission(deptDataPermission)
                .pageRequest(request)
                .formKey(FormKey.CLUE.getKey())
                .build();
        return clueExportService.exportAllWithMergeStrategy(exportDTO);
    }

    @PostMapping("/export-select")
    @CsBatchPermission(value = PermissionConstants.CLUE_MANAGEMENT_EXPORT, resourceId = "{#request.ids}", formType = FormKeyConstants.CLUE)
    @Operation(summary = "导出选中")
    public String exportSelect(@Validated @RequestBody ExportSelectRequest request) {
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), PermissionConstants.CLUE_MANAGEMENT_READ);
        ExportDTO exportDTO = ExportDTO.builder()
                .exportType(ExportConstants.ExportType.CLUE.name())
                .fileName(request.getFileName())
                .headList(request.getHeadList())
                .logModule(LogModule.CLUE_INDEX)
                .locale(LocaleContextHolder.getLocale())
                .orgId(OrganizationContext.getOrganizationId())
                .userId(SessionUtils.getUserId())
                .deptDataPermission(deptDataPermission)
                .selectIds(request.getIds())
                .selectRequest(request)
                .formKey(FormKey.CLUE.getKey())
                .build();
        return clueExportService.exportSelectWithMergeStrategy(exportDTO);
    }

    @PostMapping("/transition/account/page")
    @RequiresPermissions(value = { PermissionConstants.CLUE_MANAGEMENT_READ,
            PermissionConstants.CUSTOMER_MANAGEMENT_READ }, logical = Logical.AND)
    @Operation(summary = "客户转移分页查询")
    public PagerWithOption<List<CustomerListResponse>> transitionCustomerPage(
            @Validated @RequestBody CustomerPageRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.CUSTOMER.getKey());
        return customerService.transitionList(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @GetMapping("/transition/account/list/{id}")
    @CsPermission(value = PermissionConstants.CLUE_MANAGEMENT_READ, resourceId = "{#id}", formType = FormKeyConstants.CLUE)
    @Operation(summary = "查询线索转换关联的客户记录")
    public ClueTransitionCustomerListResponse transitionCustomerList(@PathVariable String id) {
        return clueService.getTransitionCustomerList(id, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/re-transition/account")
    @CsBatchPermission(value = PermissionConstants.CLUE_MANAGEMENT_UPDATE, resourceId = "{#request.clueIds}", formType = FormKeyConstants.CLUE)
    @Operation(summary = "批量关联已有客户")
    public BatchAffectReasonResponse batchTransition(@Validated @RequestBody BatchReTransitionCustomerRequest request) {
        return clueService.batchTransition(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/transform")
    @CsPermission(value = PermissionConstants.CLUE_MANAGEMENT_UPDATE, resourceId = "{#request.clueId}", formType = FormKeyConstants.CLUE)
    @Operation(summary = "转换")
    public String transform(@Validated @RequestBody ClueTransformRequest request) {
        return clueService.transform(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/template/download")
    @CsPermission(PermissionConstants.CLUE_MANAGEMENT_IMPORT)
    @Operation(summary = "下载导入模板")
    public void downloadImportTpl(HttpServletResponse response) {
        clueService.downloadImportTpl(response, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import/pre-check")
    @Operation(summary = "导入检查")
    @CsPermission(PermissionConstants.CLUE_MANAGEMENT_IMPORT)
    public ImportResponse preCheck(@Validated @RequestPart("request") ImportRequest request,
            @RequestPart(value = "file") MultipartFile file) {
        return clueService.importPreCheck(file, request.getImportType(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import")
    @Operation(summary = "导入")
    @CsPermission(PermissionConstants.CLUE_MANAGEMENT_IMPORT)
    public ImportResponse realImport(@Validated @RequestPart("request") ImportRequest request,
            @RequestPart(value = "file") MultipartFile file) {
        return clueService.realImport(file, request, OrganizationContext.getOrganizationId(), SessionUtils.getUserId());
    }

    @PostMapping("/chart")
    @CsPermission(PermissionConstants.CLUE_MANAGEMENT_READ)
    @Operation(summary = "客户图表生成")
    public List<ChartResult> chart(@Validated @RequestBody ChartAnalysisRequest request) {
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(), PermissionConstants.CLUE_MANAGEMENT_READ);
        return clueService.chart(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                deptDataPermission);
    }
}
