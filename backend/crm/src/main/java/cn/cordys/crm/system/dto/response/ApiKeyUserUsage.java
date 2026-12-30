package cn.cordys.crm.system.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
public class ApiKeyUserUsage {
    @Schema(description = "用户ID")
    private String userId;
    @Schema(description = "用户姓名，未匹配用户时保留用户ID")
    private String userName;
    private long skillCount;
    private long mcpCount;
    private long apiCount;
    private long totalCount;
}
