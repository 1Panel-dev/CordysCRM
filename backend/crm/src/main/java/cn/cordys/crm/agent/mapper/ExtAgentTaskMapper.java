package cn.cordys.crm.agent.mapper;

import cn.cordys.crm.agent.domain.AgentTask;
import cn.cordys.crm.agent.dto.AgentTaskQueryRequest;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtAgentTaskMapper {

    List<AgentTask> list(@Param("request") AgentTaskQueryRequest request, @Param("orgId") String orgId);

    int updateEnabled(@Param("id") String id, @Param("orgId") String orgId, @Param("enable") boolean enable,
            @Param("userId") String userId, @Param("updateTime") long updateTime);
}
