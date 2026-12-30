package cn.cordys.crm.agent.dto;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

/**
 * Agent v1 运行请求的内联附件。
 */
@Getter
@Setter
@ToString
public class AgentRunAttachment {

    private String name;

    private String contentType;

    @ToString.Exclude
    private String data;
}
