package cn.cordys.crm.follow.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Set;

@Data
public class FollowUpPlanUpdateRequest extends FollowUpPlanAddRequest {

    @NotBlank
    @Schema(description = "id", requiredMode = Schema.RequiredMode.REQUIRED)
    @Size(max = 32)
    private String id;

    @Schema(description = "是否转为跟进记录")
    private Boolean converted;

    @Schema(description = "显式清空的时间字段，仅支持 estimatedTime，非空新值优先")
    private Set<String> clearFields;

    public boolean shouldClearEstimatedTime() {
        return getEstimatedTime() == null && clearFields != null && clearFields.contains("estimatedTime");
    }
}
