package cn.cordys.crm.agent.dto;

import cn.cordys.crm.agent.domain.AgentModel;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import java.io.Serial;

/**
 * 对话执行时单次查询的内部结果，沿用 AgentModel 的密钥解密拦截器。
 */
@Getter
@Setter
@ToString(onlyExplicitlyIncluded = true)
@JsonIgnoreProperties("apiKey")
public class AgentModelChatCandidate extends AgentModel {

    @Serial
    private static final long serialVersionUID = 1L;

    private boolean preferred;
}
