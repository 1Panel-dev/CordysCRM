package cn.cordys.crm.contract.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Set;

@Data
public class ContractUpdateRequest extends ContractAddRequest {

    @NotBlank
    @Schema(description = "id", requiredMode = Schema.RequiredMode.REQUIRED)
    @Size(max = 32)
    private String id;

    @Schema(description = "变更说明")
    private String comment;

    @Schema(description = "显式清空的时间字段，仅支持 startTime、endTime，非空新值优先")
    private Set<String> clearFields;

    public boolean shouldClearStartTime() {
        return getStartTime() == null && clearFields != null && clearFields.contains("startTime");
    }

    public boolean shouldClearEndTime() {
        return getEndTime() == null && clearFields != null && clearFields.contains("endTime");
    }
}
