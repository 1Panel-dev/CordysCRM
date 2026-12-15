package cn.cordys.crm.opportunity.mapper;

import cn.cordys.common.dto.BasePageRequest;
import cn.cordys.common.dto.BatchUpdateDbParam;
import cn.cordys.common.dto.ChartAnalysisDbRequest;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.dto.chart.ChartResult;
import cn.cordys.common.statistic.ListStatisticMapper;
import cn.cordys.common.statistic.StatisticSqlMapper;
import cn.cordys.crm.customer.dto.request.CustomerMergeRequest;
import cn.cordys.crm.home.dto.request.HomeStatisticSearchWrapperRequest;
import cn.cordys.crm.opportunity.domain.Opportunity;
import cn.cordys.crm.opportunity.dto.request.OpportunityAddRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityBatchTransferRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityPageRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunitySearchStatisticRequest;
import cn.cordys.crm.opportunity.dto.response.OpportunityDetailResponse;
import cn.cordys.crm.opportunity.dto.response.OpportunityListResponse;
import cn.cordys.crm.opportunity.dto.response.OpportunitySearchStatisticResponse;
import cn.cordys.crm.search.response.advanced.AdvancedOpportunityResponse;
import cn.cordys.crm.search.response.advanced.OpportunityRepeatResponse;
import cn.cordys.crm.search.response.global.GlobalOpportunityResponse;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtOpportunityMapper extends StatisticSqlMapper, ListStatisticMapper {

    default List<OpportunityListResponse> list(OpportunityPageRequest request, String orgId, String userId,
            DeptDataPermissionDTO deptDataPermission, boolean source) {
        return list(request, orgId, userId, deptDataPermission, source, null);
    }

    List<OpportunityListResponse> list(@Param("request") OpportunityPageRequest request, @Param("orgId") String orgId,
            @Param("userId") String userId, @Param("dataPermission") DeptDataPermissionDTO deptDataPermission,
            @Param("source") boolean source, @Param("selectedIds") List<String> selectedIds);

    OpportunitySearchStatisticResponse searchStatistic(@Param("request") OpportunitySearchStatisticRequest request,
            @Param("orgId") String orgId,
            @Param("userId") String userId, @Param("dataPermission") DeptDataPermissionDTO deptDataPermission);

    List<String> selectByProducts(@Param("request") OpportunityAddRequest request, @Param("orgId") String orgId,
            @Param("id") String id);

    void batchTransfer(@Param("request") OpportunityBatchTransferRequest request, @Param("userId") String userId,
            @Param("updateTime") long updateTime, @Param("stage") String stage);

    OpportunityDetailResponse getDetail(@Param("id") String id);

    List<OpportunityRepeatResponse> getRepeatList(@Param("customerId") String customerId);

    List<OptionDTO> getRepeatCountMap(@Param("customerIds") List<String> customerIds);

    int countByOwner(@Param("owner") String owner);

    List<OptionDTO> getOpportunityOptionsByIds(@Param("ids") List<String> ids);

    List<OptionDTO> getOpportunityOptions(@Param("keyword") String keyword, @Param("orgId") String orgId);

    List<OpportunityListResponse> getListByIds(@Param("ids") List<String> ids, @Param("userId") String userId,
            @Param("orgId") String orgId, @Param("dataPermission") DeptDataPermissionDTO deptDataPermission);

    Long selectOpportunityCount(@Param("request") HomeStatisticSearchWrapperRequest request,
            @Param("amount") boolean amount);

    List<AdvancedOpportunityResponse> advancedSearchList(@Param("request") OpportunityPageRequest request,
            @Param("orgId") String orgId);

    List<GlobalOpportunityResponse> globalSearchList(@Param("request") BasePageRequest request,
            @Param("orgId") String orgId);

    long globalSearchListCount(@Param("request") BasePageRequest request, @Param("orgId") String orgId);

    /**
     * 全量更新商机
     *
     * @param opportunity 商机
     */
    void updateIncludeNullById(@Param("opportunity") Opportunity opportunity);

    /**
     * 审批驳回/撤回时回退阶段
     *
     * @param id            商机ID
     * @param stage         回退到的阶段
     * @param lastStage     回退后的上一阶段(即当前阶段)
     * @param actualEndTime 结束时间, 回退到非结束阶段时为 null
     * @param failureReason 失败原因, 回退到非结束阶段时为 null
     * @param userId        用户ID
     * @param updateTime    更新时间
     */
    void revertStageByApproval(@Param("id") String id, @Param("stage") String stage,
            @Param("lastStage") String lastStage,
            @Param("actualEndTime") Long actualEndTime, @Param("failureReason") String failureReason,
            @Param("userId") String userId, @Param("updateTime") long updateTime);

    void batchUpdate(@Param("request") BatchUpdateDbParam request);

    void moveUpOpportunity(@Param("start") Long start, @Param("end") Long end, @Param("stage") String stage);

    void moveDownOpportunity(@Param("start") Long start, @Param("end") Long end, @Param("stage") String stage);

    Long selectNextPos(@Param("orgId") String orgId, @Param("stage") String stage);

    void transfer(@Param("owner") String owner, @Param("userId") String userId, @Param("id") String id,
            @Param("updateTime") long updateTime);

    void moveDownStageOpportunity(@Param("end") Long end, @Param("stage") String stage, @Param("pos") Long pos);

    void moveUpStageOpportunity(@Param("end") Long end, @Param("stage") String stage, @Param("pos") Long pos);

    int countByStage(@Param("stageId") String stageId);

    /**
     * 批量合并客户商机
     *
     * @param request 请求参数
     * @param userId  用户ID
     * @param orgId   组织ID
     */
    void batchMerge(@Param("request") CustomerMergeRequest request, @Param("userId") String userId,
            @Param("orgId") String orgId);

    /**
     * 获取待合并的客户商机列表
     *
     * @param request 请求参数
     * @param orgId   组织ID
     * @return 客户商机列表
     */
    List<Opportunity> getMergeOpportunityList(@Param("request") CustomerMergeRequest request,
            @Param("orgId") String orgId);

    List<ChartResult> chart(@Param("request") ChartAnalysisDbRequest request, @Param("userId") String userId,
            @Param("orgId") String orgId,
            @Param("dataPermission") DeptDataPermissionDTO dataPermission);

    void updateOpportunity(@Param("opportunity") Opportunity opportunity);
}
