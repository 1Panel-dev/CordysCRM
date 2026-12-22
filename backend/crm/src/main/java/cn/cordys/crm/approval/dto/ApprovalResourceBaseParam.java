package cn.cordys.crm.approval.dto;

import cn.cordys.common.validation.ValidFormKey;
import cn.cordys.crm.approval.constants.ApprovalFormTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class ApprovalResourceBaseParam {

    @NotBlank
    @Schema(description = "资源ID")
    private String resourceId;

    @NotBlank
    @ValidFormKey(enumClass = ApprovalFormTypeEnum.class)
    @Schema(description = "标准审批表单标识或当前组织的自定义表单 ID", example = "contract")
    private String formKey;
}
