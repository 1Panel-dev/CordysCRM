package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.constants.AgentFeedbackReason;
import cn.cordys.crm.agent.domain.AgentChatDispatch.Key;
import cn.cordys.crm.agent.domain.AgentConversation;
import cn.cordys.crm.agent.domain.AgentMessage;
import cn.cordys.crm.agent.domain.AgentModelUsage;
import cn.cordys.crm.agent.dto.AgentConversationHistory;
import cn.cordys.crm.agent.dto.AgentConversationQueryRequest;
import cn.cordys.crm.agent.dto.AgentMessageHistoryItem;
import cn.cordys.crm.agent.mapper.ExtAgentChatRequestMapper;
import cn.cordys.crm.agent.mapper.ExtAgentConversationMapper;
import cn.cordys.crm.agent.utils.AgentMessageUtils;
import cn.cordys.mybatis.BaseMapper;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional(rollbackFor = Exception.class)
public class AgentConversationService {

    @Resource
    private BaseMapper<AgentConversation> agentConversationMapper;
    @Resource
    private BaseMapper<AgentMessage> agentMessageMapper;
    @Resource
    private BaseMapper<AgentModelUsage> agentModelUsageMapper;
    @Resource
    private ExtAgentConversationMapper extAgentConversationMapper;
    @Resource
    private ExtAgentChatRequestMapper extAgentChatRequestMapper;
    @Resource
    private AgentChatAttachmentService agentChatAttachmentService;

    /**
     * 对话标题和日志名称均为 VARCHAR(255)。保留完整的消息正文，避免长标题导致整笔历史回滚。
     */
    static String messageTitle(String message) {
        String title = StringUtils.defaultIfBlank(AgentMessageUtils.stripMcpRefs(message), "新对话");
        if (title.length() <= 255 || title.codePointCount(0, title.length()) <= 255) {
            return title;
        }
        return title.substring(0, title.offsetByCodePoints(0, 252)) + "...";
    }

    /**
     * 分页获取历史对话列表。
     */
    public Pager<List<AgentConversation>> page(AgentConversationQueryRequest request, String userId, String orgId) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<AgentConversation> list = extAgentConversationMapper.list(request, userId, orgId);
        return PageUtils.setPageInfo(page, list);
    }

    /**
     * 查询对话及其历史消息。
     */
    public AgentConversationHistory getHistory(String conversationId, String userId, String organizationId) {
        AgentConversation conversation = getConversation(conversationId, userId, organizationId);
        List<AgentMessage> messages = extAgentConversationMapper.selectMessages(conversationId, organizationId);
        List<AgentMessageHistoryItem> items = messages.stream()
                .map(this::toHistoryItem)
                .toList();
        return AgentConversationHistory.builder().conversation(conversation).messages(items).build();
    }

    public void delete(String conversationId, String userId, String organizationId) {
        lockConversation(conversationId, userId, organizationId);
        extAgentChatRequestMapper.forgetConversation(organizationId, userId, conversationId,
                System.currentTimeMillis());
        extAgentConversationMapper.deleteMessages(conversationId, organizationId);
        agentConversationMapper.deleteByPrimaryKey(conversationId);
    }

    /**
     * 重命名对话标题。
     */
    public void rename(String conversationId, String title, String userId, String organizationId) {
        AgentConversation conversation = getConversation(conversationId, userId, organizationId);
        conversation.setTitle(title);
        conversation.setUpdateTime(System.currentTimeMillis());
        conversation.setUpdateUser(userId);
        agentConversationMapper.updateById(conversation);
    }

    /**
     * 点踩时将说明与评价一起写到助手消息，改赞或撤销时同步清空。旧版无原因评价允许没有本地历史。
     */
    public void feedback(String runId, Boolean helpful, AgentFeedback feedback, String userId, String organizationId) {
        var dislike = Boolean.FALSE.equals(helpful) ? feedback : AgentFeedback.EMPTY;
        int matched = extAgentConversationMapper.updateMessageHelpful(runId, helpful, dislike.codes(),
                dislike.description(), System.currentTimeMillis(), userId, organizationId);
        // 流式回答异步归档，不能在尚未落库时静默丢弃原因与说明，也不能把同一条反馈写到多条回答。
        if (matched > 1 || (matched == 0 && !dislike.reasons().isEmpty())) {
            throw new GenericException(Translator.get("agent.feedback.message_unavailable"));
        }
    }

    /**
     * 仅在已登记的续聊派发时读取前一轮的有效点踩原因，不读取正文和补充说明。
     */
    @Transactional(readOnly = true, propagation = Propagation.SUPPORTS)
    public List<AgentFeedbackReason> previousFeedbackReasons(String conversationId, Key key, long registrationSeq) {
        return AgentFeedbackReason.fromCodes(extAgentConversationMapper.previousFeedbackReasons(
                conversationId, key.userId(), key.organizationId(), registrationSeq));
    }

    /**
     * 提交续聊任务前核验归属，落库时仍须在持锁后重新核验。
     */
    public void requireConversation(String conversationId, String userId, String organizationId) {
        getConversation(conversationId, userId, organizationId);
    }

    /**
     * 首帧前断流时，按同一用户和组织的助手消息恢复会话及运行号。
     */
    @Transactional(readOnly = true, propagation = Propagation.SUPPORTS)
    public AgentMessage savedRun(String requestId, String userId, String organizationId) {
        String prefix = AgentMessageIds.requestMessagePrefix(organizationId, userId, requestId);
        if (prefix == null) {
            return null;
        }
        String id = prefix + "1";
        return extAgentConversationMapper.selectSavedRequests(List.of(id), userId, organizationId).stream()
                .filter(message -> id.equals(message.getId()))
                .findFirst().orElse(null);
    }

    /**
     * 只做一次索引查询，无须另开读写事务。旧消息无法按请求号定位时，不猜测所属轮次。
     */
    @Transactional(readOnly = true, propagation = Propagation.SUPPORTS)
    public Map<String, String> savedConversations(List<String> requestIds, String userId, String organizationId) {
        Map<String, String> requests = new HashMap<>();
        for (String requestId : requestIds) {
            String prefix = AgentMessageIds.requestMessagePrefix(organizationId, userId, requestId);
            if (prefix != null) {
                requests.put(requestId, prefix + "1");
            }
        }
        if (requests.isEmpty()) {
            return Map.of();
        }
        // 同批可能包含带首尾空白的别名，按原始输入键逐个返回，数据库主键只查一次。
        var ids = requests.values().stream().distinct().toList();
        var messages = extAgentConversationMapper.selectSavedRequests(ids, userId, organizationId);
        Map<String, String> byId = new HashMap<>();
        for (AgentMessage message : messages) {
            if (StringUtils.isNotBlank(message.getConversationId())) {
                byId.put(message.getId(), message.getConversationId());
            }
        }
        Map<String, String> saved = new HashMap<>();
        requests.forEach((requestId, id) -> {
            if (byId.containsKey(id)) {
                saved.put(requestId, byId.get(id));
            }
        });
        return saved;
    }

    /**
     * 在首轮运行开始时只登记会话归属，不提前写入消息、用量或日志。
     */
    @Transactional(timeout = 3, rollbackFor = Exception.class)
    public void prepareConversation(String conversationId, String message, String userId, String organizationId) {
        AgentConversation conversation = new AgentConversation();
        conversation.setId(conversationId);
        conversation.setTitle(messageTitle(message));
        conversation.setUserId(userId);
        conversation.setOrganizationId(organizationId);
        long now = System.currentTimeMillis();
        conversation.setCreateUser(userId);
        conversation.setUpdateUser(userId);
        conversation.setCreateTime(now);
        conversation.setUpdateTime(now);
        extAgentConversationMapper.insertConversationIfAbsent(conversation);
        lockConversation(conversationId, userId, organizationId);
    }

    /**
     * 同一会话的写入和删除串行。获得锁后读取最新已提交的历史，避免旧快照导致重复计费。
     * 仅首次提交消息和用量返回 true，重放无需再次转存附件或写执行日志。
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public boolean saveHistory(ChatRecordCollector collector, String currentUser, String organizationId) {
        if (!collector.isDone()) {
            return false;
        }
        String runId = AgentMessageIds.historyRunId(collector);
        String conversationId = collector.getConversationId();
        if (StringUtils.isAnyBlank(runId, conversationId, currentUser, organizationId)
                || !Strings.CS.equals(collector.getUserId(), currentUser)) {
            throw new GenericException(Translator.get("agent.conversation.not_exist"));
        }
        // 本地拒绝时 runId 会回填请求号，不能为尚未创建的运行生成可恢复的消息主键。
        String prefix = StringUtils.isBlank(collector.getRunId()) ? null
                : AgentMessageIds.requestMessagePrefix(organizationId, currentUser, collector.getRequestId());
        collector.setRunId(runId);
        long now = System.currentTimeMillis();
        lockConversation(conversationId, currentUser, organizationId);
        if (extAgentConversationMapper.hasAssistantMessage(conversationId, currentUser, organizationId, runId)) {
            return false;
        }

        var turn = AgentHistoryTurn.create(collector, organizationId, prefix,
                JSON.toJSONString(agentChatAttachmentService.historyContent(collector, organizationId)), now);
        agentMessageMapper.batchInsert(List.of(turn.question(), turn.answer()));
        if (turn.usage() != null) {
            agentModelUsageMapper.insert(turn.usage());
        }
        if (prefix != null) {
            archiveRequest(collector, organizationId, now);
        }
        return true;
    }

    private void archiveRequest(ChatRecordCollector collector, String organizationId, long now) {
        String requestId = AgentMessageIds.normalizeRequestId(collector.getRequestId());
        var key = new Key(organizationId, collector.getUserId(), requestId);
        int archived = extAgentChatRequestMapper.archive(key, collector.getConversationId(), collector.getRunId(), now);
        // 新登记的运行必须与本轮请求同时提交。归属或状态不符时消息和用量也应回滚。
        if (collector.getRegistrationSeq() != null && archived < 1) {
            throw new GenericException("归档请求与原运行不匹配");
        }
    }

    /**
     * 按主键和归属锁定会话，已删除的历史会话不允许重建。
     */
    public void lockConversation(String conversationId, String userId, String organizationId) {
        if (extAgentConversationMapper.lockConversation(conversationId, userId, organizationId) == null) {
            throw new GenericException(Translator.get("agent.conversation.not_exist"));
        }
    }

    private AgentMessageHistoryItem toHistoryItem(AgentMessage message) {
        AgentMessageHistoryItem item = new AgentMessageHistoryItem();
        item.setId(message.getId());
        item.setRole(message.getRole());
        item.setRunId(message.getRunId());
        item.setConversationId(message.getConversationId());
        item.setInputTokens(message.getInputTokens());
        item.setOutputTokens(message.getOutputTokens());
        item.setTotalTokens(message.getTotalTokens());
        item.setContent(message.getContent());
        item.setOrganizationId(message.getOrganizationId());
        item.setCreateTime(message.getCreateTime());
        item.setUpdateTime(message.getUpdateTime());
        item.setCreateUser(message.getCreateUser());
        item.setUpdateUser(message.getUpdateUser());
        item.setHelpful(message.getHelpful());
        item.setStatus(message.getStatus());
        return item;
    }

    private AgentConversation getConversation(String conversationId, String userId, String organizationId) {
        AgentConversation conversation = extAgentConversationMapper.selectConversation(conversationId, userId,
                organizationId);
        if (conversation == null) {
            throw new GenericException(Translator.get("agent.conversation.not_exist"));
        }
        return conversation;
    }
}
