package cn.cordys.crm.home.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * @author jianxing
 */
@Data
public class HomeOpportunityStatistic {
    @Schema(description = "本年度商机")
    private HomeStatisticSearchResponse<Long> thisYearOpportunity;
    @Schema(description = "本月商机")
    private HomeStatisticSearchResponse<Long> thisMonthOpportunity;
    @Schema(description = "本周商机")
    private HomeStatisticSearchResponse<Long> thisWeekOpportunity;
    @Schema(description = "本日商机")
    private HomeStatisticSearchResponse<Long> todayOpportunity;

    @Schema(description = "本年度商机总额")
    private HomeStatisticSearchResponse<BigDecimal> thisYearOpportunityAmount;
    @Schema(description = "本月商机总额")
    private HomeStatisticSearchResponse<BigDecimal> thisMonthOpportunityAmount;
    @Schema(description = "本周商机总额")
    private HomeStatisticSearchResponse<BigDecimal> thisWeekOpportunityAmount;
    @Schema(description = "本日商机总额")
    private HomeStatisticSearchResponse<BigDecimal> todayOpportunityAmount;
}
