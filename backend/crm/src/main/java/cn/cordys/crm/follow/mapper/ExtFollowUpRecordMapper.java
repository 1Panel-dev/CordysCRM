package cn.cordys.crm.follow.mapper;

import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.statistic.ListStatisticMapper;
import cn.cordys.common.statistic.StatisticSqlMapper;
import cn.cordys.crm.customer.dto.request.CustomerMergeRequest;
import cn.cordys.crm.follow.domain.FollowUpRecord;
import cn.cordys.crm.follow.dto.request.FollowUpRecordPageRequest;
import cn.cordys.crm.follow.dto.request.RecordHomePageRequest;
import cn.cordys.crm.follow.dto.response.FollowUpRecordListResponse;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtFollowUpRecordMapper extends StatisticSqlMapper, ListStatisticMapper {

    void clearFollowTime(@Param("id") String id);

    void restoreCustomerIfLatest(@Param("old") FollowUpRecord old);

    void restoreOpportunityIfLatest(@Param("old") FollowUpRecord old);

    void restoreLeadIfLatest(@Param("old") FollowUpRecord old);

    int updateCommentCount(@Param("id") String id, @Param("orgId") String orgId,
            @Param("commentCount") long commentCount);

    List<FollowUpRecordListResponse> selectPoolList(@Param("request") FollowUpRecordPageRequest request,
            @Param("userId") String userId, @Param("orgId") String orgId, @Param("resourceType") String resourceType,
            @Param("type") String type);

    List<FollowUpRecordListResponse> selectList(@Param("request") FollowUpRecordPageRequest request,
            @Param("userId") String userId, @Param("orgId") String orgId,
            @Param("resourceType") String resourceType, @Param("type") String type);

    /**
     * 记录的汇总查询
     *
     * @param request                请求参数
     * @param userId                 用户ID
     * @param orgId                  组织ID
     * @param dataPermission 跟进记录数据权限
     * @return 记录列表
     */
    List<FollowUpRecordListResponse> selectTotalList(@Param("request") RecordHomePageRequest request,
            @Param("userId") String userId, @Param("orgId") String orgId,
            @Param("dataPermission") DeptDataPermissionDTO dataPermission);

    /**
     * 统计查询通过该映射的 BoundSql 限定可见范围，沿用跟进列表的数据权限，不做列表排序。
     */
    List<String> selectVisibleIds(@Param("request") RecordHomePageRequest request,
            @Param("userId") String userId, @Param("orgId") String orgId,
            @Param("dataPermission") DeptDataPermissionDTO dataPermission);

    FollowUpRecord selectRecord(@Param("customerId") String customerId, @Param("opportunityId") String opportunityId,
            @Param("leadId") String leadId, @Param("orgId") String orgId, @Param("type") String type);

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
     * 获取待合并的记录列表
     *
     * @param request 请求参数
     * @param orgId   组织ID
     * @return 记录列表
     */
    List<FollowUpRecord> getMergeRecordList(@Param("request") CustomerMergeRequest request,
            @Param("orgId") String orgId);

}
