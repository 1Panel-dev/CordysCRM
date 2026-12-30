package cn.cordys.crm.system.controller;

import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.crm.system.dto.response.ApiKeyUsageResponse;
import cn.cordys.crm.system.service.ApiKeyUsageService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * 全局用量统计限系统管理员访问，仍需操作日志读取权限。
 */
@Tag(name = "系统-API Key 使用统计")
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/key/usage")
public class ApiKeyUsageController {

    private final ApiKeyUsageService apiKeyUsageService;

    @GetMapping
    @Operation(summary = "查询 Redis 中的 API Key 使用累计统计",
            description = "仅系统 admin 可查看。按北京时间自然日统计，日期含首尾，默认最近30天，数据保留365天；userId为空时返回全部有访问记录的用户。")
    @RequiresPermissions(PermissionConstants.OPERATION_LOG_READ)
    public ApiKeyUsageResponse query(
            @RequestParam(value = "startDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(value = "endDate", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(value = "userId", required = false) String userId
    ) {
        checkAdmin();
        return apiKeyUsageService.query(startDate, endDate, userId);
    }

    @GetMapping("/all")
    @Operation(summary = "查询 Redis 保留365个自然日的全部 API Key 使用累计统计",
            description = "仅系统 admin 可查看，无需参数，返回 Redis 当前保留的365个北京时间自然日全部用户统计。")
    @RequiresPermissions(PermissionConstants.OPERATION_LOG_READ)
    public ApiKeyUsageResponse queryAll() {
        checkAdmin();
        return apiKeyUsageService.queryAll();
    }

    private void checkAdmin() {
        if (!InternalUser.ADMIN.getValue().equals(SessionUtils.getUserId())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
    }
}
