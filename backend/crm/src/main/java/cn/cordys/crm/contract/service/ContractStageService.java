package cn.cordys.crm.contract.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.dto.stage.StageAddRequest;
import cn.cordys.common.dto.stage.StageConfigResponse;
import cn.cordys.common.dto.stage.StageConfigsResponse;
import cn.cordys.common.dto.stage.StageRollBackRequest;
import cn.cordys.common.dto.stage.StageUpdateRequest;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.contract.domain.ContractStageConfig;
import cn.cordys.crm.contract.mapper.ExtContractMapper;
import cn.cordys.crm.contract.mapper.ExtContractStageConfigMapper;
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
 * 管理合同阶段配置、流转顺序和回退设置。
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class ContractStageService {
    public static final Long DEFAULT_POS = 1L;
    @Resource
    private ExtContractStageConfigMapper extContractStageConfigMapper;
    @Resource
    private ExtContractMapper extContractMapper;
    @Resource
    private BaseMapper<ContractStageConfig> contractStageConfigMapper;
    @Resource
    private ExtStageAdvancedConfigMapper extStageAdvancedConfigMapper;
    @Resource
    private UserViewService userViewService;

    /**
     * 按组织和展示顺序读取合同阶段。统计只需要阶段选项，无需加载流转规则或逐阶段统计记录数。
     */
    public List<StageConfigResponse> listStages(String orgId) {
        return extContractStageConfigMapper.getStageConfigList(orgId);
    }

    /**
     * 按组织加载合同阶段和高级流转规则，使用合同表单的字段选项。
     */
    public StageConfigsResponse getStageConfigList(String orgId) {
        String formKey = FormKey.CONTRACT.getKey();
        List<StageConfigResponse> stages = listStages(orgId);
        List<StageAdvancedConfig> configs = extStageAdvancedConfigMapper.selectConfigByType(orgId, formKey);
        return StageConfigAssembler.buildList(stages, configs, stageId -> extContractMapper.countByStage(stageId),
                conditions -> userViewService.buildOptionMap(orgId, formKey, conditions));
    }

    /**
     * 添加合同状态流配置
     */
    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.ADD)
    public String addStageConfig(StageAddRequest request, String userId, String orgId) {
        checkConfigCount(orgId);
        Long pos = DEFAULT_POS;
        Boolean afootRollBack = true;
        Boolean endRollBack = false;
        //源节点
        ContractStageConfig target = contractStageConfigMapper.selectByPrimaryKey(request.getTargetId());
        if (target != null) {
            pos = target.getPos();
            //target正常不会为空
            if (request.getDropPosition() == -1) {
                extContractStageConfigMapper.moveUpStageConfig(pos, orgId, DEFAULT_POS);
            } else {
                extContractStageConfigMapper.moveDownStageConfig(pos, orgId, DEFAULT_POS);
                pos = pos + 1;
            }
            afootRollBack = target.getAfootRollBack();
            endRollBack = target.getEndRollBack();
        }

        ContractStageConfig stageConfig = new ContractStageConfig();
        stageConfig.setId(IDGenerator.nextStr());
        stageConfig.setName(request.getName());
        stageConfig.setType(request.getType());
        stageConfig.setAfootRollBack(afootRollBack);
        stageConfig.setEndRollBack(endRollBack);
        stageConfig.setPos(pos);
        stageConfig.setCirculationType(target.getCirculationType());
        stageConfig.setOrganizationId(orgId);
        stageConfig.setCreateUser(userId);
        stageConfig.setUpdateUser(userId);
        stageConfig.setCreateTime(System.currentTimeMillis());
        stageConfig.setUpdateTime(System.currentTimeMillis());
        contractStageConfigMapper.insert(stageConfig);

        OperationLogContext.setContext(LogContextInfo.builder()
                .modifiedValue(stageConfig)
                .resourceId(stageConfig.getId())
                .resourceName(Translator.get("contract_stage_setting").concat(":").concat(request.getName()))
                .build());

        return stageConfig.getId();
    }

    /**
     * 配置数量校验
     */
    private void checkConfigCount(String orgId) {
        if (extContractStageConfigMapper.countStageConfig(orgId) > 15) {
            throw new GenericException(Translator.get("contract_stage_config_list"));
        }
    }

    /**
     * 删除
     */
    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id) {
        ContractStageConfig stageConfig = deletePreCheck(id);
        contractStageConfigMapper.deleteByPrimaryKey(id);
        // 设置操作对象
        OperationLogContext
                .setResourceName(Translator.get("contract_stage_setting").concat(":").concat(stageConfig.getName()));
    }

    private ContractStageConfig deletePreCheck(String id) {
        ContractStageConfig stageConfig = contractStageConfigMapper.selectByPrimaryKey(id);
        if (stageConfig == null) {
            throw new GenericException(Translator.get("contract_stage_delete"));
        }
        return stageConfig;
    }

    /**
     * 更新合同阶段回退设置
     */
    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.UPDATE)
    public void updateRollBack(StageRollBackRequest request, String orgId) {
        LambdaQueryWrapper<ContractStageConfig> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ContractStageConfig::getOrganizationId, orgId);
        List<ContractStageConfig> stageConfigList = contractStageConfigMapper.selectListByLambda(wrapper);
        extContractStageConfigMapper.updateRollBack(request, orgId);

        ContractStageConfig first = stageConfigList.getFirst();
        OperationLogContext.setContext(StageConfigAssembler.buildRollBackLog(orgId, "contract_stage_setting",
                first.getAfootRollBack(), first.getEndRollBack(), request));
    }

    /**
     * 更新配置
     */
    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.UPDATE)
    public void update(StageUpdateRequest request, String userId) {
        ContractStageConfig oldStageConfig = contractStageConfigMapper.selectByPrimaryKey(request.getId());
        if (oldStageConfig == null) {
            throw new GenericException(Translator.get("order_stage_not_exist"));
        }
        extContractStageConfigMapper.updateStageConfig(request, userId);

        Map<String, String> originalVal = new HashMap<>(1);
        originalVal.put("contractStage", oldStageConfig.getName());
        Map<String, String> modifiedVal = new HashMap<>(1);
        modifiedVal.put("contractStage", request.getName());
        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceId(request.getId())
                        .resourceName(Translator.get("contract_stage_setting"))
                        .originalValue(originalVal)
                        .modifiedValue(modifiedVal)
                        .build());
    }

    /**
     * 排序
     */
    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.UPDATE)
    public void sort(List<String> ids, String orgId) {
        List<StageConfigResponse> oldStageConfigList = extContractStageConfigMapper.getStageConfigList(orgId);
        List<String> oldNames = oldStageConfigList.stream().map(StageConfigResponse::getName).toList();

        for (int i = 0; i < ids.size(); i++) {
            extContractStageConfigMapper.updatePos(ids.get(i), (long) (i + 1));
        }

        List<StageConfigResponse> newStageConfigList = extContractStageConfigMapper.getStageConfigList(orgId);
        List<String> newNames = newStageConfigList.stream().map(StageConfigResponse::getName).toList();

        Map<String, List<String>> originalVal = new HashMap<>(1);
        originalVal.put("stageSort", oldNames);
        Map<String, List<String>> modifiedVal = new HashMap<>(1);
        modifiedVal.put("stageSort", newNames);
        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceId(orgId)
                        .resourceName(Translator.get("contract_stage_setting"))
                        .originalValue(originalVal)
                        .modifiedValue(modifiedVal)
                        .build());
    }
}
