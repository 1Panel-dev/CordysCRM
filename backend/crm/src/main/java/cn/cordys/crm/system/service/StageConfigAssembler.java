package cn.cordys.crm.system.service;

import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.common.dto.FormOptionDTO;
import cn.cordys.common.dto.condition.FilterCondition;
import cn.cordys.common.dto.stage.CirculationFieldValue;
import cn.cordys.common.dto.stage.CirculationSetting;
import cn.cordys.common.dto.stage.StageConfigResponse;
import cn.cordys.common.dto.stage.StageConfigsResponse;
import cn.cordys.common.dto.stage.StageRollBackRequest;
import cn.cordys.common.dto.stage.Target;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.system.domain.StageAdvancedConfig;
import org.apache.commons.collections4.CollectionUtils;
import tools.jackson.core.type.TypeReference;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;

/**
 * 组装合同、订单和商机的阶段配置响应及回退设置日志。各模块负责按组织查询和更新数据。
 */
public final class StageConfigAssembler {

    private StageConfigAssembler() {
    }

    /**
     * 按传入的阶段顺序组装流转规则。保留原有阶段对象并逐个回填数据标记，避免丢失商机赢率等扩展字段。
     */
    public static StageConfigsResponse buildList(List<? extends StageConfigResponse> stages,
            List<StageAdvancedConfig> advancedConfigs, ToIntFunction<String> countByStage,
            Function<List<FilterCondition>, Map<String, List<FormOptionDTO>>> loadOptions) {
        StageConfigsResponse response = new StageConfigsResponse();
        response.setStageConfigList(stages);
        if (CollectionUtils.isNotEmpty(stages)) {
            StageConfigResponse first = stages.getFirst();
            response.setEndRollBack(first.getEndRollBack());
            response.setAfootRollBack(first.getAfootRollBack());
            stages.forEach(stage -> stage.setStageHasData(countByStage.applyAsInt(stage.getId()) > 0));
            response.setCirculationType(first.getCirculationType());
        }
        if (CollectionUtils.isEmpty(advancedConfigs)) {
            return response;
        }

        Map<String, List<StageAdvancedConfig>> groups = advancedConfigs.stream()
                .collect(Collectors.groupingBy(StageAdvancedConfig::getOriginId));
        Map<String, CirculationSetting> settings = new HashMap<>();
        List<CirculationFieldValue> fields = new ArrayList<>();
        groups.forEach((originId, configs) -> {
            CirculationSetting setting = new CirculationSetting();
            setting.setOriginId(originId);
            List<Target> targets = new ArrayList<>();
            for (StageAdvancedConfig config : configs) {
                Target target = new Target();
                target.setTargetId(config.getTargetId());
                target.setEnable(config.getEnable());
                List<CirculationFieldValue> values = JSON.parseObject(config.getFieldConfig(), new TypeReference<>() {
                });
                target.setCirculationFieldValues(values);
                targets.add(target);
                fields.addAll(values);
            }
            setting.setTargets(targets);
            setting.setModuleType(configs.getFirst().getModuleType());
            settings.put(originId, setting);
        });

        // 响应只展示现有阶段的规则，选项回显仍使用全部流转配置中的字段。
        response.setAdvancedConfigs(stages.stream()
                .map(stage -> settings.get(stage.getId()))
                .filter(Objects::nonNull)
                .toList());
        if (!fields.isEmpty()) {
            List<FilterCondition> conditions = new ArrayList<>();
            for (CirculationFieldValue field : fields) {
                FilterCondition condition = new FilterCondition();
                condition.setName(field.getFieldId());
                condition.setValue(field.getFieldValue());
                conditions.add(condition);
            }
            response.setOptionMap(loadOptions.apply(conditions));
        }
        return response;
    }

    /**
     * 阶段回退设置按组织生效。更新成功后，使用更新前首个阶段的设置与本次请求生成操作日志。
     */
    public static LogContextInfo buildRollBackLog(String orgId, String resourceNameKey,
            Boolean oldAfootRollBack, Boolean oldEndRollBack, StageRollBackRequest request) {
        Map<String, String> original = rollBackValues(oldAfootRollBack, oldEndRollBack);
        Map<String, String> modified = rollBackValues(request.getAfootRollBack(), request.getEndRollBack());
        return LogContextInfo.builder()
                .originalValue(original)
                .resourceName(Translator.get(resourceNameKey))
                .modifiedValue(modified)
                .resourceId(orgId)
                .build();
    }

    private static Map<String, String> rollBackValues(Boolean afootRollBack, Boolean endRollBack) {
        Map<String, String> values = new HashMap<>(1);
        values.put("afootRollBack", Translator.get("log.enable.".concat(afootRollBack.toString())));
        values.put("endRollBack", Translator.get("log.enable.".concat(endRollBack.toString())));
        return values;
    }
}
