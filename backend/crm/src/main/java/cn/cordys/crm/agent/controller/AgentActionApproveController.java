package cn.cordys.crm.agent.controller;

import cn.cordys.common.pager.Pager;
import cn.cordys.common.response.handler.ResultHolder;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.dto.AgentActionApproveQueryRequest;
import cn.cordys.crm.agent.dto.AgentActionApproveRequest;
import cn.cordys.crm.agent.dto.AgentActionApproveResponse;
import cn.cordys.crm.agent.dto.AgentToolResult;
import cn.cordys.crm.agent.task.service.AgentActionApproveService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.extensions.Extension;
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/agent-action-approve")
@Tag(name = "Agent 行动审核")
@RequiredArgsConstructor
public class AgentActionApproveController {

    private final AgentActionApproveService agentActionApproveService;

    @PostMapping("/page")
    @Operation(operationId = "agentPageActionApprovals", summary = "分页查询 Agent 行动审核记录")
    public Pager<List<AgentActionApproveResponse>> page(
            @Validated @RequestBody AgentActionApproveQueryRequest request) {
        return agentActionApproveService.page(request,
                OrganizationContext.getOrganizationId(), SessionUtils.getUserId());
    }

    @PostMapping("/batch-add")
    @Operation(
            operationId = "agentAskApproval",
            summary = "agent_approval_request：创建人工确认记录，等待用户审批",
            description = "ask 模式下调用；入参为数组，一次可提交多条，每条对应一个待确认动作。创建后任务即完成，审批由用户在前端处理。",
            extensions = @Extension(
                    name = "x-mcp",
                    properties = {
                            @ExtensionProperty(name = "enabled", value = "true", parseValue = true),
                            @ExtensionProperty(name = "name", value = "agent_approval_request")
                    }
            ))
    public ResultHolder batchAdd(@RequestBody List<AgentActionApproveRequest> requests) {
        int count = agentActionApproveService.batchAdd(requests,
                SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
        return AgentToolResult.success(count, "已创建 " + count + " 条审核确认记录").toResultHolder();
    }

    @PostMapping("/ignore/{id}")
    @Operation(operationId = "agentIgnoreActionApproval", summary = "忽略或拒绝审核", description = "将该审核记录标记为已遗弃，待审核列表不再展示。")
    public void ignore(@PathVariable("id") String id) {
        agentActionApproveService.ignore(id, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/confirm/{id}")
    @Operation(operationId = "agentConfirmActionApproval",
            summary = "确认审核并异步提交执行", description = "组装 topic/summary/content 上下文创建 Agent Run，成功后标记为已确认。")
    public void confirm(@PathVariable("id") String id) {
        agentActionApproveService.confirm(id, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }
}
