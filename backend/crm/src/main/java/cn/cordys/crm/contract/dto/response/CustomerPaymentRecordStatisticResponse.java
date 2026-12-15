package cn.cordys.crm.contract.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Map;

/**
 * @author song-cc-rock
 */
@Data
public class CustomerPaymentRecordStatisticResponse {

    @Schema(description = "应回款")
    private BigDecimal totalAmount;
    @Schema(description = "已回款")
    private BigDecimal receivedAmount;
    @Schema(description = "待回款")
    private BigDecimal pendingAmount;

    @Schema(description = "按请求字段 ID 和统计方式返回的汇总值")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Map<String, Map<String, BigDecimal>> aggregateValues;
}
