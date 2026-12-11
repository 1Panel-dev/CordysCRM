package cn.cordys.crm.opportunity.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.InternalUserView;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.dto.ExportDTO;
import cn.cordys.common.dto.ExportFieldParam;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.service.BaseExportService;
import cn.cordys.common.utils.OpportunityFieldUtils;
import cn.cordys.crm.approval.service.ApprovalFlowService;
import cn.cordys.crm.customer.dto.request.CustomerOpportunityPageRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityExportSelectRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityPageRequest;
import cn.cordys.crm.opportunity.dto.response.OpportunityListResponse;
import cn.cordys.crm.opportunity.dto.response.OpportunityStageResponse;
import cn.cordys.crm.opportunity.mapper.ExtOpportunityMapper;
import cn.cordys.crm.opportunity.mapper.ExtOpportunityStageConfigMapper;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.excel.domain.MergeResult;
import cn.cordys.crm.system.service.ModuleFormService;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Transactional(rollbackFor = Exception.class)
@Slf4j
public class OpportunityExportService extends BaseExportService {

    private static final String STAGE_CONFIG_MAP_KEY = "stageConfigMap";

    @Resource
    private ExtOpportunityMapper extOpportunityMapper;
    @Resource
    private ExtOpportunityStageConfigMapper extOpportunityStageConfigMapper;
    @Resource
    private OpportunityService opportunityService;
    @Resource
    private ModuleFormService moduleFormService;
    @Resource
    private ApprovalFlowService approvalFlowService;

    @Override
    protected MergeResult getExportMergeData(String taskId, ExportDTO exportParam) {
        var queryResult = collectExportList(exportParam);
        var exportList = queryResult.getLeft();
        int queryCount = queryResult.getRight();
        if (CollectionUtils.isEmpty(exportList)) {
            return MergeResult.builder().dataList(List.of()).mergeRegions(List.of()).handleCount(0)
                    .queryCount(queryCount).build();
        }
        // 构建自定义字段数据
        var dataList = opportunityService.buildListData(exportList, exportParam.getOrgId());
        // 构建选项数据
        Map<String, BaseField> fieldConfigMap = getFieldConfigMap(FormKey.OPPORTUNITY.getKey(), exportParam.getOrgId());
        Map<String, List<OptionDTO>> optionMap = opportunityService.buildOptionMap(exportParam.getOrgId(), exportList,
                dataList);
        // 从缓存获取阶段配置，避免重复查询
        Map<String, String> stageConfigMap = getOrLoadStageConfigMap(exportParam);
        var result = buildExportMergeResult(taskId, exportParam, dataList,
                OpportunityListResponse::getModuleFields,
                (detail, fieldParam, metas, cache) -> buildDataWithSub(detail.getModuleFields(), fieldParam, metas,
                        OpportunityFieldUtils.getSystemFieldMap(detail, optionMap, stageConfigMap, fieldConfigMap,
                                exportParam.getLocale()),
                        cache));
        result.setQueryCount(queryCount);
        return result;
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> getOrLoadStageConfigMap(ExportDTO exportParam) {
        return (Map<String, String>) exportParam.getExtraParams()
                .computeIfAbsent(STAGE_CONFIG_MAP_KEY, key -> extOpportunityStageConfigMapper
                        .getStageConfigList(exportParam.getOrgId())
                        .stream()
                        .collect(Collectors.toMap(OpportunityStageResponse::getId, OpportunityStageResponse::getName)));
    }

    private Pair<List<OpportunityListResponse>, Integer> collectExportList(ExportDTO exportParam) {
        var orgId = exportParam.getOrgId();
        var userId = exportParam.getUserId();
        var deptDataPermission = exportParam.getDeptDataPermission();
        List<OpportunityListResponse> exportList;
        if (CollectionUtils.isNotEmpty(exportParam.getSelectIds())) {
            if (exportParam.getSelectRequest() instanceof OpportunityExportSelectRequest selected
                    && selected.getCustomerId() != null) {
                var request = new CustomerOpportunityPageRequest();
                request.setCustomerId(selected.getCustomerId());
                request.setViewId(InternalUserView.ALL.name());
                exportList = extOpportunityMapper.list(request, orgId, userId, deptDataPermission, false,
                        exportParam.getSelectIds());
            } else {
                exportList = extOpportunityMapper.getListByIds(exportParam.getSelectIds(), userId, orgId,
                        deptDataPermission);
            }
        } else {
            var request = (OpportunityPageRequest) exportParam.getPageRequest();
            PageHelper.startPage(request.getCurrent(), request.getPageSize(), false);
            exportList = extOpportunityMapper.list(request, orgId, userId, deptDataPermission, false);
        }
        int queryCount = exportList.size();
        // 按审批流状态权限过滤, 无导出权限的状态不导出
        var filtered = filterApprovalExportPermission(exportList, orgId, FormKey.OPPORTUNITY.getKey(),
                OpportunityListResponse::getId, OpportunityListResponse::getApprovalStatus, approvalFlowService);
        return Pair.of(filtered, queryCount);
    }

    private Map<String, List<OptionDTO>> buildOptionMap(List<OpportunityListResponse> dataList,
            ExportFieldParam exportFieldParam) {
        List<BaseModuleFieldValue> moduleFieldValues = moduleFormService.getBaseModuleFieldValues(dataList,
                OpportunityListResponse::getModuleFields);
        return moduleFormService.getOptionMap(exportFieldParam.getFormConfig(), moduleFieldValues);
    }
}
