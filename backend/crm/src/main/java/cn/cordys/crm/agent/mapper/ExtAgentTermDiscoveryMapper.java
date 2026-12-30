package cn.cordys.crm.agent.mapper;

import cn.cordys.crm.agent.domain.AgentTermDiscovery;
import cn.cordys.crm.agent.dto.AgentTermDiscoveryQueryRequest;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtAgentTermDiscoveryMapper {

    List<AgentTermDiscovery> list(@Param("request") AgentTermDiscoveryQueryRequest request,
            @Param("orgId") String orgId);

    String lockFreeTerm(@Param("id") String id, @Param("orgId") String orgId);

    int delete(@Param("id") String id, @Param("orgId") String orgId);
}
