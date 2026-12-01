package cn.cordys.crm.system.dto.request;

import cn.cordys.common.dto.BasePageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
public class NotificationRequest extends BasePageRequest {

    @Schema(description = "ID")
    private Long id;

    @Schema(description = "通知类型")
    private String type;

    @Schema(description = "接收人")
    private String receiver;

    @Schema(description = "标题")
    private String subject;

    @Schema(description = "状态")
    private String status;

    @Schema(description = "资源类型")
    private String resourceType;

    @Schema(description = "创建时间")
    private Long createTime;

    @Schema(description = "结束时间")
    private Long endTime;

    @Schema(description = "操作人")
    private String operator;

    @Schema(description = "操作")
    private String operation;

    @Schema(description = "触发类型")
    private String triggerType;

    @Schema(description = "排除提及我的消息和公告")
    private boolean excludeMentionsAndAnnouncements;

}
