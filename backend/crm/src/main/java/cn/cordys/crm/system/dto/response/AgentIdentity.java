package cn.cordys.crm.system.dto.response;

import java.util.Set;

/**
 * 执行服务本次请求可见的用户和组织。不得携带登录令牌、个人资料或权限快照。
 */
public record AgentIdentity(String id, Set<String> organizationIds) {
}
