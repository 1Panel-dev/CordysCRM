package cn.cordys.crm.follow.mapper;

import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.statistic.ListStatisticMapper;
import cn.cordys.common.statistic.StatisticSqlMapper;
import cn.cordys.crm.customer.dto.request.CustomerMergeRequest;
import cn.cordys.crm.follow.domain.FollowUpPlan;
import cn.cordys.crm.follow.dto.request.FollowUpPlanPageRequest;
import cn.cordys.crm.follow.dto.request.PlanHomePageRequest;
import cn.cordys.crm.follow.dto.response.FollowUpPlanListResponse;
import cn.cordys.crm.home.dto.request.HomeStatisticSearchWrapperRequest;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtFollowUpPlanMapper extends StatisticSqlMapper, ListStatisticMapper {

    void clearEstimatedTime(@Param("id") String id);

    int updateCommentCount(@Param("id") String id, @Param("orgId") String orgId,
            @Param("commentCount") long commentCount);

    int updateStatusIfNotConverted(@Param("id") String id, @Param("orgId") String orgId,
            @Param("userId") String userId, @Param("status") String status, @Param("updateTime") long updateTime);

    int markConverted(@Param("id") String id, @Param("orgId") String orgId, @Param("userId") String userId,
            @Param("previousUpdateTime") Long previousUpdateTime, @Param("updateTime") long updateTime);

    List<FollowUpPlanListResponse> selectList(@Param("request") FollowUpPlanPageRequest request,
            @Param("userId") String userId, @Param("orgId") String orgId,
            @Param("resourceType") String resourceType, @Param("type") String type,
            @Param("resourceTypeList") List<String> resourceTypeList);

    /**
     * 计划的汇总查询
     *
     * @param request                请求参数
     * @param userId                 用户ID
     * @param orgId                  组织ID
     * @param dataPermission 跟进计划数据权限
     * @return 记录列表
     */
    List<FollowUpPlanListResponse> selectTotalList(@Param("request") PlanHomePageRequest request,
            @Param("userId") String userId, @Param("orgId") String orgId,
            @Param("dataPermission") DeptDataPermissionDTO dataPermission);

    List<FollowUpPlan> selectPlanByTimestamp(@Param("timestamp") long timestamp);

    Long getNewFollowUpPlan(@Param("request") HomeStatisticSearchWrapperRequest request);

    /**
     * 批量合并客户(商机)记录
     *
     * @param request 请求参数
     * @param userId  用户ID
     * @param orgId   组织ID
     */
    void batchMerge(@Param("request") CustomerMergeRequest request, @Param("userId") String userId,
            @Param("orgId") String orgId);

    /**
     * 获取待合并的计划列表
     *
     * @param request 请求参数
     * @param orgId   组织ID
     * @return 计划列表
     */
    List<FollowUpPlan> getMergePlanList(@Param("request") CustomerMergeRequest request, @Param("orgId") String orgId);
}
