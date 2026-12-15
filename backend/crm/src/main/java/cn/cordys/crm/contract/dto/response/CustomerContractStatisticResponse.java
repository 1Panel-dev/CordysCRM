package cn.cordys.crm.contract.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Map;

@Data
public class CustomerContractStatisticResponse {
    @Schema(description = "合同总金额")
    private BigDecimal totalAmount;

    @Schema(description = "按请求字段 ID 和统计方式返回的汇总值")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Map<String, Map<String, BigDecimal>> aggregateValues;
}
