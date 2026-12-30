package cn.cordys.crm.agent.mapper;

import cn.cordys.crm.agent.domain.AgentTrace;
import cn.cordys.crm.agent.domain.AgentTraceEvent;
import cn.cordys.crm.agent.dto.AgentTraceEventResponse;
import cn.cordys.crm.agent.dto.AgentTraceModelUsage;
import cn.cordys.crm.agent.dto.AgentTraceQueryRequest;
import cn.cordys.crm.agent.dto.AgentTraceResponse;
import cn.cordys.crm.agent.dto.AgentTraceTokenTotal;
import lombok.Data;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtAgentTraceMapper {

    TraceStorage traceStorage();

    int insertTrace(@Param("trace") AgentTrace trace,
            @Param("prompt") byte[] prompt,
            @Param("legacySchema") boolean legacySchema);

    int insertTraceEvent(@Param("event") AgentTraceEvent event,
            @Param("legacySchema") boolean legacySchema);

    List<AgentTraceResponse> page(@Param("request") AgentTraceQueryRequest request,
            @Param("orgId") String orgId);

    /**
     * 按组织和日志 ID 查询详情，兼容旧版将原始输入保存在主表的结构。
     */
    AgentTraceEventResponse selectTraceDetail(@Param("id") String id,
            @Param("orgId") String orgId,
            @Param("legacySchema") boolean legacySchema);

    /**
     * 批量汇总一页执行日志的模型用量，调用方须传入非空的执行 ID 列表。
     */
    List<AgentTraceTokenTotal> sumTokensByRunIds(@Param("runIds") List<String> runIds,
            @Param("orgId") String orgId);

    /**
     * 查询指定组织内一次执行的模型用量，同一模型的多条用量记录合为一项。
     */
    List<AgentTraceModelUsage> sumUsageByModel(@Param("runId") String runId, @Param("orgId") String orgId);

    /**
     * 兼容主表 VARCHAR/TEXT 和详情表 BLOB 两种布局，字符与字节上限分别处理。
     */
    @Data
    class TraceStorage {
        private int legacyPromptLimit;
        private boolean legacyPromptBinary;
        private int promptBytes;
        private int traceBytes;
    }
}
