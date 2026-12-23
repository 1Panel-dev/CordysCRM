package cn.cordys.crm.lead.mapper;

import cn.cordys.crm.lead.domain.LeadCapacity;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtLeadCapacityMapper {

    /**
     * 获取容量
     *
     * @param scopeIds       范围ID集合
     * @param organizationId 组织ID
     * @return 容量
     */
    Integer getCapacityByScopeIds(@Param("ids") List<String> scopeIds, @Param("orgId") String organizationId);

    /**
     * 更新容量
     *
     * @param capacity 容量
     */
    void updateCapacity(@Param("capacity") LeadCapacity capacity);
}
