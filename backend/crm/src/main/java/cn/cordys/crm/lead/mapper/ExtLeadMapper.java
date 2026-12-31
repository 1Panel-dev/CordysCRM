package cn.cordys.crm.lead.mapper;

import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.dto.BasePageRequest;
import cn.cordys.common.dto.BatchUpdateDbParam;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.dto.chart.ChartResult;
import cn.cordys.common.statistic.ListStatisticMapper;
import cn.cordys.common.statistic.StatisticSqlMapper;
import cn.cordys.crm.customer.dto.request.LeadChartAnalysisDbRequest;
import cn.cordys.crm.home.dto.request.HomeStatisticSearchWrapperRequest;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.dto.request.LeadBatchTransferRequest;
import cn.cordys.crm.lead.dto.request.LeadPageRequest;
import cn.cordys.crm.lead.dto.response.LeadListResponse;
import cn.cordys.crm.search.response.advanced.AdvancedLeadPoolResponse;
import cn.cordys.crm.search.response.advanced.AdvancedLeadResponse;
import cn.cordys.crm.search.response.global.GlobalLeadPoolResponse;
import cn.cordys.crm.search.response.global.GlobalLeadResponse;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * @author jianxing
 */
public interface ExtLeadMapper extends StatisticSqlMapper, ListStatisticMapper {

    List<LeadListResponse> list(@Param("request") LeadPageRequest request, @Param("orgId") String orgId,
            @Param("userId") String userId, @Param("dataPermission") DeptDataPermissionDTO deptDataPermission,
            @Param("source") boolean source);

    List<OptionDTO> selectOptionByIds(@Param("ids") List<String> ids);

    void batchTransfer(@Param("request") LeadBatchTransferRequest request);

    int countByOwner(@Param("owner") String owner);

    /**
     * 移入线索池
     *
     * @param lead 线索池
     */
    void moveToPool(@Param("lead") Lead lead);

    /**
     * 获取线索重复数据数量
     *
     * @param customerNames 客户名称列表
     * @return 重复数据数量
     */
    List<OptionDTO> getRepeatCountMap(@Param("customerNames") List<String> customerNames);

    /**
     * 获取重复线索列表
     *
     * @param customerName 客户名称
     * @return 重复线索列表
     */
    List<AdvancedLeadResponse> getRepeatLeadList(@Param("customerName") String customerName,
            @Param("orgId") String orgId);

    /**
     * 查询用户负责的线索条数
     *
     * @param ownerId 负责用户ID
     * @return 数量
     */
    long getOwnerCount(@Param("ownerId") String ownerId);

    List<LeadListResponse> getListByIds(@Param("ids") List<String> ids, @Param("orgId") String orgId,
            @Param("pool") boolean pool, @Param("poolIds") String[] poolIds);

    Long selectLeadCount(@Param("request") HomeStatisticSearchWrapperRequest request,
            @Param("unfollowed") boolean unfollowed);

    List<AdvancedLeadPoolResponse> leadPoolList(@Param("request") BasePageRequest request,
            @Param("orgId") String orgId);

    List<GlobalLeadResponse> globalSearchList(@Param("request") BasePageRequest request, @Param("orgId") String orgId);

    long globalSearchListCount(@Param("request") BasePageRequest request, @Param("orgId") String orgId);

    List<GlobalLeadPoolResponse> globalPoolSearchList(@Param("request") BasePageRequest request,
            @Param("orgId") String orgId);

    long globalPoolSearchListCount(@Param("request") BasePageRequest request, @Param("orgId") String orgId);

    /**
     * 按原组织和公海归属领取或分配线索
     *
     * @param lead   线索
     * @param poolId 更新前的公海ID
     */
    int updateIncludeNullById(@Param("lead") Lead lead, @Param("poolId") String poolId);

    /**
     * 检查字段值是否唯一
     *
     * @param field             字段值
     * @param excludeResourceId 原地更新时需排除的线索 ID
     * @return 是否存在重复值
     */
    boolean checkFieldValueRepeat(@Param("field") BaseModuleFieldValue field,
            @Param("excludeResourceId") String excludeResourceId);

    void batchUpdate(@Param("request") BatchUpdateDbParam request);

    List<ChartResult> chart(@Param("request") LeadChartAnalysisDbRequest request, @Param("userId") String userId,
            @Param("orgId") String orgId,
            @Param("dataPermission") DeptDataPermissionDTO dataPermission);

    /**
     * 更新线索
     */
    void updateLead(@Param("lead") Lead lead);

    /**
     * 仅在线索尚未转化时写入转化关系, 用于兜底并发重复转化
     *
     * @param id             线索ID
     * @param orgId          组织ID
     * @param transitionType 转化类型
     * @param transitionId   转化后的资源ID
     * @param updateUser     更新人
     * @param updateTime     更新时间
     * @return 更新行数, 0 表示线索已被其他请求转化
     */
    int updateTransitionIfAbsent(@Param("id") String id, @Param("orgId") String orgId,
            @Param("transitionType") String transitionType, @Param("transitionId") String transitionId,
            @Param("updateUser") String updateUser, @Param("updateTime") Long updateTime);

    int freeze(@Param("id") String id, @Param("orgId") String orgId, @Param("reason") String reason,
            @Param("unfreezeTime") Long unfreezeTime);

    int unfreeze(@Param("id") String id, @Param("orgId") String orgId, @Param("now") long now,
            @Param("expiredOnly") boolean expiredOnly);

    List<Lead> selectExpiredFrozen(@Param("now") long now);

}
