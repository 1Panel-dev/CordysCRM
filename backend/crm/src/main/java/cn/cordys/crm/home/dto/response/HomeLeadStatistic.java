package cn.cordys.crm.home.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author jianxing
 */
@Data
@Schema(name = "HomeClueStatistic")
public class HomeLeadStatistic {
    @Schema(description = "本年度新增线索")
    private HomeStatisticSearchResponse<Long> thisYearClue;
    @Schema(description = "本月新增线索")
    private HomeStatisticSearchResponse<Long> thisMonthClue;
    @Schema(description = "本周新增线索")
    private HomeStatisticSearchResponse<Long> thisWeekClue;
    @Schema(description = "本日新增线索")
    private HomeStatisticSearchResponse<Long> todayClue;
}
