package cn.cordys.crm.agent.task.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.client.AgentRunFailure;
import cn.cordys.crm.agent.constants.AgentExecutionScene;
import cn.cordys.crm.agent.domain.AgentTask;
import cn.cordys.crm.agent.dto.AgentTaskQueryRequest;
import cn.cordys.crm.agent.dto.AgentTaskRequest;
import cn.cordys.crm.agent.mapper.ExtAgentTaskMapper;
import cn.cordys.crm.agent.service.AgentModelSelector;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.ConnectException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@Transactional(rollbackFor = Exception.class)
public class AgentTaskService {

    public static final String TRIGGER_TYPE_CRON = "cron";
    /**
     * 事件触发类型任务：不绑定 cron，由系统内置凌晨 1 点扫描后统一调度。
     */
    public static final String TRIGGER_TYPE_EVENT = "event";
    private static final String DEFAULT_TIMEZONE = "Asia/Shanghai";

    @Resource
    private BaseMapper<AgentTask> agentTaskMapper;
    @Resource
    private ExtAgentTaskMapper extAgentTaskMapper;
    @Resource
    private AgentCronParser agentCronParser;
    @Resource
    private AgentTaskScheduler agentTaskScheduler;
    @Resource
    private AgentModelSelector agentModelSelector;

    public Pager<List<AgentTask>> page(AgentTaskQueryRequest request, String orgId) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        return PageUtils.setPageInfo(page, extAgentTaskMapper.list(request, orgId));
    }

    /**
     * 只有当前组织可管理该任务，Quartz 运行入口单独按已登记的任务 ID 加载。
     */
    public AgentTask get(String id, String orgId) {
        return Optional.ofNullable(agentTaskMapper.selectByPrimaryKey(id))
                .filter(task -> StringUtils.isNotBlank(orgId) && orgId.equals(task.getOrganizationId()))
                .orElseThrow(() -> new GenericException(Translator.get("agent.task.not_exist")));
    }

    @OperationLog(module = LogModule.AGENT_TASK_CONFIG, type = LogType.ADD, operator = "{#currentUser}")
    public void add(AgentTaskRequest request, String currentUser, String orgId) {
        checkNameUnique(request.getName(), orgId, null);
        AgentTask task = BeanUtils.copyBean(new AgentTask(), request);
        task.setId(IDGenerator.nextStr());
        task.setEnable(Boolean.TRUE.equals(request.getEnable()));
        task.setOrganizationId(orgId);
        task.setCreateUser(currentUser);
        task.setCreateTime(System.currentTimeMillis());
        task.setUpdateUser(currentUser);
        task.setUpdateTime(System.currentTimeMillis());
        agentTaskMapper.insert(task);
        synchronizeSchedule(task, false, currentUser);

        OperationLogContext.setContext(LogContextInfo.builder()
                .resourceId(task.getId())
                .resourceName(task.getName())
                .modifiedValue(task)
                .build());
    }

    @OperationLog(module = LogModule.AGENT_TASK_CONFIG, type = LogType.UPDATE, operator = "{#currentUser}")
    public void update(AgentTaskRequest request, String currentUser, String orgId) {
        AgentTask task = get(request.getId(), orgId);
        AgentTask original = BeanUtils.copyBean(new AgentTask(), task);
        BeanUtils.copyBean(task, request);
        checkNameUnique(request.getName(), orgId, task.getId());
        task.setEnable(Boolean.TRUE.equals(request.getEnable()));
        task.setUpdateUser(currentUser);
        task.setUpdateTime(System.currentTimeMillis());
        agentTaskMapper.updateById(task);
        synchronizeSchedule(task, isSchedulable(original), currentUser);

        OperationLogContext.setContext(LogContextInfo.builder()
                .resourceId(task.getId())
                .resourceName(task.getName())
                .originalValue(original)
                .modifiedValue(task)
                .build());
    }

    @OperationLog(module = LogModule.AGENT_TASK_CONFIG, type = LogType.UPDATE, operator = "{#currentUser}")
    public void setEnabled(String id, boolean enable, String currentUser, String orgId) {
        AgentTask task = get(id, orgId);
        if (task.isEnable() == enable) {
            return;
        }
        if (extAgentTaskMapper.updateEnabled(id, orgId, enable, currentUser, System.currentTimeMillis()) == 0) {
            return;
        }
        boolean wasScheduled = isSchedulable(task);
        task.setEnable(enable);
        synchronizeSchedule(task, wasScheduled, currentUser);
        OperationLogContext.setContext(LogContextInfo.builder()
                .resourceId(task.getId())
                .resourceName(task.getName())
                .originalValue(Map.of("enable", !enable))
                .modifiedValue(Map.of("enable", enable))
                .build());
    }

    /**
     * 仅启用的定时任务需要调用模型解析时间。解析或调度失败时回滚本次写入。
     */
    private void synchronizeSchedule(AgentTask task, boolean wasScheduled, String currentUser) {
        if (!isSchedulable(task)) {
            if (wasScheduled) {
                agentTaskScheduler.unschedule(task.getId());
            }
            return;
        }
        String cron = parseCron(task.getExecutionCondition(), currentUser, task.getOrganizationId());
        if (wasScheduled) {
            agentTaskScheduler.reload(task, cron);
        } else {
            agentTaskScheduler.schedule(task, cron);
        }
    }

    @OperationLog(module = LogModule.AGENT_TASK_CONFIG, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id, String orgId) {
        AgentTask task = get(id, orgId);
        agentTaskScheduler.unschedule(task.getId());
        agentTaskMapper.delete(task);
        OperationLogContext.setResourceName(task.getName());
    }

    /**
     * 事件扫描调用：列出所有启用且 triggerType=event 的任务。
     */
    public List<AgentTask> listEnabledEventTasks() {
        AgentTask condition = new AgentTask();
        condition.setTriggerType(TRIGGER_TYPE_EVENT);
        condition.setEnable(true);
        return agentTaskMapper.select(condition);
    }

    private boolean isSchedulable(AgentTask task) {
        return TRIGGER_TYPE_CRON.equals(task.getTriggerType()) && task.isEnable();
    }

    /**
     * 校验同一组织内全局任务名称唯一。
     */
    private void checkNameUnique(String name, String orgId, String excludeId) {
        LambdaQueryWrapper<AgentTask> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(AgentTask::getOrganizationId, orgId)
                .eq(AgentTask::getName, name);
        if (excludeId != null) {
            wrapper.nq(AgentTask::getId, excludeId);
        }
        if (CollectionUtils.isNotEmpty(agentTaskMapper.selectListByLambda(wrapper))) {
            throw new GenericException(Translator.get("agent.task.name.duplicate"));
        }
    }

    /**
     * 校验并解析 cron 描述为 Quartz 表达式，统一抛 {@link GenericException}。
     * 条件为空 → 抛 i18n key {@code agent.task.cron_condition_required}；
     * Agent 不可达（根因为 {@link java.net.ConnectException}）→ 返回统一服务不可用提示；
     * 其他解析失败 → 抛根因 message，兜底 i18n key {@code agent.task.cron_parse_failed}。
     * 回滚与响应翻译由上游（{@code @Transactional} / {@code RestControllerExceptionHandler}）统一处理。
     */
    private String parseCron(String description, String currentUser, String orgId) {
        if (StringUtils.isBlank(description)) {
            throw new GenericException(Translator.get("agent.task.cron_condition_required"));
        }
        try {
            return agentCronParser.parse(
                    description, DEFAULT_TIMEZONE,
                    agentModelSelector.selectSystemModel(
                            AgentExecutionScene.CRON_PARSE, orgId, null), currentUser, orgId).getCron();
        } catch (Exception e) {
            log.atWarn().addArgument(() -> e.getClass().getSimpleName()).log("[agent-task] cron parse failed type={}");
            throw new GenericException(describeCronParseFailure(e));
        }
    }

    private String describeCronParseFailure(Throwable e) {
        if (e instanceof ConnectException) {
            return Translator.get("agent.task.cron_service_unavailable");
        }
        return AgentRunFailure.friendlyMessage(e, Translator.get("agent.task.cron_parse_failed"));
    }

}
