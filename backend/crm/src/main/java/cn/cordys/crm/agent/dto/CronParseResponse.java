package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "Cron 解析响应")
public class CronParseResponse {

    @Schema(description = "解析后的 Cron 表达式")
    private String cron;

    @Schema(description = "对 cron 表达式的自然语言解释")
    private String explanation;

    @Schema(description = "下次执行的预计时间点列表")
    private List<String> nextRuns;

    @Schema(description = "时区")
    private String timezone;

    @Schema(description = "解析警告")
    private List<String> warnings;
}
