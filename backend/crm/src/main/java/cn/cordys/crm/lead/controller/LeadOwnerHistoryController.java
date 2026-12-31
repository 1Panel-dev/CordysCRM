package cn.cordys.crm.lead.controller;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.lead.dto.response.LeadOwnerListResponse;
import cn.cordys.crm.lead.service.LeadOwnerHistoryService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.apache.shiro.authz.annotation.Logical;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * @author jianxing
 */
@Tag(name = "线索责任人历史")
@RestController
@RequestMapping("/lead/owner/history")
public class LeadOwnerHistoryController {
    @Resource
    private LeadOwnerHistoryService leadOwnerHistoryService;

    @GetMapping("/list/{clueId}")
    @RequiresPermissions(value = { PermissionConstants.LEAD_MANAGEMENT_READ,
            PermissionConstants.LEAD_MANAGEMENT_POOL_READ }, logical = Logical.OR)
    @Operation(summary = "线索责任人历史列表")
    public List<LeadOwnerListResponse> list(@PathVariable("clueId") String leadId) {
        return leadOwnerHistoryService.list(leadId, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }
}
