package cn.cordys.crm.agent.task.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunFailure;
import cn.cordys.crm.agent.constants.AgentTaskExecuteStatus;
import cn.cordys.crm.agent.domain.AgentTaskExecuteLog;
import cn.cordys.crm.agent.dto.AgentTaskExecuteLogQueryRequest;
import cn.cordys.crm.agent.dto.AgentTaskExecuteLogResponse;
import cn.cordys.crm.agent.mapper.ExtAgentTaskExecuteLogMapper;
import cn.cordys.mybatis.BaseMapper;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@Transactional(rollbackFor = Exception.class)
public class AgentTaskExecuteLogService {

    private static final int RESULT_MAX_LEN = 255;

    @Resource
    private BaseMapper<AgentTaskExecuteLog> agentTaskExecuteLogMapper;
    @Resource
    private ExtAgentTaskExecuteLogMapper extAgentTaskExecuteLogMapper;
    @Resource
    private AgentRunClient agentRunClient;

    public Pager<List<AgentTaskExecuteLogResponse>> page(AgentTaskExecuteLogQueryRequest request, String orgId) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<AgentTaskExecuteLogResponse> records = extAgentTaskExecuteLogMapper.page(request, orgId);
        return PageUtils.setPageInfo(page, records);
    }

    /**
     * 执行日志保留任务删除前的组织快照，停止或删除时依此校验归属。
     */
    private AgentTaskExecuteLog get(String id, String orgId) {
        return Optional.ofNullable(agentTaskExecuteLogMapper.selectByPrimaryKey(id))
                .filter(record -> StringUtils.isNotBlank(orgId) && orgId.equals(record.getOrganizationId()))
                .orElseThrow(() -> new GenericException(Translator.get("agent.task_execution_log.not_exist")));
    }

    public void stop(String id, String currentUser, String orgId) {
        AgentTaskExecuteLog record = get(id, orgId);
        String status = record.getStatus();
        if (!AgentTaskExecuteStatus.RUNNING.name().equals(status)
                || extAgentTaskExecuteLogMapper.stopRunning(record.getId(), orgId) == 0) {
            log.info("[agent-task-execute-log] stop skipped: status={} id={}", status, id);
            return;
        }
        String runId = record.getRunId();
        if (StringUtils.isBlank(runId)) {
            log.warn("[agent-task-execute-log] stop has no runId, Agent cancel skipped: id={}", id);
            return;
        }
        try {
            agentRunClient.cancelRun(runId, currentUser, record.getOrganizationId());
        } catch (Exception e) {
            log.atError().addArgument(id).addArgument(runId).addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-task-execute-log] stop failed: id={} runId={} type={}");
            throw new GenericException(AgentRunFailure.friendlyMessage(e, "任务停止失败，请稍后重试"));
        }
    }

    public void delete(String id, String orgId) {
        agentTaskExecuteLogMapper.delete(get(id, orgId));
    }

    /**
     * 只允许从运行中进入终态，重复回调或人工停止后均保留已有结果。
     */
    public void finish(String runId, String orgId, boolean completed, String result) {
        if (StringUtils.isAnyBlank(runId, orgId)) {
            return;
        }
        var status = completed ? AgentTaskExecuteStatus.COMPLETED : AgentTaskExecuteStatus.STOPPED;
        String summary = result != null && result.codePointCount(0, result.length()) > RESULT_MAX_LEN
                ? result.substring(0, result.offsetByCodePoints(0, RESULT_MAX_LEN)) : result;
        extAgentTaskExecuteLogMapper.finishRunning(runId, orgId, status.name(), summary);
    }
}
