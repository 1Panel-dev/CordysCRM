package cn.cordys.common.response;

import cn.cordys.common.domain.BaseModel;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.mapper.ExtAgentWriteReceiptMapper;
import cn.cordys.common.mapper.WriteReceiptMapper.Module;
import cn.cordys.common.response.handler.WriteReceipt.Action;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.follow.dto.request.FollowUpRecordAddRequest;
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.aspectj.lang.ProceedingJoinPoint;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** 助手写入按工具调用和目标防重。原 Controller 及 Service 仍负责现时权限、表单和业务校验。 */
@Service
@RequiredArgsConstructor
public class AgentWriteGuard {
    static final String HEADER = "X-Cordys-Agent-Action";
    private static final Pattern GRANT = Pattern.compile("([a-f0-9]{32}):([0-9]|[1-9][0-9]):([a-f0-9]{64}):([a-f0-9]{64})");

    private final ExtAgentWriteReceiptMapper mapper;

    /** 先锁请求和动作，再核验目标版本。原业务异常及回执异常均回滚，外部通知不在本地原子性范围内。 */
    @Transactional(rollbackFor = Throwable.class)
    public Object submit(ProceedingJoinPoint call, String grant, String org, String user, Module module,
                         Action action, List<String> targets) throws Throwable {
        var match = GRANT.matcher(grant);
        if (!match.matches() || StringUtils.isAnyBlank(org, user)) {
            throw invalid();
        }
        String id = match.group(1);
        int item = Integer.parseInt(match.group(2));
        String tool = "crm_record_" + action.name().toLowerCase(Locale.ROOT);
        String proofHash = DigestUtils.sha256Hex(match.group(3) + ":" + tool + ":" + match.group(4));
        var bound = mapper.lockItem(org, user, id, item);
        if (bound == null || !tool.equals(bound.tool()) || !proofHash.equals(bound.proofHash())
                || !module.name().equals(bound.moduleKey()) || bound.targetVersions() == null) {
            throw invalid();
        }
        Map<String, Long> versions = JSON.parseObject(bound.targetVersions(), new TypeReference<>() {
        });
        // 转记录按真实入参锁定来源计划，仍用新记录生成创建回执。漏传或替换计划 ID 都不能消费授权。
        String sourcePlanId = action == Action.CREATE && module == Module.FOLLOW_RECORD
                ? ((FollowUpRecordAddRequest) call.getArgs()[0]).getSourcePlanId() : null;
        List<String> versionTargets = sourcePlanId == null ? targets : List.of(sourcePlanId);
        if (versions == null || !matches(sourcePlanId == null ? action : Action.UPDATE, versionTargets, versions)) {
            throw invalid();
        }
        List<String> keys = action == Action.CREATE ? List.of("") : targets;
        if (mapper.consumed(id, item, keys) != 0) {
            throw new GenericException("写入已提交，请查询原回执");
        }
        if (!versionTargets.isEmpty()) {
            var rows = mapper.lockTargets(sourcePlanId == null ? module : Module.FOLLOW_PLAN, org, versionTargets);
            if (rows.size() != versionTargets.size() || rows.stream().anyMatch(row ->
                    row.updateTime() == null || !row.updateTime().equals(versions.get(row.id())))) {
                throw new GenericException("目标记录已变化，请重新核对并确认");
            }
        }
        if (bound.expiresAt() <= System.currentTimeMillis()) {
            throw invalid();
        }
        Object result = call.proceed();
        String createdId = action == Action.CREATE && result instanceof BaseModel model ? model.getId() : null;
        // 仅证明本次本地调用提交。延期审批、部分处理和独立回读仍由现有逐项业务回执判断。
        mapper.record(id, item, keys, createdId, System.currentTimeMillis());
        return result;
    }

    static boolean matches(Action action, List<String> targets, Map<String, Long> versions) {
        if (action == Action.CREATE) {
            return targets.isEmpty() && versions.isEmpty();
        }
        // 无批量端点的模块由 MCP 逐条删除，仍只能消费原批次内对应的一项。
        return !targets.isEmpty() && versions.keySet().containsAll(targets)
                && ((action == Action.DELETE && targets.size() == 1) || targets.size() == versions.size());
    }

    static GenericException invalid() {
        return new GenericException("写入授权无效或已失效，请重新确认");
    }
}
