package cn.cordys.crm.agent.chat;

import cn.cordys.common.util.JSON;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;

import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 历史记录与请求之间的稳定键。旧版请求、运行回执与本地拒绝共享同一套编码规则。
 */
final class AgentMessageIds {

    // 与 Cockpit bodyId 对齐，先限制原始长度，再按 ECMAScript trim 识别两端空白。
    private static final Pattern REQUEST_ID = Pattern.compile(
            "[\\s\\p{Z}\\uFEFF]*([A-Za-z0-9._:-]+)[\\s\\p{Z}\\uFEFF]*");

    private AgentMessageIds() {
    }

    /**
     * 登记、恢复、取消与历史消息索引共用 Cockpit 的请求号规范。
     */
    static String normalizeRequestId(String requestId) {
        if (requestId == null || requestId.length() > 160) {
            return null;
        }
        var match = REQUEST_ID.matcher(requestId);
        if (!match.matches()) {
            return null;
        }
        String id = match.group(1);
        return ".".equals(id) || "..".equals(id) ? null : id;
    }

    /**
     * 整个请求号与所属组织、用户共同生成前缀。首字母与旧数字主键区分，末位 0/1 保证同一轮先用户后助手。
     * 同一用户的请求号在已存历史期间不可复用。删除会话时随消息删除，不改变运行号和正文。
     */
    static String requestMessagePrefix(String organizationId, String currentUser, String requestId) {
        if (StringUtils.isAnyBlank(organizationId, currentUser, requestId)) {
            return null;
        }
        String normalized = normalizeRequestId(requestId);
        if (normalized == null) {
            return null;
        }
        String identity = JSON.toJSONString(List.of(organizationId, currentUser, normalized));
        return "r" + HexFormat.of().formatHex(DigestUtils.sha256(identity), 0, 15);
    }

    /**
     * 创建被拒绝或早停时可能没有运行 ID。历史表 run_id 仅容纳 32 字符，
     * 长请求按完整 ID 生成稳定摘要，保留 ~r 前缀与真实运行区分，不修改对外的请求 ID。
     */
    static String historyRunId(ChatRecordCollector collector) {
        String id = collector.getEffectiveRunId();
        if (StringUtils.isNotBlank(collector.getRunId()) || id == null || (id.length() <= 32 && !id.startsWith("~r"))) {
            return id;
        }
        return "~r" + HexFormat.of().formatHex(DigestUtils.sha256(id), 0, 15);
    }
}
