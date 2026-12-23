package cn.cordys.crm.lead.service;

import cn.cordys.common.dto.ChartAnalysisDbRequest;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.chart.ChartResult;
import cn.cordys.common.service.BaseChartService;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.crm.customer.dto.request.LeadChartAnalysisDbRequest;
import cn.cordys.crm.customer.dto.request.PoolLeadChartAnalysisRequest;
import cn.cordys.crm.lead.mapper.ExtLeadMapper;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(rollbackFor = Exception.class)
@Slf4j
public class LeadPoolExportService extends LeadExportService {

    @Resource
    private LeadService leadService;
    @Resource
    private ExtLeadMapper extLeadMapper;
    @Resource
    private BaseChartService baseChartService;

    public List<ChartResult> chart(PoolLeadChartAnalysisRequest request, String userId, String orgId,
            DeptDataPermissionDTO deptDataPermission) {
        ModuleFormConfigDTO formConfig = leadService.getFormConfig(orgId);
        formConfig.getFields().addAll(BaseChartService.getChartBaseFields());
        ChartAnalysisDbRequest chartAnalysisDbRequest = ConditionFilterUtils.parseChartAnalysisRequest(request,
                formConfig);
        LeadChartAnalysisDbRequest leadChartAnalysisDbRequest = BeanUtils.copyBean(new LeadChartAnalysisDbRequest(),
                chartAnalysisDbRequest);
        leadChartAnalysisDbRequest.setPoolId(request.getPoolId());
        List<ChartResult> chartResults = extLeadMapper.chart(leadChartAnalysisDbRequest, userId, orgId,
                deptDataPermission);
        return baseChartService.translateAxisName(formConfig, chartAnalysisDbRequest, chartResults);
    }
}
