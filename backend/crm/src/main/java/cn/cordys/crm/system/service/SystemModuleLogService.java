package cn.cordys.crm.system.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.LinkScenarioKey;
import cn.cordys.common.dto.JsonDifferenceDTO;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.dto.stage.CirculationFieldValue;
import cn.cordys.common.dto.stage.StageConfigResponse;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.contract.mapper.ExtContractStageConfigMapper;
import cn.cordys.crm.opportunity.mapper.ExtOpportunityStageConfigMapper;
import cn.cordys.crm.order.mapper.ExtOrderStageConfigMapper;
import cn.cordys.crm.search.constants.SearchModuleEnum;
import cn.cordys.crm.system.constants.CirculationFieldValueTypeEnum;
import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.domain.ModuleField;
import cn.cordys.crm.system.domain.StageAdvancedConfig;
import cn.cordys.crm.system.dto.ScopeNameDTO;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.form.FormDetailTab;
import cn.cordys.crm.system.dto.form.FormProp;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.Locale;

@Service
@Transactional(rollbackFor = Exception.class)
@Slf4j
public class SystemModuleLogService extends BaseModuleLogService {

    public static final String LINK_KEY_SPILT = "-";
    @Resource
    private BaseMapper<ModuleField> moduleFieldMapper;
    @Resource
    private UserExtendService userExtendService;
    @Resource
    private ExtOrderStageConfigMapper extOrderStageConfigMapper;
    @Resource
    private ExtContractStageConfigMapper extContractStageConfigMapper;
    @Resource
    private ExtOpportunityStageConfigMapper extOpportunityStageConfigMapper;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    private List<BaseField> fields;
    private List<? extends StageConfigResponse> stageConfigList;

    @Override
    public List<JsonDifferenceDTO> handleLogField(List<JsonDifferenceDTO> differences, String orgId) {
        List<JsonDifferenceDTO> detailTabDifferences = new ArrayList<>();
        differences.forEach(differ -> {
            if (isLinkFormKey(differ.getColumn()) && differ.getColumn().split(LINK_KEY_SPILT).length == 2) {
                String[] splitKey = differ.getColumn().split(LINK_KEY_SPILT);
                differ.setColumnName(Translator.get("log." + splitKey[0] + ".link") + "-"
                        + Translator.get(splitKey[1].toLowerCase(Locale.ROOT)));
                handleLinkFieldsLogDetail(differ);
            }
            if (Strings.CS.equals("module.switch", differ.getColumn())) {
                differ.setColumnName(Translator.get(differ.getColumn()));
                differ.setOldValueName(differ.getOldValue());
                differ.setNewValueName(differ.getNewValue());
            }
            if (Strings.CS.equals("fields", differ.getColumn())) {
                differ.setColumnName(Translator.get("log." + differ.getColumn()));
                handleFieldsLogDetail(differ);
            }
            if (Strings.CS.equals("sort", differ.getColumn())) {
                differ.setColumnName(Translator.get("module.main.nav"));
                handleModuleMainNav(differ);
            }

            if (Strings.CS.equals("navigationSort", differ.getColumn())) {
                differ.setColumnName(Translator.get("top.navigation"));
                handleModuleMainNav(differ);
            }

            if (Strings.CS.equals("viewSize", differ.getColumn())) {
                differ.setColumnName(Translator.get("form.view.size"));
                differ.setOldValueName(Translator.get(differ.getOldValue().toString()));
                differ.setNewValueName(Translator.get(differ.getNewValue().toString()));
            }

            if (Strings.CS.equals("formProp", differ.getColumn())) {
                differ.setColumnName(Translator.get("log.form.prop"));
                handleFormPropLogDetail(differ);
                // 标签页属于 formProp，但需要独立展示，避免只修改标签页时前后文本相同。
                JsonDifferenceDTO detailTabDifference = buildDetailTabDifference(differ);
                if (detailTabDifference != null) {
                    detailTabDifferences.add(detailTabDifference);
                }
                if (Objects.equals(differ.getOldValueName(), differ.getNewValueName())) {
                    differ.setOldValueName(null);
                    differ.setNewValueName(null);
                }
            }

            if (Strings.CI.equalsAny(differ.getColumn(),
                    "rate", "stage", "contractStage", "orderStage", "afootRollBack", "endRollBack", "name")) {
                differ.setColumnName(Translator.get("log.".concat(differ.getColumn())));
                differ.setNewValueName(differ.getNewValue());
                differ.setOldValueName(differ.getOldValue());
            }

            if (Strings.CS.equals("stageSort", differ.getColumn())) {
                differ.setColumnName(Translator.get("opportunity_stage_setting"));
                differ.setNewValueName(differ.getNewValue());
                differ.setOldValueName(differ.getOldValue());
            }

            if (Strings.CS.equals("optBtnContent", differ.getColumn())) {
                differ.setColumnName(Translator.get("log.module.form.operate.btn"));
                differ.setNewValueName(getBtnContentList(differ.getNewValue()).toString());
                differ.setOldValueName(getBtnContentList(differ.getOldValue()).toString());
            }

            handlePoolConfig(differ);

            if (differ.getColumn().contains("searchAdvanced")) {
                searchSetting(differ);
            }

            if (Strings.CS.equalsAny(differ.getColumn(), "orderSetting", "contractSetting", "opportunitySetting")) {
                differ.setColumnName(Translator.get("advanced_circulation_setting"));
                switch (differ.getColumn()) {
                case "orderSetting" -> {
                    differ.setNewValueName(
                            String.join(", ", handleConfig(differ.getNewValue(), orgId, FormKey.ORDER.getKey())));
                    differ.setOldValueName(String.join(", ",
                            handleConfig(differ.getOldValue(), orgId, FormKey.ORDER.getKey()).toString()));
                }
                case "contractSetting" -> {
                    differ.setNewValueName(
                            String.join(", ", handleConfig(differ.getNewValue(), orgId, FormKey.CONTRACT.getKey())));
                    differ.setOldValueName(String.join(", ",
                            handleConfig(differ.getOldValue(), orgId, FormKey.CONTRACT.getKey()).toString()));
                }
                case "opportunitySetting" -> {
                    differ.setNewValueName(
                            String.join(", ", handleConfig(differ.getNewValue(), orgId, FormKey.OPPORTUNITY.getKey())));
                    differ.setOldValueName(String.join(", ",
                            handleConfig(differ.getOldValue(), orgId, FormKey.OPPORTUNITY.getKey()).toString()));
                }
                default -> {
                }
                }
            }

            if (Strings.CS.equals("circulationType", differ.getColumn())) {
                differ.setColumnName(Translator.get("circulation_setting"));
                differ.setNewValueName(differ.getNewValue());
                differ.setOldValueName(differ.getOldValue());
            }
        });

        differences.removeIf(differ -> differ.getOldValueName() == null && differ.getNewValueName() == null);
        differences.addAll(detailTabDifferences);
        return differences;
    }

    private JsonDifferenceDTO buildDetailTabDifference(JsonDifferenceDTO formPropDifference) {
        FormProp oldProp = parseFormProp(formPropDifference.getOldValue());
        FormProp newProp = parseFormProp(formPropDifference.getNewValue());
        List<FormDetailTab> oldTabs = oldProp == null ? null : oldProp.getDetailTabs();
        List<FormDetailTab> newTabs = newProp == null ? null : newProp.getDetailTabs();
        if (Objects.equals(oldTabs, newTabs)
                || ((oldTabs == null || oldTabs.isEmpty()) && (newTabs == null || newTabs.isEmpty()))) {
            return null;
        }

        JsonDifferenceDTO difference = new JsonDifferenceDTO();
        difference.setColumn("detailTabs");
        difference.setColumnName(Translator.get("log.form.detailTabs"));
        difference.setOldValue(oldTabs);
        difference.setNewValue(newTabs);
        difference.setOldValueName(formatDetailTabs(oldTabs));
        difference.setNewValueName(formatDetailTabs(newTabs));
        difference.setType(formPropDifference.getType());
        return difference;
    }

    private FormProp parseFormProp(Object value) {
        return value == null ? null : JSON.parseObject(JSON.toJSONString(value), FormProp.class);
    }

    private String formatDetailTabs(List<FormDetailTab> tabs) {
        if (tabs == null) {
            return "";
        }
        return tabs.stream().map(tab -> {
            List<String> details = new ArrayList<>();
            if (tab.getRelatedForm() != null) {
                details.add(optionName(tab.getRelatedForm()));
            }
            if (tab.getRelatedField() != null) {
                details.add(optionName(tab.getRelatedField()));
            }
            details.add(Translator.get(Boolean.FALSE.equals(tab.getEnable()) ? "log.enable.false" : "log.enable.true"));
            details.addFirst(tab.getName());
            return String.join(" - ", details);
        }).collect(Collectors.joining("\n"));
    }

    private String optionName(OptionDTO option) {
        return option.getName() != null && !option.getName().isBlank()
                ? option.getName()
                : Objects.toString(option.getId(), "");
    }

    private List<String> handleConfig(Object value, String orgId, String formKey) {
        List<String> newValuesList = new ArrayList<>();
        if (value != null) {
            try {
                List<StageAdvancedConfig> values = JSON.parseArray(
                        JSON.toJSONString(value),
                        StageAdvancedConfig.class);
                List<StageAdvancedConfig> list = values.stream()
                        .filter(valueConfig -> !Strings.CI.equals(valueConfig.getOriginId(), valueConfig.getTargetId()))
                        .toList();

                if (CollectionUtils.isNotEmpty(list)) {
                    if (Strings.CI.equals(formKey, FormKey.ORDER.getKey())) {
                        stageConfigList = extOrderStageConfigMapper.getStageConfigList(orgId);
                    } else if (Strings.CI.equals(formKey, FormKey.CONTRACT.getKey())) {
                        stageConfigList = extContractStageConfigMapper.getStageConfigList(orgId);
                    } else {
                        stageConfigList = extOpportunityStageConfigMapper.getStageConfigList(orgId);
                    }
                    fields = moduleFormCacheService.getBusinessFormConfig(formKey, orgId).getFields();

                    Map<String, String> configNameMap = stageConfigList.stream()
                            .collect(Collectors.toMap(StageConfigResponse::getId, StageConfigResponse::getName));

                    list.forEach(item -> {
                        String stageName = configNameMap.getOrDefault(item.getOriginId(), "") + " - "
                                + configNameMap.getOrDefault(item.getTargetId(), "")
                                + ": " + Translator.get("log.enable." + String.valueOf(item.getEnable()));
                        List<CirculationFieldValue> circulationFieldValues = JSON.parseObject(item.getFieldConfig(),
                                new TypeReference<>() {
                                });
                        if (CollectionUtils.isNotEmpty(circulationFieldValues)) {
                            String title = Translator.get("advanced_circulation_condition") + "\n" +
                                    Translator.get("advanced_circulation_condition_field") + "|"
                                    + Translator.get("advanced_circulation_condition_type") + "|"
                                    + Translator.get("advanced_circulation_condition_default_value") + "|"
                                    + Translator.get("isRequired");
                            String data = "";
                            String dateDefaultType = "";
                            try {
                                for (CirculationFieldValue fieldValue : circulationFieldValues) {
                                    BaseField baseField = fields.stream()
                                            .filter(field -> Strings.CI.equals(field.getId(), fieldValue.getFieldId()))
                                            .findFirst().orElse(null);
                                    if (baseField != null) {
                                        if (Strings.CI.equals(baseField.getType(), FieldType.DATE_TIME.name())) {
                                            switch (fieldValue.getDateDefaultType()) {
                                            case "custom" -> dateDefaultType = Translator.get("CUSTOM");
                                            case "current" -> dateDefaultType = Translator.get("CURRENT");
                                            default -> {
                                            }
                                            }
                                        }
                                        String s = baseField.getName() + "|" +
                                                Translator.get(fieldValue.getValueType()) + "|" + dateDefaultType +
                                                ((Strings.CI.equals(fieldValue.getValueType(),
                                                        CirculationFieldValueTypeEnum.FIXED_VALUE.name())
                                                        && (fieldValue.getFieldValue() != null))
                                                                ? transformFieldValue(baseField,
                                                                        fieldValue.getFieldValue())
                                                                : "")
                                                + "|" +
                                                Translator.get(fieldValue.getRequired().toString());
                                        data = (data + s) + "\n";
                                    }
                                }
                                newValuesList.add(stageName + "\n" + title + "\n" + data);
                            } catch (Exception e) {
                                log.error("handleConfig error: ", e);
                                newValuesList.add(stageName + "\n");
                            }
                        } else {
                            newValuesList.add(stageName + "\n");
                        }
                    });
                }
            } catch (Exception e) {
                log.error(e.getMessage(), e);
                //return newValuesList;
            }
        }
        return newValuesList;
    }

    private List<String> getBtnContentList(Object value) {
        List<String> newValuesList = new ArrayList<>();
        if (value != null) {
            try {
                List<Map<String, Object>> newValues = (List<Map<String, Object>>) value;
                newValuesList = newValues.stream()
                        .filter(newValue -> newValue.get("enable") != null && (Boolean) newValue.get("enable"))
                        .map(newValue -> (String) newValue.get("text"))
                        .toList();
            } catch (Exception e) {
                log.error(e.getMessage(), e);
                return newValuesList;
            }
        }
        return newValuesList;
    }

    private void handlePoolConfig(JsonDifferenceDTO differ) {
        if (Strings.CS.equals("scopeId", differ.getColumn())) {
            differ.setColumnName(Translator.get("log.pool.members"));
            handlePoolOwnerOrMember(differ);
        }

        if (Strings.CS.equals("ownerId", differ.getColumn())) {
            differ.setColumnName(Translator.get("log.pool.owner"));
            handlePoolOwnerOrMember(differ);
        }

        if (Strings.CS.equals("auto", differ.getColumn())) {
            differ.setColumnName(Translator.get("log.pool.auto"));
            differ.setNewValueName(differ.getNewValue());
            differ.setOldValueName(differ.getOldValue());
        }
    }

    private void searchSetting(JsonDifferenceDTO differ) {
        List<String> oldValues = parseFieldList(differ.getOldValue()).stream().map(String::valueOf).toList();
        List<String> newValues = parseFieldList(differ.getNewValue()).stream().map(String::valueOf).toList();
        if (CollectionUtils.isNotEmpty(oldValues)) {
            List<ModuleField> moduleFields = moduleFieldMapper.selectByIds(oldValues);
            differ.setOldValueName(moduleFields.stream()
                    .map(ModuleField::getName)
                    .toList());
        }
        if (CollectionUtils.isNotEmpty(newValues)) {
            List<ModuleField> moduleFields = moduleFieldMapper.selectByIds(newValues);
            differ.setNewValueName(moduleFields.stream()
                    .map(ModuleField::getName)
                    .toList());
        }
        switch (differ.getColumn()) {
        case SearchModuleEnum.SEARCH_ADVANCED_CLUE -> differ.setColumnName(Translator.get("clue"));
        case SearchModuleEnum.SEARCH_ADVANCED_CUSTOMER -> differ.setColumnName(Translator.get("customer"));
        case SearchModuleEnum.SEARCH_ADVANCED_CONTACT -> differ.setColumnName(Translator.get("contact"));
        case SearchModuleEnum.SEARCH_ADVANCED_PUBLIC -> differ.setColumnName(Translator.get("customer_pool"));
        case SearchModuleEnum.SEARCH_ADVANCED_CLUE_POOL -> differ.setColumnName(Translator.get("clue_pool"));
        case SearchModuleEnum.SEARCH_ADVANCED_OPPORTUNITY -> differ.setColumnName(Translator.get("opportunity"));
        }
    }

    private void handlePoolOwnerOrMember(JsonDifferenceDTO differ) {
        if (differ.getOldValue() != null) {
            List<ScopeNameDTO> oldScope = userExtendService
                    .getScope(JSON.parseArray((String) differ.getOldValue(), String.class));
            differ.setOldValueName(JSON.toJSONString(oldScope.stream().map(ScopeNameDTO::getName).toList()));
        }

        if (differ.getNewValue() != null) {
            List<ScopeNameDTO> newScope = userExtendService
                    .getScope(JSON.parseArray((String) differ.getNewValue(), String.class));
            differ.setNewValue(JSON.toJSONString(newScope.stream().map(ScopeNameDTO::getName).toList()));
        }
    }

    private void handleModuleMainNav(JsonDifferenceDTO differ) {
        // 将 oldValue 和 newValue 转为列表并映射为名称
        differ.setOldValueName(parseFieldList(differ.getOldValue())
                .stream()
                .map(String::valueOf)
                .map(Translator::get)
                .toList());

        differ.setNewValueName(parseFieldList(differ.getNewValue())
                .stream()
                .map(String::valueOf)
                .map(Translator::get)
                .toList());
    }

    private void handleLinkFieldsLogDetail(JsonDifferenceDTO differ) {
        Map<String, String> oldPairs = parseLinkFieldMap(differ.getOldValue());
        Map<String, String> newPairs = parseLinkFieldMap(differ.getNewValue());

        // 去重且保序
        Set<String> fieldIds = new LinkedHashSet<>();
        oldPairs.forEach((k, v) -> {
            fieldIds.add(k);
            fieldIds.add(v);
        });
        newPairs.forEach((k, v) -> {
            fieldIds.add(k);
            fieldIds.add(v);
        });

        Map<String, String> fieldMap = new HashMap<>();
        if (!fieldIds.isEmpty()) {
            LambdaQueryWrapper<ModuleField> queryWrapper = new LambdaQueryWrapper<>();
            queryWrapper.in(ModuleField::getId, new ArrayList<>(fieldIds));
            List<ModuleField> moduleFields = moduleFieldMapper.selectListByLambda(queryWrapper);
            fieldMap = moduleFields.stream()
                    .collect(Collectors.toMap(ModuleField::getId, ModuleField::getName, (a, b) -> a));
        }

        if (!oldPairs.isEmpty()) {
            differ.setOldValueName(toNamePairs(oldPairs, fieldMap));
        }
        if (!newPairs.isEmpty()) {
            differ.setNewValueName(toNamePairs(newPairs, fieldMap));
        }
    }

    private Map<String, String> parseLinkFieldMap(Object value) {
        Map<String, String> result = new LinkedHashMap<>();
        if (!(value instanceof List<?> list)) {
            return result;
        }
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> m)) {
                continue;
            }
            Object current = m.get("current");
            Object link = m.get("link");
            if (current != null && link != null) {
                result.put(String.valueOf(current), String.valueOf(link));
            }
        }
        return result;
    }

    private List<?> parseFieldList(Object value) {
        if (value instanceof List<?> list) {
            return list;
        }
        return Collections.emptyList();
    }

    private List<String> toNamePairs(Map<String, String> pairs, Map<String, String> fieldMap) {
        return pairs.entrySet().stream()
                .map(e -> fieldMap.getOrDefault(e.getKey(), e.getKey())
                        + "-" + fieldMap.getOrDefault(e.getValue(), e.getValue()))
                .collect(Collectors.toList());
    }

    private boolean isLinkFormKey(String key) {
        for (LinkScenarioKey linkKey : LinkScenarioKey.values()) {
            if (key.contains(linkKey.name())) {
                return true;
            }
        }
        return false;
    }
}
