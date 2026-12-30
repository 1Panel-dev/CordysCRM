package cn.cordys.crm.agent.controller;

import cn.cordys.common.pager.Pager;
import cn.cordys.common.response.handler.ResultHolder;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.dto.AgentActionSuggestionQueryRequest;
import cn.cordys.crm.agent.dto.AgentActionSuggestionRequest;
import cn.cordys.crm.agent.dto.AgentActionSuggestionResponse;
import cn.cordys.crm.agent.dto.AgentActionSuggestionSubmitRequest;
import cn.cordys.crm.agent.dto.AgentToolResult;
import cn.cordys.crm.agent.task.service.AgentActionSuggestionService;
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
@RequestMapping("/agent-action-suggestion")
@Tag(name = "Agent行动建议")
@RequiredArgsConstructor
public class AgentActionSuggestionController {

    private final AgentActionSuggestionService agentActionSuggestionService;

    @PostMapping("/page")
    @Operation(operationId = "agentPageActionSuggestions", summary = "分页查询行动建议", extensions = @Extension(name = "x-mcp",
            properties = @ExtensionProperty(name = "name", value = "ai_suggestion_candidate_list")))
    public Pager<List<AgentActionSuggestionResponse>> page(
            @Validated @RequestBody AgentActionSuggestionQueryRequest request) {
        return agentActionSuggestionService.page(request,
                OrganizationContext.getOrganizationId(), SessionUtils.getUserId());
    }

    @PostMapping("/batch-add")
    @Operation(
            operationId = "agentAddActionSuggestions",
            summary = "ai_suggestion_candidate_batch_add：批量保存 AI 行动建议，等待用户确认",
            description = "Agent 分析业务上下文生成建议后调用；入参为数组，一次可提交多条。保存后建议出现在用户待确认列表，用户点选按钮后由后台执行。",
            extensions = @Extension(
                    name = "x-mcp",
                    properties = {
                            @ExtensionProperty(name = "enabled", value = "true", parseValue = true),
                            @ExtensionProperty(name = "name", value = "ai_suggestion_candidate_batch_add")
                    }
            ))
    public ResultHolder batchAdd(@RequestBody List<AgentActionSuggestionRequest> requests) {
        int count = agentActionSuggestionService.batchAdd(requests,
                SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
        return AgentToolResult.success(count, "已创建 " + count + " 条行动建议记录").toResultHolder();
    }

    @PostMapping("/ignore/{id}")
    @Operation(operationId = "agentIgnoreActionSuggestion", summary = "忽略建议", description = "将该建议标记为已遗弃，列表不再展示。")
    public void ignore(@PathVariable("id") String id) {
        agentActionSuggestionService.ignore(id, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/submit/{id}")
    @Operation(operationId = "agentSubmitActionSuggestion",
            summary = "提交执行建议", description = "根据按钮 label 和建议中的操作上下文创建 Agent Run，成功后标记为已确认。")
    public void submit(@PathVariable("id") String id,
            @Validated @RequestBody AgentActionSuggestionSubmitRequest request) {
        agentActionSuggestionService.submit(id,
                SessionUtils.getUserId(), OrganizationContext.getOrganizationId(), request.getLabel());
    }
}
