package cn.cordys.crm.clue.controller;

import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.ExportDTO;
import cn.cordys.common.dto.ExportSelectRequest;
import cn.cordys.common.dto.chart.ChartResult;
import cn.cordys.common.dto.condition.BaseCondition;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.permission.CsPermission;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.statistic.ListStatisticResponse;
import cn.cordys.common.util.Translator;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.clue.dto.CluePoolDTO;
import cn.cordys.crm.clue.dto.request.ClueExportRequest;
import cn.cordys.crm.clue.dto.request.CluePageRequest;
import cn.cordys.crm.clue.dto.request.CluePoolImportRequest;
import cn.cordys.crm.clue.dto.request.PoolClueAssignRequest;
import cn.cordys.crm.clue.dto.request.PoolCluePickRequest;
import cn.cordys.crm.clue.dto.response.ClueGetResponse;
import cn.cordys.crm.clue.dto.response.ClueListResponse;
import cn.cordys.crm.clue.service.CluePoolExportService;
import cn.cordys.crm.clue.service.ClueService;
import cn.cordys.crm.clue.service.PoolClueService;
import cn.cordys.crm.customer.dto.request.PoolClueChartAnalysisRequest;
import cn.cordys.crm.system.constants.ExportConstants;
import cn.cordys.crm.system.dto.request.PoolBatchAssignRequest;
import cn.cordys.crm.system.dto.request.PoolBatchPickRequest;
import cn.cordys.crm.system.dto.request.PoolFreezeRequest;
import cn.cordys.crm.system.dto.request.PoolListStatisticRequest;
import cn.cordys.crm.system.dto.request.PoolUnfreezeRequest;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.response.BatchAffectReasonResponse;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotEmpty;
import org.apache.commons.lang3.StringUtils;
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

@Tag(name = "线索池")
@RestController
@RequestMapping("/pool/lead")
public class PoolClueController {

    @Resource
    private PoolClueService poolClueService;
    @Resource
    private ResourcePermissionService resourcePermissionService;
    @Resource
    private ClueService clueService;
    @Resource
    private CluePoolExportService cluePoolExportService;

    @GetMapping("/options")
    @Operation(summary = "获取当前用户线索池选项")
    @RequiresPermissions(value = { PermissionConstants.CLUE_MANAGEMENT_POOL_READ })
    public List<CluePoolDTO> getPoolOptions() {
        return poolClueService.getPoolOptions(SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/page")
    @Operation(summary = "线索列表")
    @RequiresPermissions(value = { PermissionConstants.CLUE_MANAGEMENT_POOL_READ })
    public PagerWithOption<List<ClueListResponse>> list(@Validated @RequestBody CluePageRequest request) {
        prepareList(request, request.getPoolId());
        return clueService.list(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(), null,
                false);
    }

    @PostMapping("/statistic")
    @Operation(summary = "线索池列表统计")
    @RequiresPermissions(PermissionConstants.CLUE_MANAGEMENT_POOL_READ)
    public ListStatisticResponse searchStatistic(@Validated @RequestBody PoolListStatisticRequest request) {
        prepareList(request, request.getPoolId());
        return poolClueService.searchStatistic(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    private void prepareList(BaseCondition request, String poolId) {
        if (StringUtils.isEmpty(poolId)) {
            throw new GenericException(Translator.get("miss.lead_pool_id"));
        }
        poolClueService.checkPoolMember(poolId, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
        ConditionFilterUtils.parseCondition(request, FormKey.CLUE.getKey());
    }

    @PostMapping("/pick")
    @Operation(summary = "领取线索")
    @RequiresPermissions(value = { PermissionConstants.CLUE_MANAGEMENT_POOL_PICK })
    public void pick(@Validated @RequestBody PoolCluePickRequest request) {
        poolClueService.checkPoolMember(request.getPoolId(), SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
        poolClueService.pick(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/assign")
    @Operation(summary = "分配线索")
    @RequiresPermissions(value = { PermissionConstants.CLUE_MANAGEMENT_POOL_ASSIGN })
    public void assign(@Validated @RequestBody PoolClueAssignRequest request) {
        String poolId = poolClueService.getPoolIdByClueId(request.getClueId());
        poolClueService.checkPoolMember(poolId, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
        poolClueService.assign(request.getClueId(), request.getAssignUserId(), OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }

    @PostMapping("/freeze")
    @Operation(summary = "冻结线索")
    @RequiresPermissions(PermissionConstants.CLUE_MANAGEMENT_POOL_FREEZE)
    public void freeze(@Validated @RequestBody PoolFreezeRequest request) {
        String poolId = poolClueService.getPoolIdByClueId(request.getId());
        poolClueService.checkPoolMember(poolId, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
        poolClueService.freeze(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/unfreeze")
    @Operation(summary = "解冻线索")
    @RequiresPermissions(PermissionConstants.CLUE_MANAGEMENT_POOL_FREEZE)
    public void unfreeze(@Validated @RequestBody PoolUnfreezeRequest request) {
        String poolId = poolClueService.getPoolIdByClueId(request.getId());
        poolClueService.checkPoolMember(poolId, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
        poolClueService.unfreeze(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/delete/{id}")
    @Operation(summary = "删除线索")
    @RequiresPermissions(value = { PermissionConstants.CLUE_MANAGEMENT_POOL_DELETE })
    public void delete(@PathVariable String id) {
        String poolId = poolClueService.getPoolIdByClueId(id);
        poolClueService.checkPoolMember(poolId, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
        poolClueService.deleteWithApprovalCheck(id, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/get/{id}")
    @Operation(summary = "线索详情")
    public ClueGetResponse get(@PathVariable String id) {
        // 待办审批人和有效评论@用户可查看对应资源详情。
        if (!resourcePermissionService.hasApprovalViewPermission(id, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(), FormKey.CLUE.getKey())) {
            if (!PermissionUtils.hasPermission(PermissionConstants.CLUE_MANAGEMENT_POOL_READ)) {
                throw new GenericException(CrmHttpResultCode.FORBIDDEN);
            }
            String poolId = poolClueService.getPoolIdByClueId(id);
            poolClueService.checkPoolMember(poolId, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
        }
        return clueService.get(id);
    }

    @PostMapping("/batch-pick")
    @Operation(summary = "批量领取线索")
    @RequiresPermissions(value = { PermissionConstants.CLUE_MANAGEMENT_POOL_PICK })
    public void batchPick(@Validated @RequestBody PoolBatchPickRequest request) {
        poolClueService.checkPoolMember(request.getPoolId(), SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
        poolClueService.batchPick(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch-assign")
    @Operation(summary = "批量分配线索")
    @RequiresPermissions(value = { PermissionConstants.CLUE_MANAGEMENT_POOL_ASSIGN })
    public void batchAssign(@Validated @RequestBody PoolBatchAssignRequest request) {
        // 先校验全部记录，避免首条合法记录授权整批操作。
        for (String id : request.getBatchIds()) {
            String poolId = poolClueService.getPoolIdByClueId(id);
            poolClueService.checkPoolMember(poolId, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
        }
        poolClueService.batchAssign(request, request.getAssignUserId(), OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }

    @PostMapping("/batch-update")
    @RequiresPermissions(PermissionConstants.CLUE_MANAGEMENT_POOL_UPDATE)
    @Operation(summary = "批量更新线索")
    public BatchAffectReasonResponse batchUpdate(@Validated @RequestBody ResourceBatchEditRequest request) {
        for (String id : request.getIds()) {
            String poolId = poolClueService.getPoolIdByClueId(id);
            poolClueService.checkPoolMember(poolId, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
        }
        return poolClueService.batchUpdate(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch-delete")
    @Operation(summary = "批量删除线索")
    @RequiresPermissions(value = { PermissionConstants.CLUE_MANAGEMENT_POOL_DELETE })
    public BatchAffectReasonResponse batchDelete(@RequestBody @NotEmpty List<String> ids) {
        for (String id : ids) {
            String poolId = poolClueService.getPoolIdByClueId(id);
            poolClueService.checkPoolMember(poolId, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
        }
        return poolClueService.batchDelete(ids, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/export-all")
    @RequiresPermissions(PermissionConstants.CLUE_MANAGEMENT_POOL_EXPORT)
    @Operation(summary = "导出全部")
    public String exportAll(@Validated @RequestBody ClueExportRequest request) {
        poolClueService.checkPoolMember(request.getPoolId(), SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
        ConditionFilterUtils.parseCondition(request, FormKey.CLUE.getKey());
        ExportDTO exportDTO = ExportDTO.builder()
                .exportType(ExportConstants.ExportType.CLUE_POOL.name())
                .fileName(request.getFileName())
                .headList(request.getHeadList())
                .logModule(LogModule.CLUE_POOL_INDEX)
                .locale(LocaleContextHolder.getLocale())
                .orgId(OrganizationContext.getOrganizationId())
                .userId(SessionUtils.getUserId())
                .pageRequest(request)
                .formKey(FormKey.CLUE.getKey())
                .build();
        return cluePoolExportService.exportAllWithMergeStrategy(exportDTO);
    }

    @PostMapping("/export-select")
    @RequiresPermissions(PermissionConstants.CLUE_MANAGEMENT_POOL_EXPORT)
    @Operation(summary = "导出选中")
    public String exportSelect(@Validated @RequestBody ExportSelectRequest request) {
        String poolId = poolClueService.getPoolIdByClueId(request.getIds().getFirst());
        poolClueService.checkPoolMember(poolId, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
        ExportDTO exportDTO = ExportDTO.builder()
                .exportType(ExportConstants.ExportType.CLUE_POOL.name())
                .fileName(request.getFileName())
                .headList(request.getHeadList())
                .logModule(LogModule.CLUE_POOL_INDEX)
                .locale(LocaleContextHolder.getLocale())
                .orgId(OrganizationContext.getOrganizationId())
                .userId(SessionUtils.getUserId())
                .selectIds(request.getIds())
                .selectRequest(request)
                .formKey(FormKey.CLUE.getKey())
                .build();
        return cluePoolExportService.exportSelectWithMergeStrategy(exportDTO);
    }

    @PostMapping("/chart")
    @RequiresPermissions(PermissionConstants.CLUE_MANAGEMENT_POOL_READ)
    @Operation(summary = "客户图表生成")
    public List<ChartResult> chart(@Validated @RequestBody PoolClueChartAnalysisRequest request) {
        poolClueService.checkPoolMember(request.getPoolId(), SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
        return cluePoolExportService.chart(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                null);
    }

    @GetMapping("/template/download")
    @CsPermission(PermissionConstants.CLUE_MANAGEMENT_POOL_IMPORT)
    @Operation(summary = "下载导入模板")
    public void downloadImportTpl(HttpServletResponse response) {
        poolClueService.downloadImportTpl(response, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import/pre-check")
    @Operation(summary = "导入检查")
    @CsPermission(PermissionConstants.CLUE_MANAGEMENT_POOL_IMPORT)
    public ImportResponse preCheck(@Validated @RequestPart("request") CluePoolImportRequest request,
            @RequestPart(value = "file") MultipartFile file) {
        poolClueService.checkPoolMember(request.getPoolId(), SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
        return poolClueService.importPreCheck(file, request, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import")
    @Operation(summary = "导入")
    @CsPermission(PermissionConstants.CLUE_MANAGEMENT_POOL_IMPORT)
    public ImportResponse realImport(@Validated @RequestPart("request") CluePoolImportRequest request,
            @RequestPart(value = "file") MultipartFile file) {
        poolClueService.checkPoolMember(request.getPoolId(), SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
        return poolClueService.realImport(file, request, OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }
}
