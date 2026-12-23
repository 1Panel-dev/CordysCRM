package cn.cordys.crm.lead.controller;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.lead.dto.LeadCapacityDTO;
import cn.cordys.crm.lead.service.LeadCapacityService;
import cn.cordys.crm.system.dto.request.CapacityAddRequest;
import cn.cordys.crm.system.dto.request.CapacityUpdateRequest;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/lead-capacity")
@Tag(name = "线索库容设置")
public class LeadCapacityController {

    @Resource
    private LeadCapacityService leadCapacityService;

    @GetMapping("/get")
    @Operation(summary = "获取线索库容设置")
    @RequiresPermissions(value = { PermissionConstants.MODULE_SETTING_UPDATE })
    public List<LeadCapacityDTO> list() {
        return leadCapacityService.list(OrganizationContext.getOrganizationId());
    }

    @PostMapping("/add")
    @Operation(summary = "添加线索库容设置")
    @RequiresPermissions(value = { PermissionConstants.MODULE_SETTING_UPDATE })
    public void add(@Validated @RequestBody CapacityAddRequest request) {
        leadCapacityService.add(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/update")
    @Operation(summary = "修改线索库容设置")
    @RequiresPermissions(value = { PermissionConstants.MODULE_SETTING_UPDATE })
    public void update(@Validated @RequestBody CapacityUpdateRequest request) {
        leadCapacityService.update(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/delete/{id}")
    @Operation(summary = "删除线索库容设置")
    @RequiresPermissions(value = { PermissionConstants.MODULE_SETTING_UPDATE })
    public void delete(@PathVariable("id") @Validated String id) {
        leadCapacityService.delete(id);
    }
}
