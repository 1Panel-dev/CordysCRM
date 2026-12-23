package cn.cordys.crm.lead.dto.request;

import cn.cordys.common.constants.EnumValue;
import cn.cordys.crm.lead.constants.LeadStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author jianxing
 */
@Data
@Schema(name = "ClueStatusUpdateRequest")
public class LeadStatusUpdateRequest {

    @NotBlank
    @Schema(description = "id", requiredMode = Schema.RequiredMode.REQUIRED)
    @Size(max = 32)
    private String id;

    @Size(max = 30)
    @NotBlank
    @EnumValue(enumClass = LeadStatus.class)
    @Schema(description = "线索状态", requiredMode = Schema.RequiredMode.REQUIRED)
    private String stage;
}
