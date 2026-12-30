package cn.cordys.crm.agent.mapper;

import cn.cordys.crm.agent.dto.AgentTaskExecuteLogQueryRequest;
import cn.cordys.crm.agent.dto.AgentTaskExecuteLogResponse;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtAgentTaskExecuteLogMapper {

    List<AgentTaskExecuteLogResponse> page(@Param("request") AgentTaskExecuteLogQueryRequest request,
            @Param("orgId") String orgId);

    int finishRunning(@Param("runId") String runId, @Param("orgId") String orgId,
            @Param("status") String status, @Param("result") String result);

    int stopRunning(@Param("id") String id, @Param("orgId") String orgId);
}
