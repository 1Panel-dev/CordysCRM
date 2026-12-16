package cn.cordys.crm.follow.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Set;

@Data
public class FollowUpRecordUpdateRequest extends FollowUpRecordAddRequest {

    @NotBlank
    @Schema(description = "id", requiredMode = Schema.RequiredMode.REQUIRED)
    @Size(max = 32)
    private String id;

    @Schema(description = "显式清空的时间字段，仅支持 followTime，非空新值优先")
    private Set<String> clearFields;

    public boolean shouldClearFollowTime() {
        return getFollowTime() == null && clearFields != null && clearFields.contains("followTime");
    }
}
