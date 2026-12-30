package cn.cordys.crm.agent.service;

import cn.cordys.common.dto.JsonDifferenceDTO;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.domain.AgentTermCatalog;
import cn.cordys.crm.agent.mapper.ExtAgentModelMapper;
import cn.cordys.crm.system.service.BaseModuleLogService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Agent 配置操作日志详情。仅在本次请求内按组织批量解析名称，不加载模型密钥。
 */
@Service
@Transactional(readOnly = true)
public class AgentLogService extends BaseModuleLogService {

    private static final Set<String> COMMON_FIELDS = Set.of("name", "enable", "triggerType");
    private static final Set<String> ENUM_FIELDS = Set.of("triggerType", "confirmationLevel", "scope");
    private static final Set<String> ENABLED = Set.of("true", "enable", "enabled", "启用");
    private static final Set<String> DISABLED = Set.of("false", "disable", "disabled", "禁用");

    @Resource
    private ExtAgentModelMapper agentModelMapper;
    @Resource
    private BaseMapper<AgentTermCatalog> agentTermCatalogMapper;

    private static Stream<String> splitModelIds(Object value) {
        return value == null ? Stream.empty() : Arrays.stream(value.toString().split(",", -1)).map(String::trim);
    }

    @Override
    public List<JsonDifferenceDTO> handleLogField(List<JsonDifferenceDTO> differences, String orgId) {
        Set<String> modelIds = new HashSet<>();
        Set<String> catalogIds = new HashSet<>();
        for (JsonDifferenceDTO diff : differences) {
            prepareLogField(diff, modelIds, catalogIds);
        }
        Map<String, String> models = modelNames(orgId, modelIds);
        Map<String, String> catalogs = catalogNames(orgId, catalogIds);
        for (JsonDifferenceDTO diff : differences) {
            String column = diff.getColumn();
            String key = column != null && COMMON_FIELDS.contains(column) ? "log." + column : "log.agent." + column;
            diff.setColumnName(Translator.get(key, column));
            diff.setOldValueName(displayValue(column, diff.getOldValue(), models, catalogs));
            diff.setNewValueName(displayValue(column, diff.getNewValue(), models, catalogs));
        }
        return differences;
    }

    private static void prepareLogField(JsonDifferenceDTO diff, Set<String> modelIds, Set<String> catalogIds) {
        switch (diff.getColumn()) {
            case "applicableModel", "chatModels", "taskModels" -> {
                Stream.concat(splitModelIds(diff.getOldValue()), splitModelIds(diff.getNewValue()))
                        .filter(StringUtils::isNotBlank).forEach(modelIds::add);
            }
            case "catalogId" -> Stream.of(diff.getOldValue(), diff.getNewValue())
                    .filter(Objects::nonNull).map(Object::toString).filter(StringUtils::isNotBlank)
                    .forEach(catalogIds::add);
            case "apiKey" -> {
                // 旧日志也只返回掩码，原值和展示值都可能被序列化。
                diff.setOldValue(AgentModelService.maskApiKey(Objects.toString(diff.getOldValue(), null)));
                diff.setNewValue(AgentModelService.maskApiKey(Objects.toString(diff.getNewValue(), null)));
            }
            case null, default -> {
                // 普通字段无需预取。
            }
        }
    }

    private Map<String, String> modelNames(String orgId, Set<String> ids) {
        if (StringUtils.isBlank(orgId) || ids.isEmpty()) {
            return Map.of();
        }
        return agentModelMapper.selectSystemModelNames(orgId, ids).stream()
                .collect(Collectors.toMap(OptionDTO::getIdAsString, OptionDTO::getName));
    }

    private Map<String, String> catalogNames(String orgId, Set<String> ids) {
        if (StringUtils.isBlank(orgId) || ids.isEmpty()) {
            return Map.of();
        }
        var wrapper = new LambdaQueryWrapper<AgentTermCatalog>();
        wrapper.eq(AgentTermCatalog::getOrganizationId, orgId).in(AgentTermCatalog::getId, List.copyOf(ids));
        return agentTermCatalogMapper.selectListByLambda(wrapper).stream()
                .filter(catalog -> orgId.equals(catalog.getOrganizationId()))
                .collect(Collectors.toMap(AgentTermCatalog::getId,
                        catalog -> StringUtils.defaultIfBlank(catalog.getName(), catalog.getId())));
    }

    /**
     * 按日志顺序展示模型，已删除的模型和分类仍保留日志原有 ID。
     */
    private Object displayValue(String column, Object value, Map<String, String> models, Map<String, String> catalogs) {
        if (column == null || value == null) {
            return value;
        }
        String raw = value.toString();
        return switch (column) {
            case "applicableModel" -> models.getOrDefault(raw, raw);
            case "chatModels", "taskModels" -> displayModels(raw, models);
            case "catalogId" -> catalogs.getOrDefault(raw, raw);
            default -> localizeValue(column, value);
        };
    }

    private static Object localizeValue(String column, Object value) {
        String raw = value.toString();
        if ("enable".equals(column)) {
            return displayEnabled(raw);
        }
        if ("fallback".equals(column)) {
            return Translator.get("log.agent.fallback." + raw.toLowerCase(Locale.ROOT), raw);
        }
        return ENUM_FIELDS.contains(column) ? Translator.get("log.agent." + column + "." + raw, raw) : value;
    }

    private static String displayEnabled(String value) {
        String normalized = value.toLowerCase(Locale.ROOT);
        if (ENABLED.contains(normalized)) {
            return Translator.get("log.enable.true");
        }
        return DISABLED.contains(normalized) ? Translator.get("log.enable.false") : value;
    }

    private static String displayModels(String value, Map<String, String> models) {
        // 空位决定默认与备用模型的顺序，不能在展示时合并。
        return splitModelIds(value)
                .map(id -> id.isEmpty() ? "—" : models.getOrDefault(id, id))
                .collect(Collectors.joining(", "));
    }
}
