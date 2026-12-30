package cn.cordys.crm.agent.controller;

import cn.cordys.crm.agent.dto.AgentWorkbenchRequest;
import cn.cordys.crm.agent.workbench.AgentWorkbenchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "智慧工作台")
@RestController
@RequestMapping({"/agent-workbench", "/smart"})
@RequiredArgsConstructor
public class AgentWorkbenchController {

    private final AgentWorkbenchService agentWorkbenchService;

    @PostMapping("/data-overview")
    @Operation(operationId = "agentGetWorkbenchOverview", summary = "数据概览-查询（优先返回缓存）")
    public String overview() {
        return agentWorkbenchService.getDataOverview();
    }

    @PostMapping("/data-overview/regenerate")
    @Operation(operationId = "agentRegenerateWorkbenchOverview", summary = "数据概览-重新生成")
    public String regenerateOverview(@RequestBody AgentWorkbenchRequest request) {
        return agentWorkbenchService.regenerateDataOverview(request);
    }

    @PostMapping("/ai-summary")
    @Operation(operationId = "agentGetWorkbenchSummary", summary = "AI 内容解读-查询（优先返回缓存）")
    public String summary() {
        return agentWorkbenchService.getAiSummary();
    }

    @PostMapping("/ai-summary/regenerate")
    @Operation(operationId = "agentRegenerateWorkbenchSummary", summary = "AI 内容解读-重新生成")
    public String regenerateSummary(@RequestBody AgentWorkbenchRequest request) {
        return agentWorkbenchService.regenerateAiSummary(request);
    }
}
