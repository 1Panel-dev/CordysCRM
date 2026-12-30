package cn.cordys.crm.agent.mcp;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.domain.AgentMcpConfig;
import cn.cordys.crm.agent.dto.AgentMcpConfigItem;
import cn.cordys.crm.agent.dto.AgentRunMcpServer;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(rollbackFor = Exception.class)
public class AgentMcpConfigService {

    @Resource
    private BaseMapper<AgentMcpConfig> agentMcpConfigMapper;

    static AgentRunMcpServer toRunServer(AgentMcpConfig config, String userId, String orgId) {
        if (!isOwner(config, userId, orgId)) {
            throw new GenericException("MCP 配置不存在或不属于当前用户和组织");
        }
        try {
            return AgentMcpServerParser.parse(config.getName(), JSON.parseObject(config.getConfigJson()));
        } catch (RuntimeException e) {
            // 反序列化异常可能包含凭证，不能向请求或日志传递原文。
            throw new GenericException("MCP 配置无效，请重新导入远程 HTTP(S) 服务配置");
        }
    }

    /**
     * 删除与运行时解析共用严格的用户和组织归属校验。
     */
    private static boolean isOwner(AgentMcpConfig config, String userId, String orgId) {
        return config != null && userId != null && !userId.isBlank() && orgId != null && !orgId.isBlank()
                && userId.equals(config.getUserId()) && orgId.equals(config.getOrganizationId());
    }

    /**
     * 从配置文件中解析 mcpServers 或 servers 下所有 Server。
     *
     * @param configJson 配置
     * @return server 名 → server 配置 的映射
     */
    static Map<String, Object> extractServers(String configJson) {
        Map<?, ?> root = JSON.parseObject(configJson, Map.class);
        if (root == null) {
            return Map.of();
        }
        Object servers = root.get("mcpServers");
        Object alternate = root.get("servers");
        if (servers == null) {
            servers = alternate;
        } else if (alternate != null && !Objects.equals(servers, alternate)) {
            throw new IllegalArgumentException("MCP 服务映射冲突");
        }
        if (!(servers instanceof Map<?, ?> map)) {
            return Map.of();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        map.forEach((key, value) -> {
            if (!(key instanceof String name) || name.isBlank()) {
                throw new IllegalArgumentException("MCP 服务名称无效");
            }
            result.put(name, value);
        });
        return result;
    }

    /**
     * 每轮重新按租户和用户读取，不从历史对话恢复凭证。
     */
    public List<AgentRunMcpServer> resolveForRun(List<String> ids, String userId, String orgId) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        if (ids.size() > 5 || ids.stream().anyMatch(id -> id == null || id.isBlank())
                || new HashSet<>(ids).size() != ids.size()) {
            throw new GenericException("每次最多选择 5 个不同的 MCP 服务");
        }
        var query = new LambdaQueryWrapper<AgentMcpConfig>()
                .eq(AgentMcpConfig::getUserId, userId)
                .eq(AgentMcpConfig::getOrganizationId, orgId)
                .in(AgentMcpConfig::getId, ids);
        var configs = agentMcpConfigMapper.selectListByLambda(query).stream()
                .collect(Collectors.toMap(AgentMcpConfig::getId, Function.identity()));
        // 数据库不保证 IN 的返回顺序。按所选 ID 精确匹配，缺少或越权的配置一律拒绝。
        return ids.stream().map(id -> toRunServer(configs.get(id), userId, orgId)).toList();
    }

    public List<AgentMcpConfigItem> list(String userId, String orgId) {
        List<AgentMcpConfig> configs = agentMcpConfigMapper.selectListByLambda(
                new LambdaQueryWrapper<AgentMcpConfig>()
                        .eq(AgentMcpConfig::getUserId, userId)
                        .eq(AgentMcpConfig::getOrganizationId, orgId)
                        .orderByDesc(AgentMcpConfig::getCreateTime));
        return configs.stream().map(this::toItem).toList();
    }

    public void importFile(MultipartFile file, String currentUser, String orgId) {
        if (file == null || file.isEmpty()) {
            throw new GenericException(Translator.get("agent.mcp.file.empty"));
        }
        Map<String, Object> servers = readServers(file);
        boolean imported = false;
        for (var entry : servers.entrySet()) {
            try {
                AgentMcpServerParser.parse(entry.getKey(), entry.getValue());
            } catch (IllegalArgumentException invalidServer) {
                // 导入可混有 stdio 等非远程条目，不影响其余可用服务。
                continue;
            }
            saveServer(entry, currentUser, orgId);
            imported = true;
        }
        if (!imported) {
            throw new GenericException(Translator.get("agent.mcp.config.miss.server"));
        }
    }

    private static Map<String, Object> readServers(MultipartFile file) {
        try {
            return extractServers(new String(file.getBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new GenericException(Translator.get("agent.mcp.config.file.error"), e);
        } catch (RuntimeException e) {
            // 无效 JSON 可能包含原始密钥，只返回固定提示。
            throw new GenericException(Translator.get("agent.mcp.config.invalid"));
        }
    }

    private void saveServer(Map.Entry<String, Object> entry, String currentUser, String orgId) {
        long now = System.currentTimeMillis();
        AgentMcpConfig config = new AgentMcpConfig();
        config.setId(IDGenerator.nextStr());
        config.setName(entry.getKey());
        config.setConfigJson(JSON.toJSONString(entry.getValue()));
        config.setUserId(currentUser);
        config.setOrganizationId(orgId);
        config.setCreateUser(currentUser);
        config.setCreateTime(now);
        config.setUpdateUser(currentUser);
        config.setUpdateTime(now);
        agentMcpConfigMapper.insert(config);
    }

    public void delete(String id, String currentUser, String orgId) {
        AgentMcpConfig config = agentMcpConfigMapper.selectByPrimaryKey(id);
        if (!isOwner(config, currentUser, orgId)) {
            throw new GenericException(Translator.get("agent.mcp.no.permission"));
        }
        agentMcpConfigMapper.deleteByPrimaryKey(id);
    }

    private AgentMcpConfigItem toItem(AgentMcpConfig config) {
        AgentMcpConfigItem item = new AgentMcpConfigItem();
        item.setId(config.getId());
        item.setName(config.getName());
        return item;
    }

}
