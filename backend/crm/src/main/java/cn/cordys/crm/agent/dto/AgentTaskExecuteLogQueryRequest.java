package cn.cordys.crm.agent.dto;

import cn.cordys.common.dto.BasePageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "Agent任务执行记录查询参数")
public class AgentTaskExecuteLogQueryRequest extends BasePageRequest {
}
