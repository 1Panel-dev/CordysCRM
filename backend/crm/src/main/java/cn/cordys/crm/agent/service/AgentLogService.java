package cn.cordys.crm.agent.service;

import cn.cordys.common.dto.JsonDifferenceDTO;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.domain.AgentTermCatalog;
import cn.cordys.crm.system.service.BaseModuleLogService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    private static final Set<String> COMMON_FIELDS = Set.of("name", "enable");
    private static final Set<String> ENABLED = Set.of("true", "enable", "enabled", "启用");
    private static final Set<String> DISABLED = Set.of("false", "disable", "disabled", "禁用");

    @Resource
    private BaseMapper<AgentTermCatalog> agentTermCatalogMapper;

    @Override
    public List<JsonDifferenceDTO> handleLogField(List<JsonDifferenceDTO> differences, String orgId) {
        Set<String> catalogIds = new HashSet<>();
        for (JsonDifferenceDTO diff : differences) {
            prepareLogField(diff, catalogIds);
        }
        Map<String, String> catalogs = catalogNames(orgId, catalogIds);
        for (JsonDifferenceDTO diff : differences) {
            String column = diff.getColumn();
            String key = column != null && COMMON_FIELDS.contains(column) ? "log." + column : "log.agent." + column;
            diff.setColumnName(Translator.get(key, column));
            diff.setOldValueName(displayValue(column, diff.getOldValue(), catalogs));
            diff.setNewValueName(displayValue(column, diff.getNewValue(), catalogs));
        }
        return differences;
    }

    private static void prepareLogField(JsonDifferenceDTO diff, Set<String> catalogIds) {
        switch (diff.getColumn()) {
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

    private static Object displayValue(String column, Object value, Map<String, String> catalogs) {
        if (column == null || value == null) {
            return value;
        }
        String raw = value.toString();
        return switch (column) {
            case "catalogId" -> catalogs.getOrDefault(raw, raw);
            case "enable" -> displayEnabled(raw);
            case "scope" -> Translator.get("log.agent.scope." + raw, raw);
            default -> value;
        };
    }

    private static String displayEnabled(String value) {
        String normalized = value.toLowerCase(Locale.ROOT);
        if (ENABLED.contains(normalized)) {
            return Translator.get("log.enable.true");
        }
        return DISABLED.contains(normalized) ? Translator.get("log.enable.false") : value;
    }
}
