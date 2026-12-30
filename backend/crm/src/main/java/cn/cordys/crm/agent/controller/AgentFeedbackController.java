package cn.cordys.crm.agent.controller;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.pager.Pager;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.dto.AgentFeedbackQueryRequest;
import cn.cordys.crm.agent.dto.AgentFeedbackResponse;
import cn.cordys.crm.agent.service.AgentFeedbackService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;

/**
 * 系统设置中的 AI 反馈管理。会话正文与 AI 执行日志使用相同的额外读取权限。
 */
@RestController
@RequestMapping("/agent-feedback")
@Tag(name = "AI 用户反馈")
@RequiredArgsConstructor
public class AgentFeedbackController {

    private final AgentFeedbackService service;

    @PostMapping("/page")
    @Operation(operationId = "agentPageFeedback", summary = "分页查询点踩反馈")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_READ)
    public Pager<List<AgentFeedbackResponse>> page(@Validated @RequestBody AgentFeedbackQueryRequest request) {
        return service.page(request, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/stats")
    @Operation(operationId = "agentFeedbackStats", summary = "统计点踩反馈及原因")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_READ)
    public AgentFeedbackResponse.Stats stats(@Validated @RequestBody AgentFeedbackQueryRequest request) {
        return service.stats(request, OrganizationContext.getOrganizationId());
    }

    @GetMapping("/detail/{id}")
    @Operation(operationId = "agentGetFeedbackDetail", summary = "查看反馈对应的问答")
    @RequiresPermissions({PermissionConstants.SYSTEM_SETTING_READ, PermissionConstants.OPERATION_LOG_READ})
    public AgentFeedbackResponse.Detail getDetail(@PathVariable("id") String id) {
        return service.getDetail(id, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/export")
    @Operation(operationId = "agentExportFeedback", summary = "导出筛选后的点踩反馈")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_READ)
    public void export(@Validated @RequestBody AgentFeedbackQueryRequest request, HttpServletResponse response)
            throws IOException {
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=\"ai-feedback.csv\"");
        service.export(request, OrganizationContext.getOrganizationId(), response.getOutputStream());
    }
}
