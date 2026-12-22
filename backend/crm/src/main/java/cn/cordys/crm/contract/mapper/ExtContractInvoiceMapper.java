package cn.cordys.crm.contract.mapper;

import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.statistic.ListStatisticMapper;
import cn.cordys.common.statistic.StatisticSqlMapper;
import cn.cordys.crm.contract.domain.ContractInvoice;
import cn.cordys.crm.contract.dto.request.ContractInvoicePageRequest;
import cn.cordys.crm.contract.dto.response.ContractInvoiceListResponse;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtContractInvoiceMapper extends StatisticSqlMapper, ListStatisticMapper {

    default List<ContractInvoiceListResponse> list(ContractInvoicePageRequest request, String orgId, String userId,
            DeptDataPermissionDTO deptDataPermission) {
        return list(request, orgId, userId, deptDataPermission, null);
    }

    List<ContractInvoiceListResponse> list(@Param("request") ContractInvoicePageRequest request,
            @Param("orgId") String orgId,
            @Param("userId") String userId, @Param("dataPermission") DeptDataPermissionDTO deptDataPermission,
            @Param("selectedIds") List<String> selectedIds);

    List<ContractInvoiceListResponse> getListByIds(@Param("ids") List<String> ids, @Param("userId") String userId,
            @Param("orgId") String orgId, @Param("dataPermission") DeptDataPermissionDTO deptDataPermission);

    List<String> selectByStatusAndIds(@Param("ids") List<String> ids, @Param("approvalStatus") String approvalStatus);

    void updateStatus(@Param("id") String id, @Param("approvalStatus") String approvalStatus,
            @Param("userId") String userId, @Param("updateTime") long updateTime);

    Boolean hasContractInvoice(@Param("contractId") String contractId);

    void updateOldApprovalStatusNone();

    void updateInvoice(@Param("contractInvoice") ContractInvoice contractInvoice);
}
