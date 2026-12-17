package cn.cordys.crm.product.controller;

import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.FormKeyConstants;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.ExportDTO;
import cn.cordys.common.dto.ExportSelectRequest;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.dto.request.PosRequest;
import cn.cordys.common.groups.Created;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.permission.CsBatchPermission;
import cn.cordys.common.permission.CsPermission;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.statistic.ListStatisticResponse;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.product.domain.Product;
import cn.cordys.crm.product.dto.request.ProductEditRequest;
import cn.cordys.crm.product.dto.request.ProductExportRequest;
import cn.cordys.crm.product.dto.request.ProductPageRequest;
import cn.cordys.crm.product.dto.request.ProductStatisticRequest;
import cn.cordys.crm.product.dto.response.ProductGetResponse;
import cn.cordys.crm.product.dto.response.ProductListResponse;
import cn.cordys.crm.product.service.ProductExportService;
import cn.cordys.crm.product.service.ProductService;
import cn.cordys.crm.system.constants.ExportConstants;
import cn.cordys.crm.system.dto.request.ImportRequest;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.groups.Default;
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
 * @author guoyuqi
 */
@Tag(name = "产品")
@RestController
@RequestMapping("/product")
public class ProductController {

    @Resource
    private ModuleFormCacheService moduleFormCacheService;

    @Resource
    private ProductService productService;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private ProductExportService productExportService;

    @GetMapping("/module/form")
    @Operation(summary = "获取产品表单配置")
    public ModuleFormConfigDTO getModuleFormConfig() {
        return moduleFormCacheService.getBusinessFormConfig(FormKey.PRODUCT.getKey(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/page")
    @RequiresPermissions(PermissionConstants.PRODUCT_MANAGEMENT_READ)
    @Operation(summary = "产品列表")
    public PagerWithOption<List<ProductListResponse>> list(@Validated @RequestBody ProductPageRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.PRODUCT.getKey());
        return productService.list(request, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/statistic")
    @RequiresPermissions(PermissionConstants.PRODUCT_MANAGEMENT_READ)
    @Operation(summary = "产品列表汇总")
    public ListStatisticResponse statistic(@Validated @RequestBody ProductStatisticRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.PRODUCT.getKey());
        return productService.statistic(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/get/{id}")
    @CsPermission(value = PermissionConstants.PRODUCT_MANAGEMENT_READ, resourceId = "{#id}", formType = "product")
    @Operation(summary = "产品详情")
    public ProductGetResponse get(@PathVariable String id) {
        return productService.get(id);
    }

    @PostMapping("/add")
    @RequiresPermissions(PermissionConstants.PRODUCT_MANAGEMENT_ADD)
    @Operation(summary = "添加产品")
    public Product add(@Validated({Default.class, Created.class}) @RequestBody ProductEditRequest request) {
        return productService.add(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/update")
    @RequiresPermissions(PermissionConstants.PRODUCT_MANAGEMENT_UPDATE)
    @Operation(summary = "更新产品")
    public Product update(@Validated @RequestBody ProductEditRequest request) {
        return productService.update(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch/update")
    @RequiresPermissions(PermissionConstants.PRODUCT_MANAGEMENT_UPDATE)
    @Operation(summary = "批量更新产品")
    public void batchUpdate(@Validated @RequestBody ResourceBatchEditRequest request) {
        productService.batchUpdate(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/delete/{id}")
    @RequiresPermissions(PermissionConstants.PRODUCT_MANAGEMENT_DELETE)
    @Operation(summary = "删除产品")
    public void delete(@PathVariable String id) {
        productService.delete(id);
    }

    @PostMapping("/batch/delete")
    @RequiresPermissions(PermissionConstants.PRODUCT_MANAGEMENT_DELETE)
    @Operation(summary = "批量删除产品")
    public void batchDelete(@RequestBody @NotEmpty List<String> ids) {
        productService.batchDelete(ids, SessionUtils.getUserId());
    }

    @PostMapping("/edit/pos")
    @Operation(summary = "拖拽排序")
    @RequiresPermissions(PermissionConstants.PRODUCT_MANAGEMENT_UPDATE)
    public void editPos(@Validated @RequestBody PosRequest request) {
        productService.editPos(request);
    }

    @GetMapping("/template/download")
    @RequiresPermissions(PermissionConstants.PRODUCT_MANAGEMENT_IMPORT)
    @Operation(summary = "下载导入模板")
    public void downloadImportTpl(HttpServletResponse response) {
        productService.downloadImportTpl(response, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import/pre-check")
    @Operation(summary = "导入检查")
    @RequiresPermissions(PermissionConstants.PRODUCT_MANAGEMENT_IMPORT)
    public ImportResponse preCheck(@Validated @RequestPart("request") ImportRequest request,
            @RequestPart(value = "file") MultipartFile file) {
        return productService.importPreCheck(file, request.getImportType(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import")
    @Operation(summary = "导入产品")
    @RequiresPermissions(PermissionConstants.PRODUCT_MANAGEMENT_IMPORT)
    public ImportResponse realImport(@Validated @RequestPart("request") ImportRequest request,
            @RequestPart(value = "file") MultipartFile file) {
        return productService.realImport(file, request, OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }

    @GetMapping("/list/option")
    @Operation(summary = "获取当前组织下全部产品的id,和name集合")
    public List<OptionDTO> listOption() {
        return productService.listOption(OrganizationContext.getOrganizationId());
    }

    @PostMapping("/export-all")
    @Operation(summary = "产品导出全部")
    @CsPermission(PermissionConstants.PRODUCT_MANAGEMENT_EXPORT)
    public String productExportAll(@Validated @RequestBody ProductExportRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.PRODUCT.getKey());
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.PRODUCT_MANAGEMENT_READ);
        ExportDTO exportDTO = ExportDTO.builder()
                .exportType(ExportConstants.ExportType.PRODUCT.name())
                .fileName(request.getFileName())
                .headList(request.getHeadList())
                .logModule(LogModule.PRODUCT_MANAGEMENT)
                .locale(LocaleContextHolder.getLocale())
                .orgId(OrganizationContext.getOrganizationId())
                .userId(SessionUtils.getUserId())
                .deptDataPermission(deptDataPermission)
                .pageRequest(request)
                .formKey(FormKey.PRODUCT.getKey())
                .build();
        return productExportService.exportAllWithMergeStrategy(exportDTO);
    }

    @PostMapping("/export-select")
    @Operation(summary = "导出选中合同")
    @CsBatchPermission(value = PermissionConstants.PRODUCT_MANAGEMENT_EXPORT, resourceId = "{#request.ids}", formType = FormKeyConstants.PRODUCT)
    public String exportSelect(@Validated @RequestBody ExportSelectRequest request) {
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), PermissionConstants.PRODUCT_MANAGEMENT_READ);
        ExportDTO exportDTO = ExportDTO.builder()
                .exportType(ExportConstants.ExportType.PRODUCT.name())
                .fileName(request.getFileName())
                .headList(request.getHeadList())
                .logModule(LogModule.PRODUCT_MANAGEMENT)
                .locale(LocaleContextHolder.getLocale())
                .orgId(OrganizationContext.getOrganizationId())
                .userId(SessionUtils.getUserId())
                .deptDataPermission(deptDataPermission)
                .selectIds(request.getIds())
                .selectRequest(request)
                .formKey(FormKey.PRODUCT.getKey())
                .build();
        return productExportService.exportSelectWithMergeStrategy(exportDTO);
    }
}
