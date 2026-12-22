package cn.cordys.crm.approval.dto;

import cn.cordys.common.validation.ValidFormKey;
import cn.cordys.crm.approval.constants.ApprovalFormTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Data
public class ApprovalResourceBatchParam {

    @NotBlank
    @ValidFormKey(enumClass = ApprovalFormTypeEnum.class)
    @Schema(description = "标准审批表单标识或当前组织的自定义表单 ID", example = "contract")
    private String formKey;

    @NotEmpty
    @Schema(description = "资源ID集合")
    private List<String> resourceIds;
}
