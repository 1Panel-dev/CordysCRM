package cn.cordys.crm.lead.mapper;

import cn.cordys.crm.lead.dto.request.LeadBatchTransferRequest;
import org.apache.ibatis.annotations.Param;

/**
 * @author jianxing
 */
public interface ExtLeadOwnerMapper {

    void batchAdd(@Param("request") LeadBatchTransferRequest transferRequest, @Param("userId") String userId);

    /**
     * 删除转移写入的负责人变更记录
     * <p>
     * 只匹配同时满足转移前负责人与领取时间的最新一条, 避免误删同一负责人历史上更早的记录。
     *
     * @param leadId         线索ID
     * @param owner          转移前的负责人
     * @param collectionTime 转移前的领取时间
     */
    void deleteTransferHistory(@Param("leadId") String leadId, @Param("owner") String owner,
            @Param("collectionTime") Long collectionTime);
}
