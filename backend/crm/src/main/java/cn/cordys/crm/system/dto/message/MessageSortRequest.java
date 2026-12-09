package cn.cordys.crm.system.dto.message;

import cn.cordys.crm.system.dto.request.NodeMoveRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class MessageSortRequest extends NodeMoveRequest {

    @NotBlank
    @Schema(description = "表单类型", requiredMode = Schema.RequiredMode.REQUIRED)
    private String formType;
}
