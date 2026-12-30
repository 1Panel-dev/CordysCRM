package cn.cordys.crm.agent.mapper;

import cn.cordys.crm.agent.dto.AgentActionSuggestionQueryRequest;
import cn.cordys.crm.agent.dto.AgentActionSuggestionResponse;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtAgentActionSuggestionMapper {

    List<AgentActionSuggestionResponse> list(@Param("request") AgentActionSuggestionQueryRequest request,
            @Param("orgId") String orgId, @Param("currentUser") String currentUser, @Param("status") String status);
}
