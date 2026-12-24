package cn.cordys.crm.approval.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.hibernate.validator.constraints.UniqueElements;

import java.util.List;

/**
 * 待我审批和已处理列表可按任务精确查询。同一资源的多轮审批分别保留。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ApprovalTaskPageRequest extends ApprovalTodoPageRequest {

    @Schema(description = "精确筛选当前组织内本人的审批任务，传入 1 至 100 个不重复的任务 ID")
    @Size(min = 1, max = 100)
    @UniqueElements
    private List<@NotBlank @Size(max = 128) String> taskIds;
}
