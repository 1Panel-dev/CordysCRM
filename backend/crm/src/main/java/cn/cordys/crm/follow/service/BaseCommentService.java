package cn.cordys.crm.follow.service;

import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.ModuleKey;
import cn.cordys.common.constants.OperationFailure;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.PagerWithCommentCount;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.follow.constants.FollowUpCommentTargetType;
import cn.cordys.crm.follow.domain.Comment;
import cn.cordys.crm.follow.domain.CommentMention;
import cn.cordys.crm.follow.dto.request.CommentAddRequest;
import cn.cordys.crm.follow.dto.request.CommentPageRequest;
import cn.cordys.crm.follow.dto.request.CommentUpdateRequest;
import cn.cordys.crm.follow.dto.response.CommentMentionUserResponse;
import cn.cordys.crm.follow.dto.response.CommentResponse;
import cn.cordys.crm.follow.mapper.ExtCommentMapper;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.opportunity.domain.Opportunity;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.notice.common.NoticeSendContext;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 跟进计划与记录共用的评论、权限校验和通知流程。子类负责读写对应的跟进资源与评论表。
 */
@Transactional(rollbackFor = Exception.class)
public abstract class BaseCommentService<C extends Comment> {

    @Resource
    private BaseMapper<Lead> leadMapper;
    @Resource
    private BaseMapper<Customer> customerMapper;
    @Resource
    private BaseMapper<Opportunity> opportunityMapper;
    @Resource
    private ExtCommentMapper extCommentMapper;
    @Resource
    private CommonNoticeSendService commonNoticeSendService;
    @Resource
    private RelatedResourcePermissionService relatedResourcePermissionService;
    @Resource
    private ResourcePermissionService resourcePermissionService;

    protected abstract BaseMapper<C> getCommentMapper();

    protected abstract C newComment();

    protected abstract FollowUpCommentTargetType getTargetType();

    protected abstract String getCommentMentionTable();

    protected abstract void updateResourceCommentCount(String resourceId, String orgId, long commentCount);

    protected abstract CommentResourceInfo getNoticeResource(String resourceId, String orgId);

    public PagerWithCommentCount<List<CommentResponse>> page(CommentPageRequest request, String orgId) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());

        List<CommentResponse> comments = extCommentMapper.selectPage(
                getTargetType().name(), request.getResourceId(), null, orgId);
        List<CommentResponse> children = comments.isEmpty() ? List.of()
                : extCommentMapper.selectChildren(
                        getTargetType().name(), comments.stream().map(CommentResponse::getId).toList(), orgId);

        List<CommentResponse> allComments = new ArrayList<>(comments.size() + children.size());
        allComments.addAll(comments);
        allComments.addAll(children);
        enrichMentionUsers(allComments, orgId);

        Map<String, List<CommentResponse>> childMap = children.stream()
                .collect(Collectors.groupingBy(CommentResponse::getParentId, LinkedHashMap::new, Collectors.toList()));
        comments.forEach(comment -> {
            List<CommentResponse> replies = childMap.getOrDefault(comment.getId(), List.of());
            comment.setReplies(replies);
            comment.setReplyCount(replies.size());
        });

        long commentCount = extCommentMapper.countByResource(getTargetType().name(), request.getResourceId(), orgId);
        return PageUtils.setPageInfoWithCommentCount(page, comments, commentCount);
    }

    public C add(CommentAddRequest request, String userId, String orgId) {
        CommentResourceInfo resourceInfo = getNoticeResource(request.getResourceId(), orgId);
        boolean plan = getTargetType() == FollowUpCommentTargetType.PLAN;
        String formKey = plan ? FormKey.FOLLOW_PLAN.getKey() : FormKey.FOLLOW_RECORD.getKey();
        // 共同跟进仅补充评论授权，不扩大跟进本体的编辑权限。
        if (!relatedResourcePermissionService.hasJointFollowCommentPermission(
                formKey, request.getResourceId(), userId, orgId)) {
            resourcePermissionService.checkResourcePermission(
                    plan ? PermissionConstants.FOLLOW_PLAN_READ : PermissionConstants.FOLLOW_RECORD_READ,
                    request.getResourceId(), formKey, userId, orgId);
        }
        long now = System.currentTimeMillis();
        C comment = newComment();
        comment.setId(IDGenerator.nextStr());
        comment.setResourceId(request.getResourceId());
        comment.setParentId(request.getParentId());
        comment.setReplyToUserId(request.getReplyToUserId());
        comment.setContent(request.getContent());
        comment.setOrganizationId(orgId);
        comment.setCreateUser(userId);
        comment.setUpdateUser(userId);
        comment.setCreateTime(now);
        comment.setUpdateTime(now);
        getCommentMapper().insert(comment);
        saveMentionUsers(comment.getId(), request.getMentionedUserIds());
        updateCommentCount(request.getResourceId(), orgId);

        sendCommentNotices(resourceInfo, request.getResourceId(), request.getReplyToUserId(),
                request.getMentionedUserIds(), userId, orgId);

        // 设置日志上下文
        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceId(comment.getResourceId())
                        .resourceName(Translator.get("permission.add") + Translator.get("log.comment"))
                        .modifiedValue(Map.of("comment", comment.getContent()))
                        .build());
        return comment;
    }

    /**
     * 新增和编辑评论都按负责人、被回复人、被提及人的顺序独立发送事件。
     */
    private void sendCommentNotices(CommentResourceInfo resourceInfo, String resourceId,
            String replyToUserId, List<String> mentionedUserIds, String operator, String orgId) {
        FollowUpCommentTargetType target = getTargetType();
        if (StringUtils.isNotBlank(resourceInfo.owner())) {
            sendCommentNotice(target.getCommentEvent(), resourceId, resourceInfo, operator, orgId,
                    NoticeSendContext.builder().newValues(Map.of("owner", resourceInfo.owner())));
        }
        if (StringUtils.isNotBlank(replyToUserId)) {
            sendCommentNotice(target.getReplyEvent(), resourceId, resourceInfo, operator, orgId,
                    NoticeSendContext.builder().replyToUserId(replyToUserId));
        }
        if (CollectionUtils.isNotEmpty(mentionedUserIds)) {
            sendCommentNotice(target.getMentionEvent(), resourceId, resourceInfo, operator, orgId,
                    NoticeSendContext.builder().mentionedUserIds(mentionedUserIds));
        }
    }

    private void sendCommentNotice(String event, String resourceId, CommentResourceInfo resourceInfo,
            String operator, String orgId, NoticeSendContext.NoticeSendContextBuilder builder) {
        commonNoticeSendService.sendNoticeByConfig(builder
                .taskType(NotificationConstants.Module.FOLLOW_UP)
                .action(event)
                .operatorId(operator)
                .organizationId(orgId)
                .resourceId(resourceId)
                .resourceName(resourceInfo.name())
                .excludeSelf(true)
                .eventOnly(true)
                .build());
    }

    public C update(CommentUpdateRequest request, String userId, String orgId) {
        C comment = getAndCheckOwnComment(request.getId(), userId, orgId);
        String originContent = comment.getContent();
        comment.setContent(request.getContent());
        comment.setUpdateUser(userId);
        comment.setUpdateTime(System.currentTimeMillis());
        getCommentMapper().update(comment);
        replaceMentionUsers(comment.getId(), request.getMentionedUserIds());

        CommentResourceInfo resourceInfo = getNoticeResource(comment.getResourceId(), orgId);
        sendCommentNotices(resourceInfo, comment.getResourceId(), comment.getReplyToUserId(),
                request.getMentionedUserIds(), userId, orgId);

        // 设置日志上下文
        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceId(comment.getResourceId())
                        .resourceName(Translator.get("permission.update") + Translator.get("log.comment"))
                        .originalValue(Map.of("comment", originContent))
                        .modifiedValue(Map.of("comment", comment.getContent()))
                        .build());
        return comment;
    }

    public C delete(String id, String userId, String orgId) {
        C comment = getAndCheckOwnComment(id, userId, orgId);
        String originContent = comment.getContent();
        List<String> ids = new ArrayList<>();
        ids.add(id);

        LambdaQueryWrapper<C> childQuery = new LambdaQueryWrapper<>();
        childQuery.eq(Comment::getParentId, id);
        childQuery.eq(Comment::getOrganizationId, orgId);
        ids.addAll(getCommentMapper().selectListByLambda(childQuery).stream().map(Comment::getId).toList());

        deleteMentionUsers(ids);
        getCommentMapper().deleteByIds(ids);
        updateCommentCount(comment.getResourceId(), orgId);

        // 设置日志上下文
        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceId(comment.getResourceId())
                        .resourceName(Translator.get("permission.delete") + Translator.get("log.comment"))
                        .originalValue(Map.of("comment", originContent))
                        .build());
        return comment;
    }

    private void updateCommentCount(String resourceId, String orgId) {
        long commentCount = extCommentMapper.countByResource(getTargetType().name(), resourceId, orgId);
        updateResourceCommentCount(resourceId, orgId, commentCount);
    }

    protected CommentResourceInfo buildTargetInfo(String followType, String owner, String leadId, String customerId,
            String opportunityId) {
        if (Strings.CI.equals(followType, ModuleKey.CLUE.name())) {
            if (StringUtils.isNotBlank(leadId)) {
                Lead lead = leadMapper.selectByPrimaryKey(leadId);
                if (lead != null) {
                    return new CommentResourceInfo(owner, lead.getName());
                }
            }
        } else {
            if (StringUtils.isNotBlank(opportunityId)) {
                Opportunity opportunity = opportunityMapper.selectByPrimaryKey(opportunityId);
                if (opportunity != null) {
                    return new CommentResourceInfo(owner, opportunity.getName());
                }
            }

            Customer customer = customerMapper.selectByPrimaryKey(customerId);
            return new CommentResourceInfo(owner, customer == null ? StringUtils.EMPTY : customer.getName());
        }
        return new CommentResourceInfo(owner, StringUtils.EMPTY);
    }

    private C getComment(String id, String orgId) {
        C comment = getCommentMapper().selectByPrimaryKey(id);
        if (comment == null || !Objects.equals(comment.getOrganizationId(), orgId)) {
            throw OperationFailure.RESOURCE_NOT_FOUND.exception("follow.comment.not_found");
        }
        return comment;
    }

    private C getAndCheckOwnComment(String id, String userId, String orgId) {
        C comment = getComment(id, orgId);
        if (!Strings.CS.equals(comment.getCreateUser(), userId)) {
            throw OperationFailure.OPERATION_FORBIDDEN.exception("follow.comment.only_creator");
        }
        return comment;
    }

    private void saveMentionUsers(String commentId, List<String> userIds) {
        List<String> distinctUserIds = userIds == null ? List.of()
                : userIds.stream()
                        .filter(StringUtils::isNotBlank)
                        .distinct()
                        .toList();
        if (distinctUserIds.isEmpty()) {
            return;
        }
        List<CommentMention> mentions = distinctUserIds.stream().map(userId -> {
            CommentMention mention = new CommentMention();
            mention.setId(IDGenerator.nextStr());
            mention.setCommentId(commentId);
            mention.setUserId(userId);
            return mention;
        }).toList();
        extCommentMapper.batchInsertMentionUsers(getCommentMentionTable(), mentions);
    }

    private void replaceMentionUsers(String commentId, List<String> userIds) {
        deleteMentionUsers(List.of(commentId));
        saveMentionUsers(commentId, userIds);
    }

    private void deleteMentionUsers(List<String> commentIds) {
        if (commentIds.isEmpty()) {
            return;
        }
        extCommentMapper.deleteMentionUsers(getCommentMentionTable(), commentIds);
    }

    private void enrichMentionUsers(List<CommentResponse> comments, String orgId) {
        if (comments.isEmpty()) {
            return;
        }
        List<CommentMentionUserResponse> mentionUsers = extCommentMapper.selectMentionUsers(
                getCommentMentionTable(),
                comments.stream().map(CommentResponse::getId).toList(), orgId);
        Map<String, List<CommentMentionUserResponse>> mentionUserMap = mentionUsers.stream()
                .collect(Collectors.groupingBy(CommentMentionUserResponse::getCommentId,
                        LinkedHashMap::new, Collectors.toList()));
        comments.forEach(comment -> comment.setMentionUsers(
                mentionUserMap.getOrDefault(comment.getId(), List.of())));
    }

    protected record CommentResourceInfo(String owner, String name) {
    }
}
