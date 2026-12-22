package cn.cordys.crm.contract.mapper;

import cn.cordys.common.dto.BatchUpdateDbParam;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.statistic.ListStatisticMapper;
import cn.cordys.common.statistic.StatisticSqlMapper;
import cn.cordys.crm.contract.domain.ContractPaymentRecord;
import cn.cordys.crm.contract.dto.request.ContractPaymentRecordPageRequest;
import cn.cordys.crm.contract.dto.request.ContractPaymentRecordStatisticRequest;
import cn.cordys.crm.contract.dto.response.ContractPaymentRecordResponse;
import cn.cordys.crm.contract.dto.response.ContractPaymentRecordStatisticResponse;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * @author song-cc-rock
 */
public interface ExtContractPaymentRecordMapper extends StatisticSqlMapper, ListStatisticMapper {

    void clearRecordEndTime(@Param("id") String id);

    /**
     * 合同回款记录列表
     *
     * @param request            请求参数
     * @param currentUser        当前用户
     * @param currentOrg         当前组织
     * @param deptDataPermission 数据权限
     * @return 回款记录列表
     */
    default List<ContractPaymentRecordResponse> list(ContractPaymentRecordPageRequest request, String currentUser,
            String currentOrg, DeptDataPermissionDTO deptDataPermission) {
        return list(request, currentUser, currentOrg, deptDataPermission, null);
    }

    List<ContractPaymentRecordResponse> list(@Param("request") ContractPaymentRecordPageRequest request,
            @Param("currentUser") String currentUser,
            @Param("currentOrg") String currentOrg, @Param("dataPermission") DeptDataPermissionDTO deptDataPermission,
            @Param("selectedIds") List<String> selectedIds);

    /**
     * 通过ID集合获取回款记录
     *
     * @param ids                ID集合
     * @param currentUser        当前用户
     * @param currentOrg         当前组织
     * @param deptDataPermission 数据权限
     * @return 回款记录列表
     */
    List<ContractPaymentRecordResponse> getListByIds(@Param("ids") List<String> ids,
            @Param("currentUser") String currentUser,
            @Param("currentOrg") String currentOrg, @Param("dataPermission") DeptDataPermissionDTO deptDataPermission);

    boolean hasContractPaymentRecord(@Param("contractId") String contractId);

    ContractPaymentRecordStatisticResponse searchStatistic(
            @Param("request") ContractPaymentRecordStatisticRequest request, @Param("orgId") String orgId,
            @Param("userId") String userId, @Param("dataPermission") DeptDataPermissionDTO dataPermission);

    void updateRecord(@Param("contractPaymentRecord") ContractPaymentRecord contractPaymentRecord);

    void batchUpdate(@Param("request") BatchUpdateDbParam request);
}
