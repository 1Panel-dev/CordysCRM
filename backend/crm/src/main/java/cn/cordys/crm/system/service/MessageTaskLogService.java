package cn.cordys.crm.system.service;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.dto.JsonDifferenceDTO;
import cn.cordys.common.dto.condition.FilterCondition;
import cn.cordys.common.resolver.field.AbstractModuleFieldResolver;
import cn.cordys.common.resolver.field.ModuleFieldResolverFactory;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.system.constants.message.ScopeIdTypeEnum;
import cn.cordys.crm.system.constants.message.TemplateEnum;
import cn.cordys.crm.system.domain.ModuleField;
import cn.cordys.crm.system.domain.ModuleForm;
import cn.cordys.crm.system.dto.ScopeNameDTO;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.message.ScheduleTypeConfig;
import cn.cordys.crm.system.dto.message.TriggerTypeConfigDTO;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.utils.MessageReceiverUtils;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.Locale;

@Slf4j
@Service
@Transactional(rollbackFor = Exception.class)
public class MessageTaskLogService extends BaseModuleLogService {

    @Resource
    private UserExtendService userExtendService;
    @Resource
    private BaseMapper<ModuleField> moduleFieldMapper;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private BaseMapper<ModuleForm> moduleFormMapper;

    @Override
    public List<JsonDifferenceDTO> handleLogField(List<JsonDifferenceDTO> differences, String orgId) {
        differences.forEach(differ -> translate(differ, orgId));
        return differences;
    }

    /**
     * 将差异字段翻译成具体的可读字段名与字段值。
     */
    private void translate(JsonDifferenceDTO differ, String orgId) {
        String column = differ.getColumn();
        if (Strings.CS.equals(column, "name")) {
            differ.setColumnName(Translator.get("log.name"));
            differ.setOldValueName(differ.getOldValue());
            differ.setNewValueName(differ.getNewValue());
        } else if (Strings.CS.equals(column, "triggerType")) {
            differ.setColumnName(Translator.get("log.triggerType"));
            differ.setOldValueName(translateTriggerType(differ.getOldValue()));
            differ.setNewValueName(translateTriggerType(differ.getNewValue()));
        } else if (Strings.CS.equals(column, "triggerConfig")) {
            differ.setColumnName(Translator.get("log.triggerConfig"));
            differ.setOldValueName(translateTriggerConfig(differ.getOldValue(), orgId));
            differ.setNewValueName(translateTriggerConfig(differ.getNewValue(), orgId));
        } else if (Strings.CS.equals(column, "receiveMethod")) {
            differ.setColumnName(Translator.get("log.receiveMethod"));
            differ.setOldValueName(translateReceiveMethod(differ.getOldValue()));
            differ.setNewValueName(translateReceiveMethod(differ.getNewValue()));
        } else if (Strings.CS.equals(column, "scopeId")) {
            differ.setColumnName(Translator.get("log.scopeId"));
            differ.setOldValueName(resolveMembers(differ.getOldValue()));
            differ.setNewValueName(resolveMembers(differ.getNewValue()));
        }else if (Strings.CS.equals(column, "enable")) {
            differ.setColumnName(Translator.get("log.enable"));
            differ.setOldValueName(translateEnable(differ.getOldValue()));
            differ.setNewValueName(translateEnable(differ.getNewValue()));
        } else {
            translatorDifferInfo(differ);
        }
        // 翻译后前后值相同则忽略该差异
        if (Objects.equals(differ.getOldValueName(), differ.getNewValueName())) {
            differ.setOldValueName(null);
            differ.setNewValueName(null);
        }
    }

    private Object translateEnable(Object value) {
        if (value == null) {
            return null;
        }
        String text = value.toString();
        if (Strings.CI.equalsAny(text, Boolean.TRUE.toString(), Boolean.FALSE.toString())) {
            return Translator.get("log.enable." + text.toLowerCase(Locale.ROOT));
        }
        return text;
    }

    private Object translateTriggerType(Object value) {
        if (value == null) {
            return null;
        }
        return Translator.get("log.triggerType." + value, value.toString());
    }

    private List<String> translateReceiveMethod(Object value) {
        return parseStringList(value).stream()
                .map(method -> Translator.get("log.receiveMethod." + method, method))
                .toList();
    }

    private List<String> translateTemplate(Object value) {
        return parseStringList(value).stream()
                .map(name -> {
                    TemplateEnum template = TemplateEnum.get(name);
                    return template == null ? name : Translator.get(template.getDescription());
                })
                .toList();
    }

    /**
     * 接收人：特殊接收人取枚举翻译，成员字段取字段名，其余按用户/角色/部门解析。
     */
    private List<String> resolveMembers(Object value) {
        List<String> scopeIds = parseStringList(value);
        if (CollectionUtils.isEmpty(scopeIds)) {
            return List.of();
        }
        List<String> normalIds = scopeIds.stream()
                .filter(id -> StringUtils.isNotBlank(id) && ScopeIdTypeEnum.get(id) == null)
                .toList();
        Map<String, ScopeNameDTO> scopeMap = normalIds.isEmpty() ? Map.of()
                : userExtendService.getScope(normalIds).stream()
                        .collect(Collectors.toMap(ScopeNameDTO::getId, Function.identity(), (a, b) -> b));
        Map<String, ModuleField> memberFields = loadMemberFields(scopeIds);

        List<String> members = new ArrayList<>();
        for (String id : scopeIds) {
            ScopeIdTypeEnum type = ScopeIdTypeEnum.get(id);
            ModuleField memberField = memberFields.get(id);
            ScopeNameDTO scope = scopeMap.get(id);
            if (type != null) {
                members.add(Translator.get(type.getDescription()));
            } else if (scope != null) {
                members.add(scope.getName());
            } else if (memberField != null) {
                members.add(memberField.getName());
            } else {
                members.add(id);
            }
        }
        return members;
    }

    private Map<String, ModuleField> loadMemberFields(List<String> scopeIds) {
        List<String> candidates = scopeIds.stream()
                .filter(id -> StringUtils.isNotBlank(id) && ScopeIdTypeEnum.get(id) == null)
                .distinct()
                .toList();
        if (CollectionUtils.isEmpty(candidates)) {
            return Map.of();
        }
        return moduleFieldMapper.selectByIds(candidates).stream()
                .filter(field -> MessageReceiverUtils.isMemberFieldType(field.getType()))
                .collect(Collectors.toMap(ModuleField::getId, Function.identity(), (a, b) -> a));
    }

    /**
     * 触发配置：按动作/定时/字段条件解析成可读文本。
     */
    private Object translateTriggerConfig(Object value, String orgId) {
        if (value == null) {
            return null;
        }
        String json = value.toString();
        if (StringUtils.isBlank(json)) {
            return null;
        }
        TriggerTypeConfigDTO config;
        try {
            config = JSON.parseObject(json, TriggerTypeConfigDTO.class);
        } catch (Exception e) {
            log.warn("解析消息触发配置失败: {}", json, e);
            return json;
        }
        if (config == null) {
            return json;
        }
        if (StringUtils.isNotBlank(config.getActionTypeConfig())) {
            return Translator.get("message." + config.getActionTypeConfig().toLowerCase(Locale.ROOT),
                    config.getActionTypeConfig());
        }
        if (config.getScheduleTypeConfig() != null) {
            return translateSchedule(config.getScheduleTypeConfig(), orgId);
        }
        if (CollectionUtils.isNotEmpty(config.getFieldTypeConfig())) {
            return config.getFieldTypeConfig().stream()
                    .map(condition -> translateCondition(condition, orgId))
                    .collect(Collectors.joining("；"));
        }
        return json;
    }

    private String translateSchedule(ScheduleTypeConfig schedule, String orgId) {
        List<String> parts = new ArrayList<>();
        if (StringUtils.isNotBlank(schedule.getFieldId())) {
            parts.add(resolveScheduleFieldName(schedule.getFieldId(), orgId));
        }
        if (StringUtils.isNotBlank(schedule.getDay())) {
            parts.add(schedule.getDay() + "天");
        }
        if (StringUtils.isNotBlank(schedule.getTime())) {
            parts.add(schedule.getTime());
        }
        if (StringUtils.isNotBlank(schedule.getRemindType())) {
            parts.add(Translator.get("log.remindType." + schedule.getRemindType(), schedule.getRemindType()));
        }
        return String.join(" ", parts);
    }

    /**
     * 解析定时提醒锚点字段的显示名称：fieldId 命中模块字段取字段名；
     * 否则按 businessKey(如 endTime/untilTime)反查所属表单字段名；仍解析不到时回退原值。
     */
    private String resolveScheduleFieldName(String fieldId, String orgId) {
        ModuleField moduleField = moduleFieldMapper.selectByPrimaryKey(fieldId);
        if (moduleField != null && StringUtils.isNotBlank(moduleField.getName())) {
            return moduleField.getName();
        }
        String formKey = resolveFormKeyByBusinessKey(fieldId);
        if (formKey != null && StringUtils.isNotBlank(orgId)) {
            try {
                ModuleFormConfigDTO formConfig = moduleFormCacheService.getBusinessFormConfig(formKey, orgId);
                return formConfig.getFields().stream()
                        .filter(field -> Strings.CS.equals(field.getBusinessKey(), fieldId))
                        .map(BaseField::getName)
                        .filter(StringUtils::isNotBlank)
                        .findFirst()
                        .orElse(fieldId);
            } catch (Exception e) {
                log.warn("解析定时提醒字段名称失败, fieldId:{}", fieldId, e);
            }
        }
        return fieldId;
    }

    /**
     * 旧格式 fieldId 为内置业务字段 businessKey(如 endTime/untilTime)，按 businessKey 反查所属表单 key。
     */
    private String resolveFormKeyByBusinessKey(String businessKey) {
        return Arrays.stream(BusinessModuleField.values())
                .filter(field -> Strings.CS.equals(businessKey, field.getBusinessKey()) && field.getFormKey() != null)
                .map(BusinessModuleField::getFormKey)
                .findFirst()
                .orElse(null);
    }

    private String translateCondition(FilterCondition condition, String orgId) {
        ModuleField moduleField = moduleFieldMapper.selectByPrimaryKey(condition.getName());
        BaseField field = moduleField == null ? null : loadConditionField(moduleField, orgId);
        // 模块字段取字段名(系统字段为字段名、模块字段为字段ID)，系统字段取 log.<name> 静态翻译(如 approvalStatus/stage)
        String fieldName = moduleField != null && StringUtils.isNotBlank(moduleField.getName())
                ? moduleField.getName()
                : Translator.get("log." + condition.getName(), condition.getName());
        String operator = Translator.get("log.operator." + condition.getOperator(), condition.getOperator());
        return fieldName + " " + operator + " " + translateConditionValue(condition, field).trim();
    }

    private String translateConditionValue(FilterCondition condition, BaseField field) {
        Object value = condition.getValue();
        if (value == null) {
            return "";
        }
        List<?> values = value instanceof List<?> list ? list : List.of(value);
        return values.stream()
                .map(v -> translateConditionFieldValue(condition, field, v))
                .collect(Collectors.joining("、"));
    }

    /**
     * 模块字段按其类型解析值(选项/成员/日期等→显示文本)；系统字段按 log.<name>.<value> 静态翻译(如 approvalStatus)。
     */
    @SuppressWarnings({ "rawtypes", "unchecked" })
    private String translateConditionFieldValue(FilterCondition condition, BaseField field, Object value) {
        if (field != null && value != null) {
            try {
                AbstractModuleFieldResolver resolver = ModuleFieldResolverFactory.getResolver(field.getType());
                if (resolver != null) {
                    Object display = resolver.transformToValue(field, value.toString());
                    if (display != null) {
                        return display.toString();
                    }
                }
            } catch (Exception e) {
                log.warn("解析消息条件值失败, fieldId:{}, value:{}", condition.getName(), value, e);
            }
        }
        return Translator.get("log." + condition.getName() + "." + value, value == null ? "" : value.toString());
    }

    /**
     * 加载模块字段对应的表单字段配置(含类型/选项)，用于值解析；系统字段(非模块字段ID)返回 null。
     */
    private BaseField loadConditionField(ModuleField moduleField, String orgId) {
        if (StringUtils.isBlank(orgId) || StringUtils.isBlank(moduleField.getFormId())) {
            return null;
        }
        ModuleForm form = moduleFormMapper.selectByPrimaryKey(moduleField.getFormId());
        if (form == null || StringUtils.isBlank(form.getFormKey())) {
            return null;
        }
        try {
            ModuleFormConfigDTO formConfig = moduleFormCacheService.getBusinessFormConfig(form.getFormKey(), orgId);
            return formConfig.getFields().stream()
                    .filter(candidate -> Strings.CS.equals(candidate.getId(), moduleField.getId()))
                    .findFirst()
                    .orElse(null);
        } catch (Exception e) {
            log.warn("解析消息条件字段失败, fieldId:{}", moduleField.getId(), e);
            return null;
        }
    }

    private List<String> parseStringList(Object value) {
        if (value == null) {
            return List.of();
        }
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).filter(StringUtils::isNotBlank).toList();
        }
        String text = value.toString();
        if (StringUtils.isBlank(text)) {
            return List.of();
        }
        try {
            return JSON.parseArray(text, String.class).stream().filter(StringUtils::isNotBlank).toList();
        } catch (Exception e) {
            return List.of();
        }
    }
}
