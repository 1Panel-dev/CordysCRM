package cn.cordys.crm.agent.mapper;

import cn.cordys.crm.agent.domain.AgentTerm;
import cn.cordys.crm.agent.dto.AgentTermQueryRequest;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtAgentTermMapper {

    List<AgentTerm> list(@Param("request") AgentTermQueryRequest request, @Param("orgId") String orgId);

    int updateEnabled(@Param("id") String id, @Param("orgId") String orgId, @Param("enable") boolean enable,
            @Param("userId") String userId, @Param("updateTime") long updateTime);
}
