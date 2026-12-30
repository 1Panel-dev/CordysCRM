package cn.cordys.crm.agent.dto;

import cn.cordys.crm.agent.constants.AgentFeedbackReason;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;

import java.util.List;

@Data
@Schema(description = "对话点踩反馈参数")
public class AgentFeedbackRequest {

    @Size(min = 1, max = 7)
    @Schema(description = "点踩原因，可多选")
    private List<@NotNull AgentFeedbackReason> reasons;

    // 先限制 UTF-16 长度，业务层再按与前端一致的 Unicode 码点数校验 200 字。
    @ToString.Exclude
    @Size(max = 400)
    @Schema(description = "仅选择 OTHER 时需要补充说明且必填，其他情况忽略。说明仅保存在 CRM", maxLength = 200)
    private String description;

    @ToString.Exclude
    @Size(max = 500, message = "点踩原因长度不能超过 500 个字符")
    @Schema(description = "兼容旧版标签串或自由文本，自由文本作为补充说明处理", deprecated = true)
    private String reason;
}
