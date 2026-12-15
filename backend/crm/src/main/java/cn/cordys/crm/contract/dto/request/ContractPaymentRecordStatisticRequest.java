package cn.cordys.crm.contract.dto.request;

import cn.cordys.common.statistic.ListStatisticRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
public class ContractPaymentRecordStatisticRequest extends ListStatisticRequest {

    @Schema(description = "合同id")
    private String contractId;

    @Schema(description = "客户ID")
    private String customerId;
}
