package cn.cordys.crm.agent.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.domain.AgentModelStrategy;
import cn.cordys.crm.agent.dto.AgentModelStrategyRequest;
import cn.cordys.crm.agent.dto.AgentModelStrategyResponse;
import cn.cordys.crm.agent.mapper.ExtAgentModelMapper;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 每个组织独立维护系统模型优先级，兼容原有策略表和默认组织的历史配置。
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class AgentModelStrategyService {

    private static final String DEFAULT_STRATEGY_ID = "default";
    private static final String ID_DELIMITER = ",";
    private static final int MAX_COLUMN_LENGTH = 1000;

    @Resource
    private BaseMapper<AgentModelStrategy> agentModelStrategyMapper;
    @Resource
    private ExtAgentModelMapper modelMapper;

    private static String strategyId(String orgId) {
        if (StringUtils.isBlank(orgId) || orgId.length() > 32) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        // 历史主键仅归默认组织。其他组织使用固定长度的十六进制键，避免与 default 或不区分大小写的主键冲突。
        return OrganizationContext.DEFAULT_ORGANIZATION_ID.equals(orgId)
                ? DEFAULT_STRATEGY_ID : DigestUtils.sha256Hex(orgId).substring(0, 32);
    }

    private static Set<String> ids(List<String> chat, List<String> task) {
        return Stream.concat(chat.stream(), task.stream()).filter(StringUtils::isNotBlank).collect(Collectors.toSet());
    }

    private static List<String> visible(List<String> ids, Set<String> owned) {
        return ids.stream().map(id -> owned.contains(id) ? id : "").toList();
    }

    private static String joinIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return "";
        }
        if (ids.stream().anyMatch(id -> id == null || id.length() > 32 || id.contains(ID_DELIMITER)
                || !id.equals(id.strip()))) {
            throw new GenericException(CrmHttpResultCode.VALIDATE_FAILED);
        }
        String joined = String.join(ID_DELIMITER, ids);
        if (joined.length() > MAX_COLUMN_LENGTH) {
            throw new GenericException(CrmHttpResultCode.VALIDATE_FAILED);
        }
        return joined;
    }

    private static List<String> splitIds(String ids) {
        // 保留末尾空槽，未配置时仍返回一个空字符串供前端编辑。
        return Arrays.asList(StringUtils.defaultString(ids).split(ID_DELIMITER, -1));
    }

    /**
     * 对外展示前校验历史配置归属。已删除、个人或外组织的模型仅保留空位，不移动后续候选。
     */
    public AgentModelStrategyResponse get(String orgId) {
        var response = forSelection(orgId);
        var owned = ownedIds(orgId, ids(response.getChatModels(), response.getTaskModels()));
        response.setChatModels(visible(response.getChatModels(), owned));
        response.setTaskModels(visible(response.getTaskModels(), owned));
        return response;
    }

    /**
     * 仅供内部路由使用。选择 SQL 已限制组织、系统范围和可用状态，不再提前加载模型。
     */
    AgentModelStrategyResponse forSelection(String orgId) {
        String id = strategyId(orgId);
        AgentModelStrategy strategy = agentModelStrategyMapper.selectByPrimaryKey(id);
        var response = new AgentModelStrategyResponse();
        response.setId(id);
        response.setChatModels(splitIds(strategy == null ? null : strategy.getChatModels()));
        response.setTaskModels(splitIds(strategy == null ? null : strategy.getTaskModels()));
        response.setFallback(strategy == null || !Boolean.FALSE.equals(strategy.getFallback()));
        return response;
    }

    /**
     * 校验两组候选后整体保存，日志中的旧值也按当前组织过滤。
     */
    @OperationLog(module = LogModule.AGENT_MODEL_CONFIG, type = LogType.UPDATE)
    public void update(AgentModelStrategyRequest request, String orgId) {
        var strategy = new AgentModelStrategy();
        strategy.setId(strategyId(orgId));
        if (request == null || request.getFallback() == null) {
            throw new GenericException(CrmHttpResultCode.VALIDATE_FAILED);
        }
        strategy.setChatModels(joinIds(request.getChatModels()));
        strategy.setTaskModels(joinIds(request.getTaskModels()));
        strategy.setFallback(request.getFallback());

        var previous = agentModelStrategyMapper.selectByPrimaryKey(strategy.getId());
        var requested = ids(splitIds(strategy.getChatModels()), splitIds(strategy.getTaskModels()));
        var referenced = new HashSet<>(requested);
        if (previous != null) {
            referenced.addAll(ids(splitIds(previous.getChatModels()), splitIds(previous.getTaskModels())));
        }
        var owned = ownedIds(orgId, referenced);
        if (!owned.containsAll(requested)) {
            throw new GenericException(CrmHttpResultCode.VALIDATE_FAILED, Translator.get("agent.model.not_exist"));
        }

        var original = new AgentModelStrategy();
        if (previous == null) {
            agentModelStrategyMapper.insert(strategy);
        } else {
            original.setId(previous.getId());
            original.setChatModels(String.join(ID_DELIMITER, visible(splitIds(previous.getChatModels()), owned)));
            original.setTaskModels(String.join(ID_DELIMITER, visible(splitIds(previous.getTaskModels()), owned)));
            original.setFallback(previous.getFallback());
            agentModelStrategyMapper.updateById(strategy);
        }
        OperationLogContext.setContext(LogContextInfo.builder()
                .resourceId(strategy.getId())
                .resourceName(Translator.get("log.modelStrategy"))
                .originalValue(original)
                .modifiedValue(strategy)
                .build());
    }

    private Set<String> ownedIds(String orgId, Set<String> ids) {
        return ids.isEmpty() ? Set.of() : modelMapper.selectStrategyModelIds(orgId, ids);
    }
}
