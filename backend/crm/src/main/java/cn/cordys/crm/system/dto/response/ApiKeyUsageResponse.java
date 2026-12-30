package cn.cordys.crm.system.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

@Data
public class ApiKeyUsageResponse {
    @Schema(description = "统计开始日期（含）")
    private LocalDate startDate;
    @Schema(description = "统计结束日期（含）")
    private LocalDate endDate;
    private long totalCount;
    private long skillCount;
    private long mcpCount;
    private long apiCount;
    private int userCount;
    private List<ApiKeyUserUsage> users = List.of();
}
