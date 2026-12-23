package cn.cordys.crm.search.response.advanced;

import cn.cordys.crm.lead.dto.response.LeadListResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * @author guoyuqi
 */
@Data
@Schema(name = "AdvancedClueResponse")
public class AdvancedLeadResponse extends LeadListResponse {

    @Schema(description = "是否有当前数据的权限")
    private boolean hasPermission;

    @Schema(description = "意向产品名称列表")
    private List<String> productNameList;
}
