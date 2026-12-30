package cn.cordys.crm.agent.task.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.system.domain.OrganizationUser;
import cn.cordys.crm.system.domain.User;
import cn.cordys.crm.system.mapper.ExtUserMapper;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 审核与通知统一按当前组织解析接收人。仅允许有效成员，不使用模型原文作为未核实的用户 ID。
 */
@Component
public class AgentUserResolver {

    @Resource
    private BaseMapper<User> userBaseMapper;
    @Resource
    private BaseMapper<OrganizationUser> organizationUserBaseMapper;
    @Resource
    private ExtUserMapper extUserMapper;

    /**
     * 操作人来自已认证会话，省略目标时仍发给本人。显式指定他人时须唯一匹配，不能回退至操作人。
     */
    public String resolve(String raw, String orgId, String currentUser) {
        String value = StringUtils.trimToNull(raw);
        if (StringUtils.isAnyBlank(orgId, currentUser)) {
            throw new GenericException(Translator.get("user_not_exist"));
        }
        if (value == null || currentUser.equals(value)) {
            return currentUser;
        }
        if (userBaseMapper.selectByPrimaryKey(value) != null) {
            return enabledMember(List.of(value), orgId);
        }
        // 工具也可能返回组织成员主键。必须先核对成员所属组织，避免按跨组织成员 ID 转换。
        OrganizationUser member = organizationUserBaseMapper.selectByPrimaryKey(value);
        if (member != null) {
            return requireActiveMember(member, orgId);
        }
        return enabledMember(extUserMapper.selectUserIdsByNames(List.of(value)), orgId);
    }

    private static String requireActiveMember(OrganizationUser member, String orgId) {
        if (!orgId.equals(member.getOrganizationId()) || !Boolean.TRUE.equals(member.getEnable())
                || StringUtils.isBlank(member.getUserId())) {
            throw new GenericException(Translator.get("user_not_exist"));
        }
        return member.getUserId();
    }

    private String enabledMember(List<String> ids, String orgId) {
        if (!ids.isEmpty()) {
            List<String> enabled = extUserMapper.filterEnabledUserIds(ids, orgId);
            if (enabled.size() == 1) {
                return enabled.getFirst();
            }
        }
        throw new GenericException(Translator.get("user_not_exist"));
    }
}
