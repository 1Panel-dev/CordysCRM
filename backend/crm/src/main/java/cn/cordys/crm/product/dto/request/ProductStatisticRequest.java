package cn.cordys.crm.product.dto.request;

import cn.cordys.common.statistic.ListStatisticRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class ProductStatisticRequest extends ListStatisticRequest {

    @Schema(description = "状态：1-上架，2-下架")
    private String status;
}
