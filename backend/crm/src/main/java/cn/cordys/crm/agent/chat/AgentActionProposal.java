package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.client.AgentRunResult;
import cn.cordys.crm.agent.dto.AgentActionRequest;
import cn.cordys.crm.agent.mapper.ExtAgentWriteActionMapper.Item;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 在取得派发锁前校验提案，按工具实际接收的原始参数和顺序生成逐项凭据。
 */
final class AgentActionProposal {

    private static final int MAX_ARGUMENT_CHARS = 1_048_576;
    private static final Pattern TOKEN = Pattern.compile("[a-f0-9]{32}");
    private static final Pattern MODULE = Pattern.compile("[a-z_-]{1,48}");

    private AgentActionProposal() {
    }

    static void validate(AgentActionRequest input, String token, String user, String org) {
        if (StringUtils.isAnyBlank(user, org, token) || !TOKEN.matcher(token).matches()
                || input.items().stream().mapToLong(item -> item.argumentsJson().length()).sum() > MAX_ARGUMENT_CHARS) {
            throw invalid();
        }
    }

    static List<Item> prepare(AgentActionRequest input, String token, String writeId) {
        List<Item> result = new ArrayList<>();
        for (var item : input.items()) {
            if (!input.tool().equals(item.tool()) && !("crm_record_batch_update".equals(input.tool())
                    && "crm_record_update".equals(item.tool()))) {
                throw invalid();
            }
            var args = AgentRunResult.eventData(item.argumentsJson());
            if (!(args.get("module") instanceof String module) || !MODULE.matcher(module).matches()) {
                throw invalid();
            }
            requireMatchingVersions(item, args);
            int index = result.size();
            String hash = DigestUtils.sha256Hex(item.argumentsJson());
            String proof = DigestUtils.sha256Hex(token + ":" + writeId + ":" + index + ":" + item.tool() + ":" + hash);
            String proofHash = DigestUtils.sha256Hex(proof + ":" + item.tool() + ":" + hash);
            result.add(new Item(index, item.tool(), module.toUpperCase(Locale.ROOT).replace('-', '_'),
                    proofHash, item.argumentsJson(), JSON.toJSONString(item.versions())));
        }
        return result;
    }

    /**
     * 普通创建不依赖快照。计划转记录同时修改来源计划，必须绑定该计划的预读版本。
     */
    private static void requireMatchingVersions(AgentActionRequest.Item item, Map<String, Object> args) {
        var ids = targetIds(item.tool(), args);
        if (ids.size() != item.versions().size() || !ids.containsAll(item.versions().keySet())) {
            throw invalid();
        }
    }

    private static List<?> targetIds(String tool, Map<String, Object> args) {
        return switch (tool) {
            case "crm_record_create" -> {
                if (!args.containsKey("sourcePlanId")) {
                    yield List.of();
                }
                if (!"follow-record".equals(args.get("module")) || !(args.get("sourcePlanId") instanceof String id)
                        || StringUtils.isBlank(id) || id.length() > 32 || StringUtils.containsWhitespace(id)) {
                    throw invalid();
                }
                yield List.of(id);
            }
            case "crm_record_update" -> {
                if (!(args.get("id") instanceof String id)) {
                    throw invalid();
                }
                yield List.of(id);
            }
            case "crm_record_batch_update" -> requireTargets(args.get("ids"));
            case "crm_record_delete" -> requireTargets(args.get("recordIds"));
            default -> throw invalid();
        };
    }

    private static List<?> requireTargets(Object value) {
        if (value instanceof List<?> ids && !ids.isEmpty()) {
            return ids;
        }
        throw invalid();
    }

    static GenericException invalid() {
        return new GenericException("写入提案无效、已变化或已失效，请重新确认");
    }
}
