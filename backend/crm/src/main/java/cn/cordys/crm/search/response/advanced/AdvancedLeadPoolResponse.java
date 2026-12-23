package cn.cordys.crm.search.response.advanced;

import cn.cordys.crm.lead.dto.response.LeadListResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(name = "AdvancedCluePoolResponse")
public class AdvancedLeadPoolResponse extends LeadListResponse {

    @Schema(description = "线索池名称")
    private String poolName;

    @Schema(description = "是否有当前数据的权限")
    private boolean hasPermission;
}
