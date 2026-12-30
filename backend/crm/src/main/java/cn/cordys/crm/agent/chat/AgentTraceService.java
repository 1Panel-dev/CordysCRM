package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.domain.AgentTrace;
import cn.cordys.crm.agent.domain.AgentTraceEvent;
import cn.cordys.crm.agent.dto.AgentTraceEventResponse;
import cn.cordys.crm.agent.dto.AgentTraceModelUsage;
import cn.cordys.crm.agent.dto.AgentTraceQueryRequest;
import cn.cordys.crm.agent.dto.AgentTraceResponse;
import cn.cordys.crm.agent.dto.AgentTraceTokenTotal;
import cn.cordys.crm.agent.mapper.AgentTraceTextHandler;
import cn.cordys.crm.agent.mapper.ExtAgentTraceMapper;
import cn.cordys.crm.agent.mapper.ExtAgentTraceMapper.TraceStorage;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.function.SingletonSupplier;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * AI 执行日志服务，负责保存日志和按组织查询执行记录。
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class AgentTraceService extends BaseService {

    private final ExtAgentTraceMapper extAgentTraceMapper;
    private final SingletonSupplier<TraceStorage> storage;

    public AgentTraceService(ExtAgentTraceMapper extAgentTraceMapper) {
        this.extAgentTraceMapper = extAgentTraceMapper;
        // 兼容旧表，首次访问才读取元数据，并发读取共享同一结果。
        this.storage = SingletonSupplier.of(extAgentTraceMapper::traceStorage);
    }

    /**
     * 从明细计算合计。没有用量记录时保留空值，区别于已记录的零消耗。
     */
    private static void fillModelUsages(AgentTraceEventResponse detail, List<AgentTraceModelUsage> usages) {
        if (usages.isEmpty()) {
            return;
        }
        long inputTokens = 0;
        long outputTokens = 0;
        long totalTokens = 0;
        long calls = 0;
        long failures = 0;
        long latencyMs = 0;
        for (AgentTraceModelUsage usage : usages) {
            inputTokens += usage.getInputTokens();
            outputTokens += usage.getOutputTokens();
            totalTokens += usage.getTotalTokens();
            calls += usage.getCallCount();
            failures += usage.getFailureCount();
            latencyMs += usage.getTotalLatencyMs();
        }
        detail.setModelUsages(usages);
        detail.setInputTokens(inputTokens);
        detail.setOutputTokens(outputTokens);
        detail.setTotalTokens(totalTokens);
        detail.setCallCount(calls);
        detail.setFailureCount(failures);
        detail.setTotalLatencyMs(latencyMs);
    }

    /**
     * 会话事务已结束。主表与详情在同一短事务中写入，失败时只回滚本次执行日志。
     */
    @Transactional(timeout = 3, rollbackFor = Exception.class)
    public void saveTraceWithEvent(AgentTrace trace, ChatRecordCollector.TraceSnapshot snapshot) {
        if (trace == null) {
            return;
        }
        TraceStorage columns = storage.obtain();
        boolean legacySchema = columns.getLegacyPromptLimit() > 0;
        String prompt = snapshot.tracePrompt(columns.getLegacyPromptLimit(), columns.getPromptBytes());
        if (trace.getId() == null || trace.getId().isBlank()) {
            trace.setId(IDGenerator.nextStr());
        }
        AgentTraceEvent event = new AgentTraceEvent();
        event.setId(trace.getId());
        byte[] input = prompt == null ? null : prompt.getBytes(StandardCharsets.UTF_8);
        // 未升级的旧库是字符列，只能保存明文。扩容后两种布局都可以按二进制压缩。
        if (!legacySchema || columns.isLegacyPromptBinary()) {
            input = AgentTraceTextHandler.encode(input);
        }
        if (!legacySchema) {
            event.setPrompt(input);
        }
        event.setTrace(AgentTraceTextHandler.encode(snapshot.traceBytes(prompt, columns.getTraceBytes())));
        extAgentTraceMapper.insertTrace(trace, input == null ? new byte[0] : input, legacySchema);
        extAgentTraceMapper.insertTraceEvent(event, legacySchema);
    }

    /**
     * 查询当前组织的一页执行日志，批量补齐操作人和模型用量，不加载原始输入或响应。
     */
    public Pager<List<AgentTraceResponse>> page(AgentTraceQueryRequest request, String orgId) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<AgentTraceResponse> records = extAgentTraceMapper.page(request, orgId);
        fillOperatorNames(records);
        fillUsageTotals(records, orgId);
        return PageUtils.setPageInfo(page, records);
    }

    /**
     * 先按组织验证日志归属，再按模型查询同一次执行的用量，避免重复读取用量表。
     */
    public AgentTraceEventResponse getEventDetail(String id, String orgId) {
        AgentTraceEventResponse detail = extAgentTraceMapper.selectTraceDetail(
                id, orgId, storage.obtain().getLegacyPromptLimit() > 0);
        if (detail == null) {
            throw new GenericException(Translator.get("agent.trace.not_exist"));
        }
        if (detail.getOperator() != null) {
            detail.setOperatorName(getUserName(detail.getOperator()));
        }
        if (StringUtils.isNotBlank(detail.getRunId())) {
            fillModelUsages(detail, extAgentTraceMapper.sumUsageByModel(detail.getRunId(), orgId));
        }
        return detail;
    }

    /**
     * 批量回填操作人名称。
     */
    private void fillOperatorNames(List<AgentTraceResponse> records) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        List<String> operatorIds = records.stream()
                .map(AgentTraceResponse::getOperator)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (operatorIds.isEmpty()) {
            return;
        }
        Map<String, String> nameMap = getUserNameMap(operatorIds);
        for (AgentTraceResponse r : records) {
            r.setOperatorName(nameMap.get(r.getOperator()));
        }
    }

    /**
     * 仅对本页去重后的有效执行 ID 批量查询一次。
     */
    private void fillUsageTotals(List<AgentTraceResponse> records, String orgId) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        List<String> runIds = records.stream()
                .map(AgentTraceResponse::getRunId)
                .filter(StringUtils::isNotBlank)
                .distinct()
                .toList();
        if (runIds.isEmpty()) {
            return;
        }
        Map<String, AgentTraceTokenTotal> tokenMap = extAgentTraceMapper.sumTokensByRunIds(runIds, orgId)
                .stream()
                .collect(Collectors.toMap(AgentTraceTokenTotal::getRunId, t -> t, (a, b) -> a));
        for (AgentTraceResponse r : records) {
            AgentTraceTokenTotal t = tokenMap.get(r.getRunId());
            if (t != null) {
                r.setTotalTokens(t.getTotalTokens());
                r.setCallCount(t.getCallCount());
                r.setFailureCount(t.getFailureCount());
                r.setTotalLatencyMs(t.getTotalLatencyMs());
            }
        }
    }
}
