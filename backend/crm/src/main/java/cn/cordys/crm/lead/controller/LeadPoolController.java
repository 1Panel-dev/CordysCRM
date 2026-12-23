package cn.cordys.crm.lead.controller;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.BasePageRequest;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.Pager;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.lead.dto.LeadPoolDTO;
import cn.cordys.crm.lead.dto.request.LeadPoolAddRequest;
import cn.cordys.crm.lead.dto.request.LeadPoolUpdateRequest;
import cn.cordys.crm.lead.service.LeadPoolService;
import cn.cordys.security.SessionUtils;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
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
@RequestMapping("/lead-pool")
@Tag(name = "线索池设置")
public class LeadPoolController {

    @Resource
    private LeadPoolService leadPoolService;

    @PostMapping("/page")
    @Operation(summary = "分页获取线索池")
    @RequiresPermissions(value = { PermissionConstants.MODULE_SETTING_UPDATE })
    public Pager<List<LeadPoolDTO>> page(@Validated @RequestBody BasePageRequest request) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        return PageUtils.setPageInfo(page, leadPoolService.page(request, OrganizationContext.getOrganizationId()));
    }

    @PostMapping("/add")
    @Operation(summary = "新增线索池")
    @RequiresPermissions(value = { PermissionConstants.MODULE_SETTING_UPDATE })
    public void add(@Validated @RequestBody LeadPoolAddRequest request) {
        leadPoolService.add(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/update")
    @Operation(summary = "编辑线索池")
    @RequiresPermissions(value = { PermissionConstants.MODULE_SETTING_UPDATE })
    public void update(@Validated @RequestBody LeadPoolUpdateRequest request) {
        leadPoolService.update(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/quick-update")
    @Operation(summary = "快捷保存线索池")
    public void quickUpdate(@Validated @RequestBody LeadPoolUpdateRequest request) {
        //校验
        leadPoolService.checkPermission(request.getId(), SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
        leadPoolService.update(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/no-pick/{id}")
    @Operation(summary = "线索池是否存在未领取线索")
    @RequiresPermissions(value = { PermissionConstants.MODULE_SETTING_UPDATE })
    public boolean checkNoPick(@PathVariable String id) {
        return leadPoolService.checkNoPick(id);
    }

    @GetMapping("/delete/{id}")
    @Operation(summary = "删除线索池")
    @RequiresPermissions(value = { PermissionConstants.MODULE_SETTING_UPDATE })
    public void delete(@PathVariable String id) {
        leadPoolService.delete(id);
    }

    @GetMapping("/switch/{id}")
    @Operation(summary = "启用/禁用线索池")
    @RequiresPermissions(value = { PermissionConstants.MODULE_SETTING_UPDATE })
    public void switchStatus(@PathVariable String id) {
        leadPoolService.switchStatus(id, SessionUtils.getUserId());
    }
}
