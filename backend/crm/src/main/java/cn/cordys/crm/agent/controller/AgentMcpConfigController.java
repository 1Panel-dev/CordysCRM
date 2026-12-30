package cn.cordys.crm.agent.controller;

import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.dto.AgentMcpConfigItem;
import cn.cordys.crm.agent.mcp.AgentMcpConfigService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Tag(name = "用户MCP配置")
@RestController
@RequestMapping("/agent-mcp-config")
@RequiredArgsConstructor
public class AgentMcpConfigController {

    private final AgentMcpConfigService agentMcpConfigService;

    @GetMapping("/list")
    @Operation(operationId = "agentListMcpConfigs", summary = "查询当前用户MCP配置下拉列表")
    public List<AgentMcpConfigItem> list() {
        return agentMcpConfigService.list(SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import")
    @Operation(operationId = "agentImportMcpConfigs", summary = "导入MCP配置文件")
    public void importFile(@RequestPart("file") MultipartFile file) {
        agentMcpConfigService.importFile(file, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @DeleteMapping("/delete/{id}")
    @Operation(operationId = "agentDeleteMcpConfig", summary = "删除MCP配置")
    public void delete(@PathVariable("id") String id) {
        agentMcpConfigService.delete(id, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }
}
