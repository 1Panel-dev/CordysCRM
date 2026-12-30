package cn.cordys.crm.agent.mapper;

import cn.cordys.crm.agent.dto.AgentActionApproveQueryRequest;
import cn.cordys.crm.agent.dto.AgentActionApproveResponse;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtAgentActionApproveMapper {

    List<AgentActionApproveResponse> list(@Param("request") AgentActionApproveQueryRequest request,
            @Param("orgId") String orgId, @Param("userId") String userId, @Param("status") String status);
}
