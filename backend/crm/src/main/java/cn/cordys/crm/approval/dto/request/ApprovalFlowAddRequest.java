package cn.cordys.crm.approval.dto.request;

import cn.cordys.common.constants.EnumValue;
import cn.cordys.common.validation.ValidFormKey;
import cn.cordys.crm.approval.constants.ApprovalFormTypeEnum;
import cn.cordys.crm.approval.constants.ApprovalResubmitModeEnum;
import cn.cordys.crm.approval.constants.DuplicateApproverRuleEnum;
import cn.cordys.crm.approval.dto.StatusPermissionDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

@Data
public class ApprovalFlowAddRequest {

    @EnumValue(enumClass = ApprovalResubmitModeEnum.class)
    @Schema(description = "默认重审路径：SUBMITTER/CURRENT_NODE/SPECIFIED_NODE，仅用于前端预选")
    private String defaultResubmitMode = ApprovalResubmitModeEnum.SUBMITTER.name();

    @NotBlank(message = "流程名称不能为空")
    @Schema(description = "流程名称")
    private String name;

    @NotBlank(message = "表单类型不能为空")
    @ValidFormKey(enumClass = ApprovalFormTypeEnum.class)
    @Schema(description = "标准审批表单标识或当前组织的自定义表单 ID", example = "contract")
    private String formType;

    @Schema(description = "新建时执行")
    private Boolean createExecute = true;

    @Schema(description = "编辑时执行")
    private Boolean updateExecute = true;

    @Schema(description = "删除时执行")
    private Boolean deleteExecute = false;

    @Schema(description = "启用状态")
    private Boolean enable;

    @Schema(description = "流程描述")
    private String description;

    @Schema(description = "允许提交人撤销")
    private Boolean submitterCanRevoke;

    @Schema(description = "允许批量处理")
    private Boolean allowBatchProcess;

    @Schema(description = "允许撤回")
    private Boolean allowWithdraw;

    @Schema(description = "允许加签")
    private Boolean allowAddSign;

    @EnumValue(enumClass = DuplicateApproverRuleEnum.class)
    @Schema(description = "重复审批人规则")
    private String duplicateApproverRule;

    @Schema(description = "同意时是否必须填写审批意见")
    private Boolean requireApproveComment;

    @Schema(description = "驳回时是否必须填写审批意见")
    private Boolean requireRejectComment;

    @Schema(description = "状态权限配置")
    @Valid
    private List<StatusPermissionDTO> statusPermissions;

    @Schema(description = "新建时节点配置")
    @Valid
    private ApprovalFlowNodeConfigRequest createNodeConfig;

    @Schema(description = "编辑时节点配置")
    @Valid
    private ApprovalFlowNodeConfigRequest updateNodeConfig;

    @Schema(description = "删除时节点配置")
    @Valid
    private ApprovalFlowNodeConfigRequest deleteNodeConfig;
}
