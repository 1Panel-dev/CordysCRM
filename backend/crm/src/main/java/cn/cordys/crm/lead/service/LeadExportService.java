package cn.cordys.crm.lead.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.dto.ExportDTO;
import cn.cordys.common.dto.ExportFieldParam;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.service.BaseExportService;
import cn.cordys.crm.approval.service.ApprovalFlowService;
import cn.cordys.crm.lead.dto.request.LeadPageRequest;
import cn.cordys.crm.lead.dto.response.LeadListResponse;
import cn.cordys.crm.lead.mapper.ExtLeadMapper;
import cn.cordys.crm.lead.utils.PoolLeadFieldUtils;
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

/**
 * @author song-cc-rock
 */
@Service
@Transactional(rollbackFor = Exception.class)
@Slf4j
public class LeadExportService extends BaseExportService {

    @Resource
    private ExtLeadMapper extLeadMapper;
    @Resource
    private LeadService leadService;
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
        var dataList = leadService.buildListData(exportList, exportParam.getOrgId());
        // 构建选项数据
        Map<String, List<OptionDTO>> optionMap = leadService.buildOptionMap(exportParam.getOrgId(), exportList,
                dataList);
        var result = buildExportMergeResult(taskId, exportParam, dataList, LeadListResponse::getModuleFields,
                (detail, fieldParam, metas, cache) -> buildDataWithSub(detail.getModuleFields(), fieldParam, metas,
                        PoolLeadFieldUtils.getSystemFieldMap(detail, optionMap, exportParam.getLocale()), cache));
        result.setQueryCount(queryCount);
        return result;
    }

    private Pair<List<LeadListResponse>, Integer> collectExportList(ExportDTO exportParam) {
        var orgId = exportParam.getOrgId();
        var userId = exportParam.getUserId();
        var deptDataPermission = exportParam.getDeptDataPermission();
        List<LeadListResponse> exportList;
        if (CollectionUtils.isNotEmpty(exportParam.getSelectIds())) {
            exportList = extLeadMapper.getListByIds(exportParam.getSelectIds());
        } else {
            var request = (LeadPageRequest) exportParam.getPageRequest();
            PageHelper.startPage(request.getCurrent(), request.getPageSize(), false);
            exportList = extLeadMapper.list(request, orgId, userId, deptDataPermission, false);
        }
        int queryCount = exportList.size();
        // 按审批流状态权限过滤, 无导出权限的状态不导出
        var filtered = filterApprovalExportPermission(exportList, orgId, FormKey.CLUE.getKey(),
                LeadListResponse::getId, LeadListResponse::getApprovalStatus, approvalFlowService);
        return Pair.of(filtered, queryCount);
    }

    private Map<String, List<OptionDTO>> buildOptionMap(List<LeadListResponse> dataList,
            ExportFieldParam exportFieldParam) {
        List<BaseModuleFieldValue> moduleFieldValues = moduleFormService.getBaseModuleFieldValues(dataList,
                LeadListResponse::getModuleFields);
        return moduleFormService.getOptionMap(exportFieldParam.getFormConfig(), moduleFieldValues);
    }
}
