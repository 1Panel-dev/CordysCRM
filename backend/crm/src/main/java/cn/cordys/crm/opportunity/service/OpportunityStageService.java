package cn.cordys.crm.opportunity.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.dto.stage.StageConfigsResponse;
import cn.cordys.common.dto.stage.StageRollBackRequest;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.opportunity.constants.OpportunityStageType;
import cn.cordys.crm.opportunity.domain.OpportunityStageConfig;
import cn.cordys.crm.opportunity.dto.request.OpportunityStageAddRequest;
import cn.cordys.crm.opportunity.dto.request.StageUpdateRequest;
import cn.cordys.crm.opportunity.dto.response.OpportunityStageResponse;
import cn.cordys.crm.opportunity.mapper.ExtOpportunityMapper;
import cn.cordys.crm.opportunity.mapper.ExtOpportunityStageConfigMapper;
import cn.cordys.crm.system.domain.StageAdvancedConfig;
import cn.cordys.crm.system.mapper.ExtStageAdvancedConfigMapper;
import cn.cordys.crm.system.service.StageConfigAssembler;
import cn.cordys.crm.system.service.UserViewService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 管理商机阶段配置、流转顺序和回退设置。
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class OpportunityStageService {

    public static final Long DEFAULT_POS = 1L;
    @Resource
    private BaseMapper<OpportunityStageConfig> opportunityStageConfigMapper;
    @Resource
    private ExtOpportunityStageConfigMapper extOpportunityStageConfigMapper;
    @Resource
    private ExtOpportunityMapper extOpportunityMapper;
    @Resource
    private ExtStageAdvancedConfigMapper extStageAdvancedConfigMapper;
    @Resource
    private UserViewService userViewService;

    /**
     * 按组织加载商机阶段和高级流转规则，使用商机表单的字段选项。
     */
    public StageConfigsResponse getStageConfigList(String orgId) {
        String formKey = FormKey.OPPORTUNITY.getKey();
        List<OpportunityStageResponse> stages = extOpportunityStageConfigMapper.getStageConfigList(orgId);
        List<StageAdvancedConfig> configs = extStageAdvancedConfigMapper.selectConfigByType(orgId, formKey);
        return StageConfigAssembler.buildList(stages, configs, stageId -> extOpportunityMapper.countByStage(stageId),
                conditions -> userViewService.buildOptionMap(orgId, formKey, conditions));
    }

    /**
     * 添加商机配置
     */
    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.ADD)
    public String addStageConfig(OpportunityStageAddRequest request, String userId, String orgId) {
        checkConfigCount(orgId);
        Long pos = DEFAULT_POS;
        Boolean afootRollBack = true;
        Boolean endRollBack = false;
        //源节点
        OpportunityStageConfig target = opportunityStageConfigMapper.selectByPrimaryKey(request.getTargetId());
        if (target != null) {
            pos = target.getPos();
            //target正常不会为空
            if (request.getDropPosition() == -1) {
                extOpportunityStageConfigMapper.moveUpStageConfig(pos, orgId, DEFAULT_POS);
            } else {
                extOpportunityStageConfigMapper.moveDownStageConfig(pos, orgId, DEFAULT_POS);
                pos = pos + 1;
            }
            afootRollBack = target.getAfootRollBack();
            endRollBack = target.getEndRollBack();
        }

        OpportunityStageConfig stageConfig = new OpportunityStageConfig();
        stageConfig.setId(IDGenerator.nextStr());
        stageConfig.setName(request.getName());
        stageConfig.setType(request.getType());
        stageConfig.setRate(request.getRate());
        stageConfig.setAfootRollBack(afootRollBack);
        stageConfig.setEndRollBack(endRollBack);
        stageConfig.setPos(pos);
        stageConfig.setOrganizationId(orgId);
        stageConfig.setCirculationType(target.getCirculationType());
        stageConfig.setCreateUser(userId);
        stageConfig.setUpdateUser(userId);
        stageConfig.setCreateTime(System.currentTimeMillis());
        stageConfig.setUpdateTime(System.currentTimeMillis());
        opportunityStageConfigMapper.insert(stageConfig);

        OperationLogContext.setContext(LogContextInfo.builder()
                .modifiedValue(stageConfig)
                .resourceId(stageConfig.getId())
                .resourceName(Translator.get("opportunity_stage_setting").concat(":").concat(request.getName()))
                .build());

        return stageConfig.getId();
    }

    /**
     * 商机阶段配置校验
     */
    private void checkConfigCount(String orgId) {
        if (extOpportunityStageConfigMapper.countStageConfig(orgId) >= 15) {
            throw new GenericException(Translator.get("opportunity_stage_config_list"));
        }
    }

    /**
     * 删除
     */
    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id, String orgId) {
        OpportunityStageConfig stageConfig = deletePreCheck(id, orgId);
        opportunityStageConfigMapper.deleteByPrimaryKey(id);
        // 设置操作对象
        OperationLogContext
                .setResourceName(Translator.get("opportunity_stage_setting").concat(":").concat(stageConfig.getName()));
    }

    private OpportunityStageConfig deletePreCheck(String id, String orgId) {
        OpportunityStageConfig stageConfig = opportunityStageConfigMapper.selectByPrimaryKey(id);
        if (stageConfig == null) {
            throw new GenericException(Translator.get("opportunity_stage_delete"));
        }

        if (extOpportunityStageConfigMapper.countByType(OpportunityStageType.AFOOT.name(), orgId) <= 1) {
            throw new GenericException(Translator.get("opportunity_stage_at_least_one"));
        }
        return stageConfig;
    }

    /**
     * 更新商机阶段回退设置
     */
    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.UPDATE)
    public void updateRollBack(StageRollBackRequest request, String orgId) {
        LambdaQueryWrapper<OpportunityStageConfig> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(OpportunityStageConfig::getOrganizationId, orgId);
        List<OpportunityStageConfig> stageConfigList = opportunityStageConfigMapper.selectListByLambda(wrapper);
        extOpportunityStageConfigMapper.updateRollBack(request, orgId);

        OpportunityStageConfig first = stageConfigList.getFirst();
        OperationLogContext.setContext(StageConfigAssembler.buildRollBackLog(orgId, "opportunity_stage_setting",
                first.getAfootRollBack(), first.getEndRollBack(), request));
    }

    /**
     * 更新配置
     */
    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.UPDATE)
    public void update(StageUpdateRequest request, String userId) {
        OpportunityStageConfig oldStageConfig = opportunityStageConfigMapper.selectByPrimaryKey(request.getId());
        if (oldStageConfig == null) {
            throw new GenericException(Translator.get("opportunity_stage_not_exist"));
        }
        extOpportunityStageConfigMapper.updateStageConfig(request, userId);

        Map<String, String> originalVal = new HashMap<>(1);
        originalVal.put("stage", oldStageConfig.getName());
        originalVal.put("rate", oldStageConfig.getRate());
        Map<String, String> modifiedVal = new HashMap<>(1);
        modifiedVal.put("stage", request.getName());
        modifiedVal.put("rate", request.getRate());
        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceId(request.getId())
                        .resourceName(Translator.get("opportunity_stage_setting"))
                        .originalValue(originalVal)
                        .modifiedValue(modifiedVal)
                        .build());
    }

    /**
     * 排序
     */
    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.UPDATE)
    public void sort(List<String> ids, String orgId) {
        List<OpportunityStageResponse> oldStageConfigList = extOpportunityStageConfigMapper.getStageConfigList(orgId);
        List<String> oldNames = oldStageConfigList.stream().map(OpportunityStageResponse::getName).toList();

        for (int i = 0; i < ids.size(); i++) {
            extOpportunityStageConfigMapper.updatePos(ids.get(i), (long) (i + 1));
        }

        List<OpportunityStageResponse> newStageConfigList = extOpportunityStageConfigMapper.getStageConfigList(orgId);
        List<String> newNames = newStageConfigList.stream().map(OpportunityStageResponse::getName).toList();

        Map<String, List<String>> originalVal = new HashMap<>(1);
        originalVal.put("stageSort", oldNames);
        Map<String, List<String>> modifiedVal = new HashMap<>(1);
        modifiedVal.put("stageSort", newNames);
        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceId(orgId)
                        .resourceName(Translator.get("opportunity_stage_setting"))
                        .originalValue(originalVal)
                        .modifiedValue(modifiedVal)
                        .build());
    }
}
