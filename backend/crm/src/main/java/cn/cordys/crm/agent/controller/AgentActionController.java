package cn.cordys.crm.agent.controller;

import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.chat.AgentActionService;
import cn.cordys.crm.agent.dto.AgentActionRequest;
import cn.cordys.crm.agent.mapper.ExtAgentWriteActionMapper.Receipt;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 内部运行端入口，沿用 CRM 身份校验，登记时另需证明持有本次派发权。
 */
@Hidden
@RestController
@RequestMapping("/internal/agent/actions")
@RequiredArgsConstructor
public class AgentActionController {

    private final AgentActionService actions;

    @PostMapping
    public AgentActionRequest.Registered register(@RequestHeader("X-Agent-Dispatch-Token") String token,
            @Valid @RequestBody AgentActionRequest request) {
        return actions.register(request, token, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/{writeId}/receipts")
    public List<Receipt> receipts(@PathVariable String writeId) {
        return actions.receipts(writeId, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }
}
