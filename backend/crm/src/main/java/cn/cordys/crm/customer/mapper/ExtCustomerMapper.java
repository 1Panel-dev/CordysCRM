package cn.cordys.crm.customer.mapper;

import cn.cordys.common.dto.BasePageRequest;
import cn.cordys.common.dto.BatchUpdateDbParam;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.dto.chart.ChartResult;
import cn.cordys.common.statistic.ListStatisticMapper;
import cn.cordys.common.statistic.StatisticSqlMapper;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.dto.request.CustomerBatchTransferRequest;
import cn.cordys.crm.customer.dto.request.CustomerChartAnalysisDbRequest;
import cn.cordys.crm.customer.dto.request.CustomerPageRequest;
import cn.cordys.crm.customer.dto.response.CustomerListResponse;
import cn.cordys.crm.home.dto.request.HomeStatisticSearchWrapperRequest;
import cn.cordys.crm.search.response.advanced.AdvancedCustomerPoolResponse;
import cn.cordys.crm.search.response.advanced.AdvancedCustomerResponse;
import cn.cordys.crm.search.response.global.GlobalCustomerPoolResponse;
import cn.cordys.crm.search.response.global.GlobalCustomerResponse;
import cn.cordys.crm.system.dto.FilterConditionDTO;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * @author jianxing
 */
public interface ExtCustomerMapper extends StatisticSqlMapper, ListStatisticMapper {

    List<CustomerListResponse> list(@Param("request") CustomerPageRequest request, @Param("orgId") String orgId,
            @Param("userId") String userId, @Param("dataPermission") DeptDataPermissionDTO deptDataPermission);

    List<CustomerListResponse> sourceList(@Param("request") CustomerPageRequest request, @Param("orgId") String orgId,
            @Param("userId") String userId, @Param("dataPermission") DeptDataPermissionDTO deptDataPermission,
            @Param("excludeReadOnlyCollaboration") boolean excludeReadOnlyCollaboration);

    List<OptionDTO> selectOptionByIds(@Param("ids") List<String> ids);

    void batchTransfer(@Param("request") CustomerBatchTransferRequest request, @Param("userId") String userId);

    /**
     * 审批驳回/撤回时回退转移重置的领取时间
     * <p>
     * 负责人由编辑回退还原, 此处只还原转移改写的领取时间。
     *
     * @param id             客户ID
     * @param collectionTime 转移前的领取时间
     */
    void revertTransferByApproval(@Param("id") String id, @Param("collectionTime") Long collectionTime);

    List<AdvancedCustomerResponse> checkRepeatCustomer(@Param("request") CustomerPageRequest request,
            @Param("orgId") String orgId,
            @Param("userId") String userId);

    int countByOwner(@Param("owner") String owner);

    /**
     * 移入公海
     *
     * @param customer 客户
     */
    void moveToPool(@Param("customer") Customer customer);

    List<OptionDTO> getCustomerOptions(@Param("keyword") String keyword, @Param("orgId") String orgId);

    List<OptionDTO> getCustomerOptionsByIds(@Param("ids") List<String> ids);

    boolean hasRefOpportunity(@Param("ids") List<String> ids);

    boolean hasRefContact(@Param("ids") List<String> ids);

    /**
     * 查询负责人过滤条件下的客户数量
     *
     * @param ownerId 负责人ID
     * @param filters 过滤条件集合
     * @return 客户数量
     */
    long filterOwnerCount(@Param("ownerId") String ownerId, @Param("filters") List<FilterConditionDTO> filters);

    List<CustomerListResponse> getListByIds(@Param("ids") List<String> ids, @Param("orgId") String orgId,
            @Param("userId") String userId, @Param("pool") boolean pool,
            @Param("collaborationView") boolean collaborationView);

    Long selectCustomerCount(@Param("request") HomeStatisticSearchWrapperRequest request,
            @Param("unfollowed") boolean unfollowed);

    List<AdvancedCustomerPoolResponse> customerPoolList(@Param("request") BasePageRequest request,
            @Param("orgId") String orgId);

    List<GlobalCustomerPoolResponse> globalPoolSearchList(@Param("request") BasePageRequest request,
            @Param("orgId") String orgId);

    long globalPoolSearchListCount(@Param("request") BasePageRequest request, @Param("orgId") String orgId);

    List<GlobalCustomerResponse> globalSearchList(@Param("request") BasePageRequest request,
            @Param("orgId") String orgId);

    long globalSearchListCount(@Param("request") BasePageRequest request, @Param("orgId") String orgId);

    /**
     * 按原组织和公海归属领取或分配客户
     *
     * @param customer 客户
     * @param poolId   更新前的公海ID
     */
    int updateIncludeNullById(@Param("customer") Customer customer, @Param("poolId") String poolId);

    void batchUpdate(@Param("request") BatchUpdateDbParam request);

    List<OptionDTO> getCustomerPoolId(@Param("ids") List<String> ids);

    List<ChartResult> chart(@Param("request") CustomerChartAnalysisDbRequest request, @Param("userId") String userId,
            @Param("orgId") String orgId,
            @Param("dataPermission") DeptDataPermissionDTO dataPermission);

    void updateCustomer(@Param("customer") Customer customer);

    int freeze(@Param("id") String id, @Param("orgId") String orgId, @Param("reason") String reason,
            @Param("unfreezeTime") Long unfreezeTime);

    int unfreeze(@Param("id") String id, @Param("orgId") String orgId, @Param("now") long now,
            @Param("expiredOnly") boolean expiredOnly);

    List<Customer> selectExpiredFrozen(@Param("now") long now);
}
