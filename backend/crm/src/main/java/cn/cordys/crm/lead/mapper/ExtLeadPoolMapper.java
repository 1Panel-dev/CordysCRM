package cn.cordys.crm.lead.mapper;

import cn.cordys.common.dto.BasePageRequest;
import cn.cordys.common.statistic.ListStatisticMapper;
import cn.cordys.crm.lead.domain.LeadPool;
import cn.cordys.crm.lead.domain.LeadPoolPickRule;
import cn.cordys.crm.lead.domain.LeadPoolRecycleRule;
import cn.cordys.crm.lead.dto.LeadPoolDTO;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtLeadPoolMapper extends ListStatisticMapper {

    /**
     * 查询线索池列表
     *
     * @param request 请求参数
     * @param orgId   组织ID
     * @return 线索池列表
     */
    List<LeadPoolDTO> list(@Param("request") BasePageRequest request, @Param("orgId") String orgId);

    /**
     * 更新线索池领取规则
     *
     * @param rule 领取规则
     */
    void updatePickRule(@Param("rule") LeadPoolPickRule rule);

    /**
     * 更新线索池回收规则
     *
     * @param rule 回收规则
     */
    void updateRecycleRule(@Param("rule") LeadPoolRecycleRule rule);

    /**
     * 获取公海池集合
     *
     * @param orgId 组织ID
     * @return 公海池集合
     */
    List<LeadPool> getAllPool(@Param("orgId") String orgId);
}
