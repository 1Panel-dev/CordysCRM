package cn.cordys.crm.lead.dto.response;

import cn.cordys.crm.lead.domain.LeadOwner;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author jianxing
 */
@Data
@Schema(name = "ClueOwnerListResponse")
public class LeadOwnerListResponse extends LeadOwner {
    @Schema(description = "ID")
    private String id;

    @Schema(description = "操作人名称")
    private String operatorName;

    @Schema(description = "责任人名称")
    private String ownerName;

    @Schema(description = "归属部门")
    private String departmentId;

    @Schema(description = "归属部门名称")
    private String departmentName;

    @Schema(description = "回收原因名称")
    private String reasonName;

}
