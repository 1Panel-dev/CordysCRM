package cn.cordys.crm.approval.service;

import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.dto.LogDTO;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.OperationFailure;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.approval.constants.ApprovalAction;
import cn.cordys.crm.approval.constants.ApprovalAddSignType;
import cn.cordys.crm.approval.constants.ApprovalNodeTypeEnum;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.approval.constants.ApprovalTaskType;
import cn.cordys.crm.approval.constants.ApprovalTypeEnum;
import cn.cordys.crm.approval.constants.ExecuteTimingEnum;
import cn.cordys.crm.approval.constants.MultiApproverModeEnum;
import cn.cordys.crm.approval.constants.SameSubmitterActionEnum;
import cn.cordys.crm.approval.domain.ApprovalAddSignTask;
import cn.cordys.crm.approval.domain.ApprovalFlow;
import cn.cordys.crm.approval.domain.ApprovalInstance;
import cn.cordys.crm.approval.domain.ApprovalInstanceAttachment;
import cn.cordys.crm.approval.domain.ApprovalNode;
import cn.cordys.crm.approval.domain.ApprovalNodeApprover;
import cn.cordys.crm.approval.domain.ApprovalRecord;
import cn.cordys.crm.approval.domain.ApprovalResourceSnapshot;
import cn.cordys.crm.approval.domain.ApprovalReturnBackRecord;
import cn.cordys.crm.approval.domain.ApprovalTask;
import cn.cordys.crm.approval.dto.AddSignSortInfo;
import cn.cordys.crm.approval.dto.ApprovalInstanceDetail;
import cn.cordys.crm.approval.dto.ApprovalRecordNode;
import cn.cordys.crm.approval.dto.request.ApprovalActionBatchRequest;
import cn.cordys.crm.approval.dto.request.ApprovalActionRequest;
import cn.cordys.crm.approval.dto.request.ApprovalAddSignRequest;
import cn.cordys.crm.approval.dto.request.ApprovalReturnBackRequest;
import cn.cordys.crm.approval.dto.request.ApprovalRevokeRequest;
import cn.cordys.crm.approval.dto.response.ApprovalNodeApproverResponse;
import cn.cordys.crm.approval.dto.response.ApprovalNodeResponse;
import cn.cordys.crm.approval.dto.response.ApprovalResubmitNodeResponse;
import cn.cordys.crm.approval.handler.ApprovalResourceHandler;
import cn.cordys.crm.approval.mapper.ExtApprovalInstanceMapper;
import cn.cordys.crm.approval.mapper.ExtApprovalResourceSnapshotMapper;
import cn.cordys.crm.approval.mapper.ExtApprovalTaskMapper;
import cn.cordys.crm.form.domain.CustomForm;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.domain.OrganizationUser;
import cn.cordys.crm.system.domain.User;
import cn.cordys.crm.system.dto.request.UploadTransferRequest;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.notice.common.NoticeSendContext;
import cn.cordys.crm.system.service.AttachmentService;
import cn.cordys.crm.system.service.RichTextImageService;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.ibatis.session.ExecutorType;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Transactional(rollbackFor = Exception.class)
@Slf4j
public class ApprovalActionService {

    @Resource
    private ApprovalFlowService approvalFlowService;
    @Resource
    private ApprovalInstanceService approvalInstanceService;
    @Resource
    private BaseMapper<ApprovalInstance> approvalInstanceMapper;
    @Resource
    private BaseMapper<ApprovalTask> approvalTaskMapper;
    @Resource
    private BaseMapper<ApprovalAddSignTask> approvalAddSignTasMapper;
    @Resource
    private BaseMapper<ApprovalReturnBackRecord> approvalReturnBackRecordMapper;
    @Resource
    private BaseMapper<ApprovalAddSignTask> approvalAddSignTaskMapper;
    @Resource
    private BaseMapper<ApprovalNodeApprover> approvalNodeApproverMapper;
    @Resource
    private BaseMapper<ApprovalNode> approvalNodeMapper;
    @Resource
    private BaseMapper<ApprovalRecord> approvalRecordMapper;
    @Resource
    private AttachmentService attachmentService;
    @Resource
    private RichTextImageService richTextImageService;
    @Resource
    private BaseMapper<ApprovalInstanceAttachment> approvalInstanceAttachmentMapper;
    @Resource
    private ExtApprovalInstanceMapper extApprovalInstanceMapper;
    @Resource
    private LogService logService;
    @Resource
    private ExtApprovalTaskMapper extApprovalTaskMapper;
    @Resource
    private CommonNoticeSendService commonNoticeSendService;
    @Resource
    private BaseMapper<OrganizationUser> organizationUserMapper;
    @Resource
    private BaseMapper<ApprovalResourceSnapshot> approvalResourceSnapshotMapper;
    @Resource
    private ExtApprovalResourceSnapshotMapper extApprovalResourceSnapshotMapper;
    @Resource
    private BaseMapper<CustomForm> customFormMapper;

    public static final Long DEFAULT_SIGN_SORT_STEP = 100L;
    @Resource
    private SqlSessionFactory sqlSessionFactory;

    /**
     * 加签
     *
     * @param request 加签参数
     * @param userId  当前用户
     * @param orgId   当前组织
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void sign(ApprovalAddSignRequest request, String userId, String orgId) {
        ApprovalInstance instance = lockApprovingInstance(request.getId(), orgId);
        // 审批流是否允许加签
        ApprovalFlow approvalFlow = approvalFlowService.selectApprovalFlowByFormType(instance.getType(), orgId);
        if (approvalFlow == null || !approvalFlow.getAllowAddSign()) {
            throw OperationFailure.OPERATION_FORBIDDEN.exception("no.operation.permission");
        }
        // 刷新被加签任务状态 && 插入审批记录
        ApprovalTask currentTask = saveActionTask(request, ApprovalAction.SIGN, userId, orgId,
                ApprovalAddSignType.valueOf(request.getType()));
        // 加签操作的待办任务
        ApprovalTask appendActionTask = appendSignTask(request, userId, currentTask.getNodeRound());
        // 发送待办消息通知
        sendApprovalTaskNotice(List.of(appendActionTask), instance, orgId);
        ApprovalAddSignTask addSignTask = saveAddSignTask(request, appendActionTask.getId());
        // 之后加签(多人或签), 需要刷新实例当前审批节点
        if (ApprovalAddSignType.valueOf(request.getType()) == ApprovalAddSignType.AFTER
                && isMultiAnyMode(appendActionTask.getNodeId(), instance.getSubmitterId(), orgId)) {
            approvalFlowService.updateApprovalPostField(instance, currentTask.getNodeId(), ApprovalAction.APPROVE,
                    userId);
            ApprovalNodeResponse nextNode = approvalFlowService.getTaskNextNode(appendActionTask, instance, orgId);
            handleNextApprovalNode(nextNode, instance, userId, orgId);
            // 发送当前节点的抄送, 放在节点流转后, 获取最新的实例状态
            handlePreCcTasks(currentTask.getNodeId(), instance, userId, orgId);
        }
        // 保存加签附件
        if (CollectionUtils.isNotEmpty(request.getAttachmentIds())) {
            saveInstanceAttachment(request.getAttachmentIds(), request.getInstanceId(), addSignTask.getId(), userId,
                    orgId);
        }
        saveLogAndNotice(instance, userId, orgId, ApprovalAction.SIGN);
    }

    /**
     * 回退
     *
     * @param request 回退参数
     * @param userId  当前用户
     * @param orgId   当前组织
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void back(ApprovalReturnBackRequest request, String userId, String orgId) {
        ApprovalInstance instance = lockApprovingInstance(request.getId(), orgId);
        ApprovalTask currentTask = getTaskById(request.getId());
        checkActionTask(request, currentTask, userId);
        checkBackTarget(request, instance, currentTask, orgId);
        // 先保存当前操作，后续清理和新轮次创建都在同一实例锁内完成。
        saveActionTask(request, ApprovalAction.BACK, userId, orgId, null);
        // 追加退回操作的待办任务 && 保存退回记录
        backProcess(instance, request, orgId);
        ApprovalReturnBackRecord backRecord = saveBackRecord(request, instance.getId(), userId);
        // 保存退回附件
        if (CollectionUtils.isNotEmpty(request.getAttachmentIds())) {
            saveInstanceAttachment(request.getAttachmentIds(), request.getInstanceId(), backRecord.getId(), userId,
                    orgId);
        }
        saveLogAndNotice(instance, userId, orgId, ApprovalAction.BACK);
    }

    /**
     * 撤回
     *
     * @param request       撤回参数
     * @param currentUserId 当前用户
     * @param orgId         当前组织
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void revoke(ApprovalRevokeRequest request, String currentUserId, String orgId) {
        ApprovalInstance instance = lockInstance(request.getId(), orgId);
        ApprovalTask currentTask = getTaskById(request.getId());
        // 校验当前用户是否是该任务的审批人，防止越权操作
        if (!Strings.CI.equals(currentTask.getApproverId(), currentUserId)) {
            throw OperationFailure.APPROVAL_NOT_OWNER.exception("not.approval.task.owner");
        }
        if (!ApprovalStatus.APPROVING.name().equals(instance.getApprovalStatus())
                || !ApprovalStatus.APPROVED.name().equals(currentTask.getStatus())
                || ApprovalTaskType.CC.name().equals(currentTask.getType())
                || isTaskRoundInvalid(currentTask)) {
            throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
        }
        // 审批流是否允许撤回
        ApprovalFlow approvalFlow = approvalFlowService.selectApprovalFlowByFormType(instance.getType(), orgId);
        if (approvalFlow == null || !approvalFlow.getAllowWithdraw()) {
            throw OperationFailure.OPERATION_FORBIDDEN.exception("no.operation.permission");
        }
        revokeProcess(currentTask, instance, orgId);
        refreshRevokeTask(currentTask, instance, currentUserId);
        saveLogAndNotice(instance, currentUserId, orgId, ApprovalAction.REVOKE);
    }

    /**
     * 同意
     *
     * @param request       撤回参数
     * @param currentUserId 当前用户
     * @param currentOrgId  当前组织
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void approve(ApprovalActionRequest request, String currentUserId, String currentOrgId) {
        ApprovalInstance instance = lockApprovingInstance(request.getId(), currentOrgId);
        ApprovalTask currentTask = saveActionTask(request, ApprovalAction.APPROVE, currentUserId, currentOrgId, null);
        String resourceName = getResourceName(instance);
        approvedProcess(instance, currentTask, currentUserId, currentOrgId, resourceName);
        saveLogAndNotice(instance, currentUserId, currentOrgId, ApprovalAction.APPROVE, resourceName);
    }

    /**
     * 驳回
     *
     * @param request       驳回参数
     * @param currentUserId 当前用户
     * @param currentOrgId  当前组织
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void reject(ApprovalActionRequest request, String currentUserId, String currentOrgId) {
        ApprovalInstance instance = lockApprovingInstance(request.getId(), currentOrgId);
        String startNodeNumber = StringUtils.trimToNull(request.getResubmitStartNodeNumber());
        if (startNodeNumber != null) {
            checkActionTask(request, getTaskById(request.getId()), currentUserId);
            checkResubmitStartNode(instance, request.getId(), startNodeNumber, currentOrgId);
        }
        ApprovalTask currentTask = saveActionTask(request, ApprovalAction.REJECT, currentUserId, currentOrgId, null);
        // 通用更新会忽略 null，空字符串用于清除已有重审起点。
        instance.setResubmitStartNodeNumber(StringUtils.defaultString(startNodeNumber));
        // 任一审批任务驳回即驳回整个节点
        approvalInstanceService.rejectApprovalInstance(instance, currentUserId);
        ApprovalResourceService resourceService = CommonBeanFactory.getBean(ApprovalResourceService.class);
        FormKey formKey = FormKey.ofKey(instance.getType());
        if (resourceService != null) {
            resourceService.updateResourceApprovalStatus(formKey, instance.getResourceId(),
                    instance.getApprovalStatus(), currentUserId, currentOrgId);
        }
        loseCurrentNode(instance.getId(), currentTask.getNodeId());
        // 先回退业务数据, 再执行驳回后操作: 顺序反过来的话, 回退会把驳回后操作刚写进去的字段一并还原掉
        revertFromSnapshot(formKey, instance.getExecuteTime(), instance.getResourceId(), currentUserId, currentOrgId);
        approvalFlowService.updateApprovalPostField(instance, currentTask.getNodeId(), ApprovalAction.REJECT,
                currentUserId);

        // 日志 && 通知
        saveLogAndNotice(instance, currentUserId, currentOrgId, ApprovalAction.REJECT);
    }

    /**
     * 审批驳回/撤回时，从快照还原业务数据
     *
     * @param formKey    表单类型
     * @param resourceId 资源ID
     * @param userId     操作人ID
     * @param orgId      组织ID
     */
    public void revertFromSnapshot(FormKey formKey, String executeTime, String resourceId, String userId,
            String orgId) {
        if (!Strings.CS.contains(executeTime, ExecuteTimingEnum.UPDATE.name())) {
            // 编辑才需要回退
            return;
        }

        ApprovalResourceHandler handler = ApprovalResourceService.resolveApprovalHandler(formKey);
        if (handler == null) {
            return;
        }
        ApprovalResourceSnapshot snapshot = extApprovalResourceSnapshotMapper.selectByResourceId(resourceId);
        if (snapshot == null) {
            return;
        }
        handler.revertToSnapshot(resourceId, userId, orgId, snapshot.getSnapshotData());
        String currentSnapshotData = handler.getPreUpdateSnapshotData(resourceId, userId, orgId);
        // 回退成功后清理快照
        approvalResourceSnapshotMapper.deleteByPrimaryKey(snapshot.getId());
        richTextImageService.removeSnapshot(orgId, snapshot.getId());
        attachmentService.cleanupSnapshotAttachments(snapshot, currentSnapshotData, orgId, userId);
    }

    /**
     * 批量同意
     *
     * @param request        请求参数
     * @param userId         用户ID
     * @param organizationId 组织ID
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void batchApprove(ApprovalActionBatchRequest request, String userId, String organizationId) {
        List<ApprovalTask> approvalTasks = approvalTaskMapper.selectByIds(request.getIds());
        // 批量按固定顺序取得实例锁，避免不同批次反向持锁。
        approvalTasks.stream()
                .sorted(Comparator.comparing(ApprovalTask::getInstanceId).thenComparing(ApprovalTask::getId))
                .forEach(approvalTask -> approve(
                        ApprovalActionRequest.builder().id(approvalTask.getId())
                                .instanceId(approvalTask.getInstanceId())
                                .nodeId(approvalTask.getNodeId()).approverId(approvalTask.getApproverId())
                                .comment(request.getComment()).attachmentIds(request.getAttachmentIds())
                                .build(),
                        userId, organizationId));
    }

    /**
     * 批量驳回
     *
     * @param request 请求参数
     * @param userId  当前用户ID
     * @param orgId   当前组织ID
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public void batchReject(ApprovalActionBatchRequest request, String userId, String orgId) {
        List<ApprovalTask> approvalTasks = approvalTaskMapper.selectByIds(request.getIds());
        Set<String> rejectedInstances = new HashSet<>();
        approvalTasks.stream()
                .sorted(Comparator.comparing(ApprovalTask::getInstanceId).thenComparing(ApprovalTask::getId))
                .forEach(approvalTask -> {
                    // 同一实例可能同时选中普通审批和加签任务，只需驳回一次。
                    if (rejectedInstances.add(approvalTask.getInstanceId())) {
                        reject(ApprovalActionRequest.builder().id(approvalTask.getId())
                                .nodeId(approvalTask.getNodeId()).instanceId(approvalTask.getInstanceId())
                                .approverId(approvalTask.getApproverId()).comment(request.getComment())
                                .attachmentIds(request.getAttachmentIds()).build(), userId, orgId);
                    }
                });
    }

    /**
     * 保存加签任务的信息
     *
     * @param request 加签参数
     */
    private ApprovalAddSignTask saveAddSignTask(ApprovalAddSignRequest request, String taskId) {
        // 计算加签信息
        AddSignSortInfo signSortInfo = calculateAddSignSort(request.getId(), request.getType());
        ApprovalAddSignTask approvalAddSignTask = new ApprovalAddSignTask();
        approvalAddSignTask.setId(IDGenerator.nextStr());
        approvalAddSignTask.setTaskId(taskId);
        approvalAddSignTask.setSignTaskId(request.getId());
        approvalAddSignTask.setType(request.getType());
        approvalAddSignTask.setComment(request.getComment());
        // 设置扩展字段
        approvalAddSignTask.setRootTaskId(signSortInfo.getRootTaskId());
        approvalAddSignTask.setSort(signSortInfo.getSort());
        approvalAddSignTasMapper.insert(approvalAddSignTask);
        return approvalAddSignTask;
    }

    /**
     * 保存执行附件信息
     *
     * @param attachmentIds 附件ID集合
     * @param instanceId    实例ID
     * @param elementId     节点ID
     * @param userId        当前用户
     * @param orgId         当前组织
     */
    private void saveInstanceAttachment(List<String> attachmentIds, String instanceId, String elementId, String userId,
            String orgId) {
        ApprovalInstance instance = approvalInstanceMapper.selectByPrimaryKey(instanceId);
        // 转存成功后再保存关联，两类记录均随审批事务提交。
        UploadTransferRequest transferRequest = new UploadTransferRequest(orgId, instance.getResourceId(), userId,
                attachmentIds);
        List<String> savedAttachmentIds = attachmentService.appendTemp(transferRequest);
        savedAttachmentIds.forEach(attachmentId -> {
            ApprovalInstanceAttachment attachment = new ApprovalInstanceAttachment();
            attachment.setId(IDGenerator.nextStr());
            attachment.setInstanceId(instanceId);
            attachment.setElementId(elementId);
            attachment.setAttachmentId(attachmentId);
            approvalInstanceAttachmentMapper.insert(attachment);
        });
    }

    /**
     * 追加加签操作的待办任务
     *
     * @param request 加签参数
     * @param userId  当前用户
     */
    private ApprovalTask appendSignTask(ApprovalAddSignRequest request, String userId, int round) {
        ApprovalTask approvalTask = new ApprovalTask();
        BeanUtils.copyBean(approvalTask, request);
        approvalTask.setId(IDGenerator.nextStr());
        approvalTask.setNodeId(request.getNodeId());
        approvalTask.setApproverId(request.getSignApprover());
        approvalTask.setNodeRound(round);
        approvalTask.setCreateTime(System.currentTimeMillis());
        approvalTask.setUpdateTime(System.currentTimeMillis());
        approvalTask.setCreateUser(userId);
        approvalTask.setUpdateUser(userId);
        approvalTask.setStatus(ApprovalStatus.APPROVING.name());
        approvalTask.setType(ApprovalTaskType.SN.name());
        approvalTaskMapper.insert(approvalTask);
        return approvalTask;
    }

    /**
     * 追加退回操作的待办任务
     *
     * @param backRequest  退回参数
     * @param userId       当前用户
     * @param currentOrgId 当前组织ID
     */
    private void appendBackTasks(ApprovalReturnBackRequest backRequest, ApprovalInstance instance, String userId,
            String currentOrgId) {
        String returnToNodeId = backRequest.getReturnToFlowNodeId();
        ApprovalNodeApprover approvalNodeApprover = approvalNodeApproverMapper.selectByPrimaryKey(returnToNodeId);
        if (approvalNodeApprover != null && Strings.CI.equalsAny(approvalNodeApprover.getApprovalType(),
                ApprovalTypeEnum.AUTO_PASS.name(), ApprovalTypeEnum.AUTO_REJECT.name())) {
            throw OperationFailure.APPROVAL_RETURN_FORBIDDEN.exception("no.back.auto.approval");
        }
        if (StringUtils.isNotBlank(backRequest.getReturnToTaskId())) {
            appendBackSignTasks(backRequest, instance, userId, currentOrgId);
            return;
        }
        List<String> approvers = approvalFlowService.getCurrentNodeApproverList(instance, returnToNodeId, currentOrgId);
        List<ApprovalTask> approvalTasks = getNodeApproverTasks(returnToNodeId, approvers, List.of(),
                SameSubmitterActionEnum.valueOf(approvalNodeApprover.getSameSubmitterAction()),
                MultiApproverModeEnum.valueOf(approvalNodeApprover.getMultiApproverMode()),
                instance, userId, ApprovalTaskType.NL.name(), currentOrgId);
        if (CollectionUtils.isNotEmpty(approvalTasks)) {
            approvalTaskMapper.batchInsert(approvalTasks);
            if (approvalTasks.stream().allMatch(task -> ApprovalStatus.AUTO_APPROVED.name().equals(task.getStatus()))) {
                approvedProcess(instance, approvalTasks.getLast(), userId, currentOrgId, getResourceName(instance));
            } else {
                sendApprovalTaskNotice(approvalTasks, instance, currentOrgId);
            }
        }
    }

    /**
     * 追加退回至加签节点的待办任务
     */
    private void appendBackSignTasks(ApprovalReturnBackRequest backRequest, ApprovalInstance instance, String userId,
            String currentOrgId) {
        String returnToNodeId = backRequest.getReturnToFlowNodeId();
        ApprovalTask oldSignTask = approvalTaskMapper.selectByPrimaryKey(backRequest.getReturnToTaskId());
        ApprovalAddSignTask signCriteria = new ApprovalAddSignTask();
        signCriteria.setTaskId(backRequest.getReturnToTaskId());
        ApprovalAddSignTask targetSign = approvalAddSignTaskMapper.selectOne(signCriteria);
        ApprovalTask oldRootTask = targetSign == null ? null
                : approvalTaskMapper.selectByPrimaryKey(targetSign.getRootTaskId());
        if (oldSignTask == null || oldRootTask == null || targetSign == null
                || !Strings.CI.equals(oldSignTask.getType(), ApprovalTaskType.SN.name())
                || !Strings.CI.equals(oldSignTask.getInstanceId(), instance.getId())
                || !Strings.CI.equals(oldRootTask.getInstanceId(), instance.getId())
                || !Strings.CI.equals(oldSignTask.getNodeId(), returnToNodeId)
                || !Strings.CI.equals(oldRootTask.getNodeId(), returnToNodeId)) {
            throw OperationFailure.APPROVAL_RETURN_FORBIDDEN.exception("no.back.approval");
        }

        LambdaQueryWrapper<ApprovalAddSignTask> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(ApprovalAddSignTask::getRootTaskId, oldRootTask.getId())
                .orderByAsc(ApprovalAddSignTask::getSort);
        List<ApprovalAddSignTask> signTasks = approvalAddSignTaskMapper.selectListByLambda(queryWrapper);
        ApprovalAddSignTask lastBeforeRoot = signTasks.stream()
                .filter(sign -> Strings.CI.equals(sign.getSignTaskId(), oldRootTask.getId())
                        && ApprovalAddSignType.valueOf(sign.getType()) == ApprovalAddSignType.BEFORE)
                .reduce((first, second) -> second)
                .orElse(null);
        boolean rootWaitApproval = lastBeforeRoot != null && targetSign.getSort() <= lastBeforeRoot.getSort();
        Integer nextRound = extApprovalInstanceMapper.getNextNodeRound(instance.getId(), returnToNodeId);
        long createTime = System.currentTimeMillis();

        ApprovalTask newRootTask = BeanUtils.copyBean(new ApprovalTask(), oldRootTask);
        newRootTask.setId(IDGenerator.nextStr());
        newRootTask.setNodeRound(nextRound);
        newRootTask.setCreateTime(createTime);
        newRootTask.setUpdateTime(createTime);
        newRootTask.setCreateUser(userId);
        newRootTask.setUpdateUser(userId);
        if (rootWaitApproval) {
            newRootTask.setAction(null);
            newRootTask.setStatus(ApprovalStatus.PENDING.name());
        }

        ApprovalTask newSignTask = copyEmptyTask(oldSignTask);
        newSignTask.setNodeRound(nextRound);
        newSignTask.setCreateTime(createTime + 1);
        newSignTask.setUpdateTime(createTime + 1);
        newSignTask.setCreateUser(userId);
        newSignTask.setUpdateUser(userId);
        approvalTaskMapper.batchInsert(List.of(newRootTask, newSignTask));

        targetSign.setTaskId(newSignTask.getId());
        approvalAddSignTaskMapper.updateById(targetSign);
        extApprovalTaskMapper.moveAddSignRoot(oldRootTask.getId(), newRootTask.getId());
        extApprovalTaskMapper.updateRootNext(oldRootTask.getId(), newRootTask.getId());
        extApprovalTaskMapper.updateRootNext(oldSignTask.getId(), newSignTask.getId());
        sendApprovalTaskNotice(List.of(newSignTask), instance, currentOrgId);
    }

    /**
     * 保存退回节点信息
     *
     * @param request 退回参数
     * @param userId  当前用户ID
     * @return 退回节点信息
     */
    private ApprovalReturnBackRecord saveBackRecord(ApprovalReturnBackRequest request, String instanceId,
            String userId) {
        ApprovalReturnBackRecord backRecord = new ApprovalReturnBackRecord();
        backRecord.setId(IDGenerator.nextStr());
        backRecord.setInstanceId(instanceId);
        backRecord.setTaskId(request.getId());
        backRecord.setReturnToNodeId(request.getReturnToNodeId());
        backRecord.setReturnReason(request.getComment());
        backRecord.setReturnUserId(userId);
        // 每个审批实例, 只保留最新的一条退回节点记录
        approvalReturnBackRecordMapper.deleteByLambda(new LambdaQueryWrapper<ApprovalReturnBackRecord>()
                .eq(ApprovalReturnBackRecord::getInstanceId, instanceId)
                .eq(ApprovalReturnBackRecord::getReturnToNodeId, request.getReturnToNodeId()));
        approvalReturnBackRecordMapper.insert(backRecord);
        return backRecord;
    }

    /**
     * 保存审批记录信息 (附件)
     *
     * @param currentTask   当前执行任务
     * @param comment       评论意见
     * @param attachmentIds 附件ID集合
     * @param currentUserId 当前操作人
     */
    private void saveApprovalRecord(ApprovalTask currentTask, String comment, List<String> attachmentIds,
            String currentUserId, String orgId) {
        List<ApprovalRecord> records = approvalRecordMapper.selectListByLambda(
                new LambdaQueryWrapper<ApprovalRecord>().eq(ApprovalRecord::getInstanceId, currentTask.getInstanceId())
                        .eq(ApprovalRecord::getTaskId, currentTask.getId())
                        .eq(ApprovalRecord::getNodeRound, currentTask.getNodeRound())
                        .eq(ApprovalRecord::getNodeId, currentTask.getNodeId()));
        if (CollectionUtils.isNotEmpty(records)) {
            // 撤回的任务已经产生执行记录
            if (StringUtils.isBlank(comment) && CollectionUtils.isEmpty(attachmentIds)) {
                return;
            }
            // 如果产生了新的附件和意见, 清理掉
            approvalRecordMapper.deleteByIds(records.stream().map(ApprovalRecord::getId).toList());
        }
        ApprovalRecord record = new ApprovalRecord();
        record.setId(IDGenerator.nextStr());
        record.setInstanceId(currentTask.getInstanceId());
        record.setTaskId(currentTask.getId());
        record.setNodeRound(currentTask.getNodeRound());
        record.setNodeId(currentTask.getNodeId());
        record.setComment(comment);
        record.setCreateTime(System.currentTimeMillis());
        record.setCreateUser(currentUserId);
        record.setUpdateTime(System.currentTimeMillis());
        record.setUpdateUser(currentUserId);
        approvalRecordMapper.insert(record);
        if (CollectionUtils.isNotEmpty(attachmentIds)) {
            saveInstanceAttachment(attachmentIds, currentTask.getInstanceId(), record.getId(), currentUserId, orgId);
        }
    }

    /**
     * 根据任务ID获取审批任务
     *
     * @param taskId 任务ID
     * @return 审批任务
     */
    private ApprovalTask getTaskById(String taskId) {
        ApprovalTask currentTask = approvalTaskMapper.selectByPrimaryKey(taskId);
        if (currentTask == null) {
            throw GenericException.withReason(OperationFailure.RESOURCE_NOT_FOUND, "审批任务不存在!");
        }
        return currentTask;
    }

    private ApprovalInstance lockInstance(String taskId, String orgId) {
        // 先锁实例，再处理任务；读已提交可避免批量审批沿用等待锁前的旧快照。
        ApprovalInstance instance = extApprovalInstanceMapper.selectByTaskIdForUpdate(taskId, orgId);
        if (instance == null) {
            throw GenericException.withReason(OperationFailure.RESOURCE_NOT_FOUND, "审批任务不存在!");
        }
        return instance;
    }

    private ApprovalInstance lockApprovingInstance(String taskId, String orgId) {
        ApprovalInstance instance = lockInstance(taskId, orgId);
        ApprovalTask task = getTaskById(taskId);
        if (!ApprovalStatus.APPROVING.name().equals(instance.getApprovalStatus())
                || !Strings.CS.equals(task.getNodeId(), instance.getCurrentNodeId())
                || isTaskRoundInvalid(task)) {
            throw OperationFailure.APPROVAL_ALREADY_PROCESSED.exception("approval.task.already.processed");
        }
        return instance;
    }

    private boolean isTaskRoundInvalid(ApprovalTask task) {
        Integer round = task.getNodeRound();
        return round == null || round < 0
                || !round.equals(extApprovalInstanceMapper.getNodeRound(task.getInstanceId(), task.getNodeId()));
    }

    private void checkActionTask(ApprovalActionRequest request, ApprovalTask task, String userId) {
        if (!Strings.CI.equals(task.getApproverId(), userId)
                || !Objects.equals(request.getInstanceId(), task.getInstanceId())
                || !Objects.equals(request.getNodeId(), task.getNodeId())
                || !Strings.CI.equals(request.getApproverId(), task.getApproverId())) {
            throw OperationFailure.APPROVAL_NOT_OWNER.exception("not.approval.task.owner");
        }
        if (!ApprovalStatus.APPROVING.name().equals(task.getStatus())
                || ApprovalTaskType.CC.name().equals(task.getType())) {
            throw OperationFailure.APPROVAL_ALREADY_PROCESSED.exception("approval.task.already.processed");
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public List<ApprovalResubmitNodeResponse> getResubmitNodes(String taskId, String userId, String orgId) {
        ApprovalInstance instance = lockApprovingInstance(taskId, orgId);
        ApprovalTask task = getTaskById(taskId);
        if (StringUtils.isBlank(userId) || !Strings.CI.equals(task.getApproverId(), userId)) {
            throw OperationFailure.APPROVAL_NOT_OWNER.exception("not.approval.task.owner");
        }
        if (!ApprovalStatus.APPROVING.name().equals(task.getStatus())
                || ApprovalTaskType.CC.name().equals(task.getType())) {
            throw OperationFailure.APPROVAL_ALREADY_PROCESSED.exception("approval.task.already.processed");
        }
        return buildResubmitNodes(instance, taskId, orgId);
    }

    private void checkResubmitStartNode(ApprovalInstance instance, String taskId, String number, String orgId) {
        if (buildResubmitNodes(instance, taskId, orgId).stream()
                .noneMatch(node -> Objects.equals(number, node.getNodeNumber()))) {
            throw new GenericException(Translator.get("approval.resubmit.node.invalid"));
        }
    }

    private List<ApprovalResubmitNodeResponse> buildResubmitNodes(ApprovalInstance instance, String taskId,
            String orgId) {
        // 按实际执行顺序校验；当前加签允许映射宿主，历史加签行不能作为候选。
        ApprovalInstanceDetail detail = approvalInstanceService.getHistoricalApprovalInstanceDetail(
                BeanUtils.copyBean(new ApprovalInstance(), instance), orgId);
        Map<String, ApprovalResubmitNodeResponse> nodes = new LinkedHashMap<>();
        nodes.put("", new ApprovalResubmitNodeResponse("", detail.getSubmitter()));
        for (ApprovalRecordNode node : detail.getNodes()) {
            boolean current = CollectionUtils.isNotEmpty(node.getTaskNodes()) && node.getTaskNodes().stream()
                    .anyMatch(task -> Objects.equals(task.getTaskId(), taskId));
            if (!node.isEndNode() && StringUtils.isNotBlank(node.getNodeNumber())
                    && (current || !node.getNodeId().contains(ApprovalInstanceService.SIGN_SPILT))) {
                nodes.putIfAbsent(node.getNodeNumber(),
                        new ApprovalResubmitNodeResponse(node.getNodeNumber(), node.getNodeName()));
            }
            if (current) {
                return List.copyOf(nodes.values());
            }
        }
        throw new GenericException(Translator.get("approval.resubmit.node.invalid"));
    }

    private void checkBackTarget(ApprovalReturnBackRequest request, ApprovalInstance instance, ApprovalTask currentTask,
            String orgId) {
        ApprovalNode target = approvalNodeMapper.selectByPrimaryKey(request.getReturnToFlowNodeId());
        if (target == null || !Objects.equals(target.getFlowVersionId(), instance.getFlowVersionId())
                || !ApprovalNodeTypeEnum.APPROVER.name().equals(target.getNodeType())) {
            throw OperationFailure.APPROVAL_RETURN_FORBIDDEN.exception("no.back.approval");
        }
        // 沿用详情中的实际执行顺序，兼容同一真实节点内的前置加签；详情会改写展示节点，必须使用副本。
        ApprovalInstanceDetail detail = approvalInstanceService.getApprovalInstanceDetail(
                BeanUtils.copyBean(new ApprovalInstance(), instance), orgId);
        boolean precedingTarget = false;
        for (ApprovalRecordNode node : detail.getNodes()) {
            if (CollectionUtils.isNotEmpty(node.getTaskNodes()) && node.getTaskNodes().stream()
                    .anyMatch(task -> Objects.equals(task.getTaskId(), currentTask.getId()))) {
                if (precedingTarget) {
                    return;
                }
                break;
            }
            if (Objects.equals(node.getNodeId(), request.getReturnToNodeId())) {
                precedingTarget = request.getReturnToNodeId().contains(ApprovalInstanceService.SIGN_SPILT)
                        ? CollectionUtils.isNotEmpty(node.getTaskNodes()) && node.getTaskNodes().stream().anyMatch(task ->
                                Objects.equals(task.getTaskId(), request.getReturnToTaskId()))
                        : StringUtils.isBlank(request.getReturnToTaskId());
            }
        }
        throw OperationFailure.APPROVAL_RETURN_FORBIDDEN.exception("no.back.approval");
    }

    /**
     * 同意操作执行
     *
     * @param currentTask   当前任务
     * @param currentUserId 当前用户ID
     * @param currentOrgId  当前组织ID
     */
    private void approvedProcess(ApprovalInstance instance, ApprovalTask currentTask, String currentUserId,
            String currentOrgId, String resourceName) {
        // 加签类型的待办任务
        appendProcessSignTask(instance, currentTask, currentOrgId);
        // 多人依次审批类型的待办
        List<ApprovalTask> multiSeqApprovalTasks = new ArrayList<>();
        ApprovalNodeApprover nodeApprover = getNodeApprover(currentTask.getNodeId());
        if (MultiApproverModeEnum.valueOf(nodeApprover.getMultiApproverMode()) == MultiApproverModeEnum.SEQUENTIAL) {
            // 依次审批, 如果存在审批中任务(加签生成的)则跳过
            LambdaQueryWrapper<ApprovalTask> queryWrapper = new LambdaQueryWrapper<>();
            queryWrapper.eq(ApprovalTask::getNodeId, currentTask.getNodeId())
                    .eq(ApprovalTask::getInstanceId, currentTask.getInstanceId())
                    .eq(ApprovalTask::getNodeRound, currentTask.getNodeRound())
                    .eq(ApprovalTask::getStatus, ApprovalStatus.APPROVING.name())
                    .nq(ApprovalTask::getType, ApprovalTaskType.CC);
            List<ApprovalTask> approvingTasks = approvalTaskMapper.selectListByLambda(queryWrapper);
            if (approvingTasks.isEmpty()) {
                List<String> autoSkipUserIds = approvalFlowService.getFlowAutoSkipUser(instance,
                        currentTask.getNodeId(), List.of(currentTask.getApproverId()));
                SameSubmitterActionEnum sameAction = SameSubmitterActionEnum
                        .valueOf(nodeApprover.getSameSubmitterAction());
                String sameSubmitterComment = sameAction == SameSubmitterActionEnum.ASSIGN_SUPERIOR
                        ? "审批人与提交人为同一人时, 直属上级为空, 自动通过"
                        : "审批人与提交人为同一人时, 自动同意跳过";
                // 如果依次审批的节点存在跳过的情况, 一直往后取
                int seq = 0;
                String nextSeqUserId = getMultiSeqAfterOne(currentTask.getNodeId(), currentTask.getInstanceId(),
                        currentOrgId, seq);
                while (StringUtils.isNotBlank(nextSeqUserId)) {
                    ApprovalTask nextTask = buildTask(currentTask.getNodeId(), currentTask.getInstanceId(),
                            nextSeqUserId, ApprovalTaskType.NL.name(), currentUserId, currentTask.getNodeRound(), seq);
                    boolean autoSkip = autoSkipUserIds.contains(nextSeqUserId);
                    // 有直属上级的提交人已替换为上级，仍在名单中的提交人按无上级自动跳过。
                    boolean sameSubmitterSkip = sameAction != SameSubmitterActionEnum.ALLOW
                            && Strings.CI.equals(nextSeqUserId, instance.getSubmitterId());
                    if (autoSkip || sameSubmitterSkip) {
                        // 自动同意 (重复审批跳过, 提审人相同跳过)
                        nextTask.setAction(ApprovalAction.APPROVE.name());
                        nextTask.setStatus(ApprovalStatus.AUTO_APPROVED.name());
                        approvalFlowService.saveAutoRecord(instance, currentTask.getNodeId(),
                                ApprovalStatus.AUTO_APPROVED,
                                autoSkipUserIds.contains(nextSeqUserId) ? "审批人重复出现, 后续节点自动通过" : sameSubmitterComment,
                                nextTask.getId(), null, false, nextTask.getNodeRound(), currentOrgId);
                        seq++;
                        nextSeqUserId = getMultiSeqAfterOne(currentTask.getNodeId(), currentTask.getInstanceId(),
                                currentOrgId, seq);
                    } else {
                        nextSeqUserId = null;
                    }
                    multiSeqApprovalTasks.add(nextTask);
                }
            }
        }
        if (CollectionUtils.isNotEmpty(multiSeqApprovalTasks)) {
            approvalTaskMapper.batchInsert(multiSeqApprovalTasks);
            // 发送待办消息通知
            sendApprovalTaskNotice(multiSeqApprovalTasks, instance, currentOrgId);
        }

        // 单人节点不应用或签规则，前加签通过后仍需等待原审批人。
        boolean multiApprover = approvalFlowService.isCurrentNodeMultiApprover(currentTask.getNodeId(),
                instance.getSubmitterId(), currentOrgId);
        if (multiApprover
                ? isCurrentMultiNodeApproved(currentTask.getNodeId(), currentTask.getInstanceId(),
                        currentTask.getNodeRound())
                : isCurrentSingleNodeApproved(currentTask.getNodeId(), currentTask.getInstanceId(),
                        instance.getSubmitterId(), currentOrgId, currentTask.getNodeRound())) {
            approvalFlowService.updateApprovalPostField(instance, currentTask.getNodeId(), ApprovalAction.APPROVE,
                    currentUserId);
            // 单人审批或者多人审批但节点流转通过
            ApprovalNodeResponse nextNode = approvalFlowService.getTaskNextNode(currentTask, instance, currentOrgId);
            handleNextApprovalNode(nextNode, instance, currentUserId, currentOrgId);
            // 发送当前节点的抄送, 放在节点流转后, 获取最新的实例状态
            handlePreCcTasks(currentTask.getNodeId(), instance, currentUserId, currentOrgId, resourceName);
            // 多人或签, 移除审批中的任务
            loseCurrentNode(instance.getId(), currentTask.getNodeId());
        }
    }

    /**
     * 加签操作导致的后续待办任务
     *
     * @param currentTask 当前节点任务
     */
    private void appendProcessSignTask(ApprovalInstance instance, ApprovalTask currentTask, String currentOrgId) {
        if (Strings.CI.equals(currentTask.getType(), ApprovalTaskType.SN.name())) {
            // 加签任务执行, 需要获取同一加签链路的下一个待办任务
            ApprovalTask nextTask = getNextAddSignTask(currentTask.getId());
            if (nextTask != null) {
                nextTask.setCreateTime(nextTask.getCreateTime() + 1);
                nextTask.setUpdateTime(System.currentTimeMillis());
                approvalTaskMapper.insert(nextTask);
                sendApprovalTaskNotice(List.of(nextTask), instance, currentOrgId);
            }
        }
    }

    /**
     * 执行审批任务
     *
     * @param request       执行参数
     * @param action        执行操作
     * @param currentUserId 当前用户ID
     * @return 执行任务
     */
    private ApprovalTask saveActionTask(ApprovalActionRequest request, ApprovalAction action, String currentUserId,
            String currentOrgId, ApprovalAddSignType signType) {
        // 保存执行的任务及记录
        ApprovalTask currentTask = getTaskById(request.getId());
        checkActionTask(request, currentTask, currentUserId);
        boolean completesTask = action == ApprovalAction.APPROVE || action == ApprovalAction.REJECT;
        switch (action) {
        case APPROVE -> {
            currentTask.setAction(ApprovalAction.APPROVE.name());
            currentTask.setStatus(ApprovalStatus.APPROVED.name());
        }
        case REJECT -> {
            currentTask.setAction(ApprovalAction.REJECT.name());
            currentTask.setStatus(ApprovalStatus.UNAPPROVED.name());
        }
        case BACK -> {
            currentTask.setStatus(ApprovalStatus.PENDING.name());
            currentTask.setAction(ApprovalAction.BACK.name());
        }
        case SIGN -> {
            if (signType == ApprovalAddSignType.BEFORE) {
                currentTask.setStatus(ApprovalStatus.PENDING.name());
                currentTask.setAction(ApprovalAction.SIGN.name());
            } else {
                currentTask.setAction(ApprovalAction.APPROVE.name());
                currentTask.setStatus(ApprovalStatus.APPROVED.name());
            }
        }
        default -> {
        }
        }
        currentTask.setUpdateUser(currentUserId);
        currentTask.setUpdateTime(System.currentTimeMillis());
        if (completesTask) {
            // 数据库原子校验任务状态，避免同意或驳回重复执行。
            int updated = action == ApprovalAction.APPROVE
                    ? extApprovalTaskMapper.approvePendingTask(currentTask)
                    : extApprovalTaskMapper.rejectPendingTask(currentTask);
            if (updated != 1) {
                throw OperationFailure.APPROVAL_ALREADY_PROCESSED.exception("approval.task.already.processed");
            }
        } else {
            approvalTaskMapper.updateById(currentTask);
        }

        // 退回, 之前加签操作不产生执行记录
        if (action != ApprovalAction.BACK && signType != ApprovalAddSignType.BEFORE) {
            saveApprovalRecord(currentTask, request.getComment(), request.getAttachmentIds(), currentUserId,
                    currentOrgId);
        }
        return currentTask;
    }

    /**
     * 获取审批节点
     *
     * @param nodeId 节点ID
     * @return 审批节点
     */
    private ApprovalNodeApprover getNodeApprover(String nodeId) {
        return approvalNodeApproverMapper.selectByPrimaryKey(nodeId);
    }

    /**
     * 判断当前节点是否为多人或签
     *
     * @param nodeId 当前节点ID
     * @return 是否为多人或签
     */
    private boolean isMultiAnyMode(String nodeId, String userId, String orgId) {
        boolean multi = approvalFlowService.isCurrentNodeMultiApprover(nodeId, userId, orgId);
        ApprovalNodeApprover nodeApprover = getNodeApprover(nodeId);
        return multi && Strings.CI.equals(nodeApprover.getMultiApproverMode(), MultiApproverModeEnum.ANY.name());
    }

    /**
     * 加签时计算排序和链路信息
     *
     * @param sourceTaskId 被加签的任务ID（即当前用户的任务ID）
     * @param addSignType  加签方式 BEFORE / AFTER
     * @return 包含 rootTaskId, sort 的计算结果
     */
    private AddSignSortInfo calculateAddSignSort(String sourceTaskId, String addSignType) {
        ApprovalAddSignTask signCriteria = new ApprovalAddSignTask();
        signCriteria.setTaskId(sourceTaskId);
        ApprovalAddSignTask sourceAddSignTask = approvalAddSignTaskMapper.selectOne(signCriteria);
        String rootTaskId = sourceAddSignTask == null ? sourceTaskId : sourceAddSignTask.getRootTaskId();
        LambdaQueryWrapper<ApprovalAddSignTask> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(ApprovalAddSignTask::getRootTaskId, rootTaskId).orderByAsc(ApprovalAddSignTask::getSort);
        queryWrapper.orderByAsc(ApprovalAddSignTask::getId);
        List<ApprovalAddSignTask> signTasks = approvalAddSignTaskMapper.selectListByLambda(queryWrapper);
        int insertIndex = signTasks.size();
        if (sourceAddSignTask != null) {
            for (int i = 0; i < signTasks.size(); i++) {
                if (Objects.equals(signTasks.get(i).getTaskId(), sourceTaskId)) {
                    insertIndex = i + (ApprovalAddSignType.BEFORE.name().equalsIgnoreCase(addSignType) ? 0 : 1);
                    break;
                }
            }
        }
        // ponytail: 每次加签按链长重排；长链写入成为瓶颈时再使用间隔排序。
        for (int i = 0; i < signTasks.size(); i++) {
            ApprovalAddSignTask signTask = signTasks.get(i);
            long sort = DEFAULT_SIGN_SORT_STEP * (i < insertIndex ? i + 1L : i + 2L);
            if (!Objects.equals(signTask.getSort(), sort)) {
                signTask.setSort(sort);
                approvalAddSignTaskMapper.updateById(signTask);
            }
        }
        return AddSignSortInfo.builder().rootTaskId(rootTaskId)
                .sort(DEFAULT_SIGN_SORT_STEP * (insertIndex + 1L)).build();
    }

    /**
     * 获取当前加签任务的下一个待办任务 (同一加签链路)
     *
     * @param currentTaskId 当前加签任务ID
     * @return 下一个待办任务
     */
    private ApprovalTask getNextAddSignTask(String currentTaskId) {
        // 1. 查询当前任务的加签记录
        ApprovalAddSignTask currentAddSign = new ApprovalAddSignTask();
        currentAddSign.setTaskId(currentTaskId);
        currentAddSign = approvalAddSignTaskMapper.selectOne(currentAddSign);

        if (currentAddSign == null) {
            return null;
        }

        ApprovalTask currentTask = approvalTaskMapper.selectByPrimaryKey(currentTaskId);
        String rootTaskId = currentAddSign.getRootTaskId();
        Long currentSort = currentAddSign.getSort();
        // 2. 查询同一个根任务节点下，sort比当前任务大的记录
        LambdaQueryWrapper<ApprovalAddSignTask> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(ApprovalAddSignTask::getRootTaskId, rootTaskId)
                .gt(ApprovalAddSignTask::getSort, currentSort)
                .orderByAsc(ApprovalAddSignTask::getSort);
        List<ApprovalAddSignTask> signTasks = approvalAddSignTaskMapper.selectListByLambda(queryWrapper);

        if (CollectionUtils.isNotEmpty(signTasks)) {
            // 下一个加签节点 (断开, 指向新的任务节点)
            ApprovalAddSignTask nextAddSignTask = signTasks.getFirst();
            ApprovalTask oldTask = approvalTaskMapper.selectByPrimaryKey(nextAddSignTask.getTaskId());
            ApprovalTask newTask = copyEmptyTask(oldTask);
            newTask.setNodeRound(currentTask.getNodeRound());
            nextAddSignTask.setTaskId(newTask.getId());
            approvalAddSignTaskMapper.updateById(nextAddSignTask);
            extApprovalTaskMapper.updateRootNext(oldTask.getId(), newTask.getId());
            return newTask;
        }

        // 4. 没有下一个加签任务了，返回根任务（原始流程节点的任务）
        ApprovalTask rootTask = approvalTaskMapper.selectByPrimaryKey(currentAddSign.getRootTaskId());
        if (ApprovalStatus.valueOf(rootTask.getStatus()) == ApprovalStatus.PENDING) {
            ApprovalTask copyRoot = copyEmptyTask(rootTask);
            extApprovalTaskMapper.moveAddSignRoot(rootTask.getId(), copyRoot.getId());
            extApprovalTaskMapper.updateRootNext(rootTask.getId(), copyRoot.getId());
            return copyRoot;
        }
        return null;
    }

    /**
     * 复制新加签待办任务
     *
     * @param old 旧加签任务
     * @return 新待办任务
     */
    private ApprovalTask copyEmptyTask(ApprovalTask old) {
        ApprovalTask newTask = BeanUtils.copyBean(new ApprovalTask(), old);
        newTask.setId(IDGenerator.nextStr());
        newTask.setAction(null);
        newTask.setStatus(ApprovalStatus.APPROVING.name());
        return newTask;
    }

    /**
     * 获取多人依次审批后续审批人
     *
     * @param nodeId       节点ID
     * @param instanceId   实例ID
     * @param currentOrgId 组织ID
     * @param next         后续位次 (从0开始, 0为下一个)
     * @return 后续审批人
     */
    public String getMultiSeqAfterOne(String nodeId, String instanceId, String currentOrgId, Integer next) {
        ApprovalInstance instance = approvalInstanceMapper.selectByPrimaryKey(instanceId);
        List<String> approvers = approvalFlowService.getCurrentNodeApproverList(instance, nodeId, currentOrgId);
        LambdaQueryWrapper<ApprovalTask> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(ApprovalTask::getNodeId, nodeId)
                .eq(ApprovalTask::getInstanceId, instanceId)
                .eq(ApprovalTask::getNodeRound, extApprovalInstanceMapper.getNodeRound(instanceId, nodeId))
                .eq(ApprovalTask::getType, ApprovalTaskType.NL.name())
                .in(ApprovalTask::getStatus,
                        List.of(ApprovalStatus.APPROVED.name(), ApprovalStatus.AUTO_APPROVED.name()));
        List<ApprovalTask> approvedTask = approvalTaskMapper.selectListByLambda(queryWrapper);
        if (approvedTask.size() + next < approvers.size()) {
            // 依次审批, 返回下下一个审批人
            return approvers.get(approvedTask.size() + next);
        }
        return null;
    }

    /**
     * 获取多人依次审批当前用户下一个审批人
     *
     * @param nodeId          节点ID
     * @param instanceId      实例ID
     * @param currentOrgId    组织ID
     * @param currentApprover 当前审批人
     * @return 下一个审批人
     */
    private String getMultiSeqCurrentNextOne(String nodeId, String instanceId, String currentOrgId,
            String currentApprover) {
        ApprovalInstance instance = approvalInstanceMapper.selectByPrimaryKey(instanceId);
        List<String> approvers = approvalFlowService.getCurrentNodeApproverList(instance, nodeId, currentOrgId);
        for (int i = 0; i < approvers.size(); i++) {
            if (Strings.CI.equals(approvers.get(i), currentApprover)) {
                return approvers.get(i + 1);
            }
        }
        return null;
    }

    /**
     * 是否当前节点为单人节点且审批通过
     *
     * @param currentNodeId 当前节点ID
     * @param instanceId    审批实例ID
     * @return 单人节点且审批通过
     */
    private boolean isCurrentSingleNodeApproved(String currentNodeId, String instanceId, String submitter,
            String currentOrgId, Integer nodeRound) {
        boolean multiApprover = approvalFlowService.isCurrentNodeMultiApprover(currentNodeId, submitter, currentOrgId);
        LambdaQueryWrapper<ApprovalTask> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(ApprovalTask::getNodeId, currentNodeId)
                .eq(ApprovalTask::getInstanceId, instanceId)
                .eq(ApprovalTask::getNodeRound, nodeRound)
                .eq(ApprovalTask::getStatus, ApprovalStatus.APPROVING).nq(ApprovalTask::getType, ApprovalTaskType.CC);
        List<ApprovalTask> approvalTasks = approvalTaskMapper.selectListByLambda(queryWrapper);
        return !multiApprover && approvalTasks.isEmpty();
    }

    /**
     * 判断当前多人审批节点是否通过
     *
     * @param currentNodeId 当前节点ID
     * @return 是否通过
     */
    private boolean isCurrentMultiNodeApproved(String currentNodeId, String instanceId, Integer nodeRound) {
        LambdaQueryWrapper<ApprovalTask> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(ApprovalTask::getNodeId, currentNodeId)
                .eq(ApprovalTask::getInstanceId, instanceId)
                .eq(ApprovalTask::getNodeRound, nodeRound).nq(ApprovalTask::getType, ApprovalTaskType.CC);
        List<ApprovalTask> approvalTasks = approvalTaskMapper.selectListByLambda(queryWrapper);
        ApprovalNodeApprover nodeApprover = getNodeApprover(currentNodeId);
        if (MultiApproverModeEnum.valueOf(nodeApprover.getMultiApproverMode()) == MultiApproverModeEnum.ANY) {
            // 或签, 只要有一个审批通过任务即可
            return approvalTasks.stream().anyMatch(task -> Strings.CI.equalsAny(task.getStatus(),
                    ApprovalStatus.APPROVED.name(), ApprovalStatus.AUTO_APPROVED.name()));
        } else {
            // 会签或者依次审批, 不存在审批中的任务即可
            return approvalTasks.stream().noneMatch(task -> ApprovalStatus.APPROVING.name().equals(task.getStatus()));
        }
    }

    /**
     * 当前多人节点是否审批中
     *
     * @param currentNodeId 当前节点ID
     * @param instanceId    实例ID
     * @return 是否审批中
     */
    private boolean isCurrentMultiNodeApproving(String currentNodeId, String instanceId) {
        LambdaQueryWrapper<ApprovalTask> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(ApprovalTask::getNodeId, currentNodeId)
                .eq(ApprovalTask::getInstanceId, instanceId);
        List<ApprovalTask> approvalTasks = approvalTaskMapper.selectListByLambda(queryWrapper);
        ApprovalNodeApprover nodeApprover = getNodeApprover(currentNodeId);
        if (MultiApproverModeEnum.valueOf(nodeApprover.getMultiApproverMode()) == MultiApproverModeEnum.ANY) {
            // 或签, 只要没有审批通过任务即可
            return approvalTasks.stream().noneMatch(task -> ApprovalStatus.APPROVED.name().equals(task.getStatus()));
        } else {
            // 会签或者依次审批, 只要存在审批中的任务即整个节点为审批中
            return approvalTasks.stream().anyMatch(task -> ApprovalStatus.APPROVING.name().equals(task.getStatus()));
        }
    }

    /**
     * 是否当前节点不是审批中
     *
     * @param currentNodeId 当前节点ID
     * @param instance      实例
     * @param currentOrgId  当前组织ID
     * @return 是否不是审批中
     */
    private boolean isCurrentNodeNotApproving(String currentNodeId, ApprovalInstance instance, String currentOrgId) {
        boolean multiApprover = approvalFlowService.isCurrentNodeMultiApprover(currentNodeId, instance.getSubmitterId(),
                currentOrgId);
        if (multiApprover) {
            return !isCurrentMultiNodeApproving(currentNodeId, instance.getId());
        } else {
            LambdaQueryWrapper<ApprovalTask> queryWrapper = new LambdaQueryWrapper<>();
            queryWrapper.eq(ApprovalTask::getNodeId, currentNodeId)
                    .eq(ApprovalTask::getInstanceId, instance.getId());
            List<ApprovalTask> approvalTasks = approvalTaskMapper.selectListByLambda(queryWrapper);
            return approvalTasks.stream().noneMatch(task -> ApprovalStatus.APPROVING.name().equals(task.getStatus()));
        }
    }

    /**
     * 退回执行
     *
     * @param instance 审批实例
     * @param request  请求参数
     * @param orgId    组织ID
     */
    private void backProcess(ApprovalInstance instance, ApprovalReturnBackRequest request, String orgId) {
        if (ApprovalStatus.valueOf(instance.getApprovalStatus()) != ApprovalStatus.APPROVING) {
            // 非审批中, 无法进行节点退回
            throw OperationFailure.APPROVAL_RETURN_FORBIDDEN.exception("no.back.approval");
        }
        // 清理后续所有执行过的节点待办轮次
        clearBackToCurrentNode(request.getReturnToFlowNodeId(), request.getNodeId(), instance, orgId);
        instance.setCurrentNodeId(request.getReturnToFlowNodeId());
        approvalInstanceMapper.updateById(instance);
        // 追加退回节点的待办
        appendBackTasks(request, instance, instance.getSubmitterId(), orgId);
    }

    /**
     * 清理退回节点至当前节点的任务待办和记录
     *
     * @param currentNodeId 当前节点ID
     * @param endNodeId     结束节点ID
     * @param instance      审批实例ID
     * @param orgId         组织ID
     */
    private void clearBackToCurrentNode(String currentNodeId, String endNodeId, ApprovalInstance instance,
            String orgId) {
        if (Strings.CI.equals(currentNodeId, endNodeId)) {
            return;
        }
        ApprovalNodeResponse next = approvalFlowService.getCurrentNextNode(currentNodeId, instance, orgId);
        clearExpiredNode(instance.getId(), next.getId());
        clearBackToCurrentNode(next.getId(), endNodeId, instance, orgId);
    }

    /**
     * 清理过期节点
     *
     * @param instanceId 审批实例ID
     * @param nodeId     当前节点ID
     */
    public void clearExpiredNode(String instanceId, String nodeId) {
        Integer maxRound = extApprovalInstanceMapper.getNodeRound(instanceId, nodeId);
        if (maxRound >= 0) {
            /*
             * 当前节点执行过, 假删除, 保留历史待办
             */
            extApprovalInstanceMapper.batchClearNotApprovingTask(instanceId, nodeId, maxRound);
            extApprovalInstanceMapper.batchClearRecord(instanceId, nodeId, maxRound);
            extApprovalInstanceMapper.batchClearApprovingTask(instanceId, nodeId, maxRound);
        }
    }

    /**
     * 当前节点撤回
     *
     * @param instanceId 审批实例ID
     * @param nodeId     节点ID
     */
    public void loseCurrentNode(String instanceId, String nodeId) {
        Integer maxRound = extApprovalInstanceMapper.getNodeRound(instanceId, nodeId);
        if (maxRound >= 0) {
            /*
             * 当前节点执行过
             * 审批中 => 空
             * 待审批 => 待审批
             * 已完成 => 已完成 (同意, 驳回)
             */
            extApprovalInstanceMapper.loseApprovingTask(instanceId, nodeId, maxRound);
        }
    }

    /**
     * 撤回操作执行
     *
     * @param currentTask  当前任务
     * @param instance     当前实例
     * @param currentOrgId 当前组织ID
     */
    private void revokeProcess(ApprovalTask currentTask, ApprovalInstance instance, String currentOrgId) {
        if (revokeAddSignTask(currentTask, instance)) {
            return;
        }
        boolean multiApprover = approvalFlowService.isCurrentNodeMultiApprover(currentTask.getNodeId(),
                instance.getSubmitterId(), currentOrgId);
        // 撤回不涉及到流转操作, 获取下一个节点用于校验后续节点状态
        ApprovalNodeResponse nextNode = approvalFlowService.getTaskNextNode(currentTask, instance, currentOrgId);
        if (multiApprover) {
            ApprovalNodeApprover nodeApprover = getNodeApprover(currentTask.getNodeId());
            boolean nodeApproving = isCurrentMultiNodeApproving(currentTask.getNodeId(), currentTask.getInstanceId());
            if (!nodeApproving && MultiApproverModeEnum
                    .valueOf(nodeApprover.getMultiApproverMode()) == MultiApproverModeEnum.ALL) {
                // 多人会签, 但当前节点非审批中, 节点任务不允许撤回
                throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
            }
            if (MultiApproverModeEnum.valueOf(nodeApprover.getMultiApproverMode()) == MultiApproverModeEnum.ANY
                    && isCurrentNodeNotApproving(nextNode.getId(), instance, currentOrgId)) {
                // 多人或签, 但下一个节点非审批中, 节点任务不允许撤回
                throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
            }
            if (MultiApproverModeEnum
                    .valueOf(nodeApprover.getMultiApproverMode()) == MultiApproverModeEnum.SEQUENTIAL) {
                // 多人依次审批, 但当前节点非审批中, 节点任务不允许撤回
                if (!nodeApproving) {
                    throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
                }
                String nextUserId = getMultiSeqCurrentNextOne(currentTask.getNodeId(), currentTask.getInstanceId(),
                        currentOrgId, currentTask.getApproverId());
                if (StringUtils.isBlank(nextUserId)) {
                    throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
                }
                ApprovalTask taskCriteria = new ApprovalTask();
                taskCriteria.setApproverId(nextUserId);
                taskCriteria.setInstanceId(instance.getId());
                taskCriteria.setNodeId(currentTask.getNodeId());
                taskCriteria.setStatus(ApprovalStatus.APPROVING.name());
                ApprovalTask nextTask = approvalTaskMapper.selectOne(taskCriteria);
                if (nextTask == null) {
                    // 多人依次审批, 撤销任务的下一个审批任务已经执行, 无法撤销
                    throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
                }
                // 否则清理掉, 后续重新生成
                approvalTaskMapper.delete(nextTask);
            }
        } else {
            // 单人审批
            if (ApprovalNodeTypeEnum.valueOf(nextNode.getNodeType()) == ApprovalNodeTypeEnum.END) {
                // 后续节点已结束, 不允许撤回
                throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
            }
            if (ApprovalNodeTypeEnum.valueOf(nextNode.getNodeType()) == ApprovalNodeTypeEnum.APPROVER
                    && isCurrentNodeNotApproving(nextNode.getId(), instance, currentOrgId)) {
                // 后续审批节点不为审批中, 不允许撤回
                throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
            }
        }
        // 清理后续审批节点的待办任务, 后续执行重新生成
        clearExpiredNode(instance.getId(), nextNode.getId());
    }

    /**
     * 加签链内撤回时，只挂起恢复的原审批任务，保留加签顺序。
     */
    private boolean revokeAddSignTask(ApprovalTask currentTask, ApprovalInstance instance) {
        ApprovalAddSignTask currentSign = null;
        if (Strings.CI.equals(currentTask.getType(), ApprovalTaskType.SN.name())) {
            ApprovalAddSignTask criteria = new ApprovalAddSignTask();
            criteria.setTaskId(currentTask.getId());
            currentSign = approvalAddSignTaskMapper.selectOne(criteria);
            if (currentSign == null) {
                throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
            }
        }
        String rootTaskId = currentSign == null ? currentTask.getId() : currentSign.getRootTaskId();
        LambdaQueryWrapper<ApprovalAddSignTask> signQuery = new LambdaQueryWrapper<>();
        signQuery.eq(ApprovalAddSignTask::getRootTaskId, rootTaskId).orderByAsc(ApprovalAddSignTask::getSort);
        List<ApprovalAddSignTask> signTasks = approvalAddSignTaskMapper.selectListByLambda(signQuery);
        if (signTasks.isEmpty()) {
            if (currentSign == null) {
                return false;
            }
            throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
        }
        ApprovalTask rootTask = currentSign == null ? currentTask : approvalTaskMapper.selectByPrimaryKey(rootTaskId);
        if (rootTask == null || !Strings.CI.equals(currentTask.getStatus(), ApprovalStatus.APPROVED.name())
                || !Strings.CI.equals(instance.getApprovalStatus(), ApprovalStatus.APPROVING.name())
                || !Strings.CI.equals(rootTask.getType(), ApprovalTaskType.NL.name())
                || !Objects.equals(rootTask.getInstanceId(), currentTask.getInstanceId())
                || !Objects.equals(rootTask.getNodeId(), currentTask.getNodeId())
                || !Objects.equals(rootTask.getNodeRound(), currentTask.getNodeRound())) {
            throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
        }
        // 同意并后加签是一个整体操作，不能单独撤回同意。
        if (signTasks.stream().anyMatch(sign -> Strings.CI.equals(sign.getSignTaskId(), currentTask.getId())
                && Strings.CI.equals(sign.getType(), ApprovalAddSignType.AFTER.name()))) {
            throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval.next.sign");
        }
        LambdaQueryWrapper<ApprovalTask> taskQuery = new LambdaQueryWrapper<>();
        taskQuery.in(ApprovalTask::getId, signTasks.stream().map(ApprovalAddSignTask::getTaskId).toList())
                .eq(ApprovalTask::getInstanceId, currentTask.getInstanceId())
                .eq(ApprovalTask::getNodeId, currentTask.getNodeId())
                .eq(ApprovalTask::getNodeRound, currentTask.getNodeRound())
                .eq(ApprovalTask::getStatus, ApprovalStatus.APPROVING.name());
        if (CollectionUtils.isNotEmpty(approvalTaskMapper.selectListByLambda(taskQuery))) {
            throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval.next.sign");
        }
        if (currentSign == null) {
            return false;
        }
        Long currentSort = currentSign.getSort();
        if (signTasks.stream().anyMatch(sign -> !Strings.CI.equals(sign.getTaskId(), currentTask.getId())
                && sign.getSort() >= currentSort)) {
            throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
        }
        if (Strings.CI.equals(rootTask.getStatus(), ApprovalStatus.APPROVING.name())) {
            if (!Strings.CI.equals(instance.getCurrentNodeId(), currentTask.getNodeId())) {
                throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
            }
            rootTask.setStatus(ApprovalStatus.PENDING.name());
            approvalTaskMapper.updateById(rootTask);
            return true;
        }
        if (!Strings.CI.equals(rootTask.getStatus(), ApprovalStatus.APPROVED.name())) {
            throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
        }
        // 前加签内部的后加签仍发生在原审批人之前，不能越过已完成的原审批任务。
        ApprovalAddSignTask sourceSign = currentSign;
        while (!Strings.CI.equals(sourceSign.getSignTaskId(), rootTaskId)) {
            String sourceTaskId = sourceSign.getSignTaskId();
            sourceSign = signTasks.stream().filter(sign -> Strings.CI.equals(sign.getTaskId(), sourceTaskId))
                    .findFirst()
                    .orElseThrow(() -> OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval"));
        }
        if (Strings.CI.equals(sourceSign.getType(), ApprovalAddSignType.BEFORE.name())) {
            throw OperationFailure.APPROVAL_REVOKE_FORBIDDEN.exception("no.revoke.approval");
        }
        return false;
    }

    /**
     * 重置撤回的任务
     *
     * @param approvalTask  任务
     * @param instance      实例
     * @param currentUserId 当前用户ID
     */
    private void refreshRevokeTask(ApprovalTask approvalTask, ApprovalInstance instance, String currentUserId) {
        approvalTask.setStatus(ApprovalStatus.APPROVING.name());
        approvalTask.setAction(null);
        approvalTask.setUpdateTime(System.currentTimeMillis());
        approvalTask.setUpdateUser(currentUserId);
        approvalTaskMapper.updateById(approvalTask);
        instance.setCurrentNodeId(approvalTask.getNodeId());
        approvalInstanceMapper.updateById(instance);
    }

    /**
     * 处理上一个节点的抄送任务
     *
     * @param currentNodeId 当前节点ID
     * @param instance      当前实例ID
     * @param currentUserId 当前用户ID
     * @param currentOrgId  当前组织ID
     */
    private void handlePreCcTasks(String currentNodeId, ApprovalInstance instance, String currentUserId,
            String currentOrgId, String resourceName) {
        List<User> ccList = approvalFlowService.getCurrentNodeCcList(currentNodeId, instance.getSubmitterId(),
                currentOrgId);
        List<ApprovalTask> ccTasks = getNodeCcTasks(currentNodeId, ccList.stream().map(User::getId).toList(),
                instance.getId(), currentUserId);
        if (CollectionUtils.isNotEmpty(ccTasks)) {
            approvalTaskMapper.batchInsert(ccTasks);
            sendCcNotice(ccTasks, instance, currentOrgId);
        }
    }

    private void handlePreCcTasks(String currentNodeId, ApprovalInstance instance, String currentUserId,
            String currentOrgId) {
        String resourceName = getResourceName(instance);
        handlePreCcTasks(currentNodeId, instance, currentUserId, currentOrgId, resourceName);
    }

    /**
     * 发送抄送消息通知：按消息任务配置(APPROVAL_CC)发送，接收人取 CC 类型的抄送人
     *
     * @param ccTasks      抄送任务集合
     * @param instance     审批实例
     * @param currentOrgId 当前组织ID
     */
    public void sendCcNotice(List<ApprovalTask> ccTasks, ApprovalInstance instance, String currentOrgId) {
        ApprovalResourceService resourceService = CommonBeanFactory.getBean(ApprovalResourceService.class);
        if (resourceService == null) {
            return;
        }
        List<String> ccUserIds = ccTasks.stream().map(ApprovalTask::getApproverId)
                .filter(StringUtils::isNotBlank).distinct().toList();
        if (ccUserIds.isEmpty()) {
            return;
        }
        String type = Translator.get(instance.getType(), instance.getType());
        if (Strings.CS.equals(type, instance.getType())) {
            // 自定义表单
            CustomForm customForm = customFormMapper.selectByPrimaryKey(instance.getType());
            if (customForm != null) {
                type = customForm.getName();
            }
        }
        String name = resourceService.getInstanceResourceName(FormKey.ofKey(instance.getType()),
                instance.getResourceId());
        String state = Translator.get("contract.approval_status." + instance.getApprovalStatus().toLowerCase());
        Map<String, Object> paramMap = new HashMap<>(4);
        paramMap.put("type", type);
        paramMap.put("name", StringUtils.defaultString(name));
        paramMap.put("state", state);
        paramMap.put("resourceType", instance.getType().toUpperCase());
        commonNoticeSendService.sendNoticeByConfig(NoticeSendContext.builder()
                .taskType(NotificationConstants.Module.APPROVAL)
                .action(NotificationConstants.Event.APPROVAL_CC)
                .operatorId(instance.getSubmitterId())
                .organizationId(currentOrgId)
                .resourceId(instance.getResourceId())
                .resourceName(name)
                .paramMap(paramMap)
                .ccUserIds(ccUserIds)
                .excludeSelf(true)
                .eventOnly(true)
                .build());
    }

    /**
     * 处理下一个节点
     *
     * @param node          下一个节点
     * @param instance      审批实例
     * @param currentUserId 当前用户ID
     */
    private void handleNextApprovalNode(ApprovalNodeResponse node, ApprovalInstance instance, String currentUserId,
            String currentOrgId) {
        // 更新审批实例当前节点, 插入待办和抄送任务
        instance.setCurrentNodeId(node.getId());
        instance.setApprovalStatus(ApprovalStatus.APPROVING.name());
        instance.setUpdateTime(System.currentTimeMillis());
        instance.setUpdateUser(currentUserId);
        if (ApprovalNodeTypeEnum.valueOf(node.getNodeType()) == ApprovalNodeTypeEnum.END) {
            instance.setApprovalStatus(ApprovalStatus.APPROVED.name());
            instance.setApprovalTime(System.currentTimeMillis());
        }
        if (ApprovalNodeTypeEnum.valueOf(node.getNodeType()) == ApprovalNodeTypeEnum.EXCEPTION) {
            instance.setApprovalStatus(ApprovalStatus.UNAPPROVED.name());
            instance.setResubmitStartNodeNumber("");
            instance.setApprovalTime(System.currentTimeMillis());
        }
        approvalInstanceMapper.updateById(instance);
        ApprovalResourceService resourceService = CommonBeanFactory.getBean(ApprovalResourceService.class);
        if (resourceService != null) {
            resourceService.updateResourceApprovalStatus(FormKey.ofKey(instance.getType()), instance.getResourceId(),
                    instance.getApprovalStatus(), currentUserId, currentOrgId);
            // 审批流程结束，删除中间数据
            if (ApprovalNodeTypeEnum.valueOf(node.getNodeType()) == ApprovalNodeTypeEnum.END
                    || ApprovalNodeTypeEnum.valueOf(node.getNodeType()) == ApprovalNodeTypeEnum.EXCEPTION) {
                // DELETE审批通过后，执行实际的删除操作
                if (ApprovalNodeTypeEnum.valueOf(node.getNodeType()) == ApprovalNodeTypeEnum.END
                        && Strings.CI.equals(instance.getExecuteTime(), ExecuteTimingEnum.DELETE.name())) {
                    resourceService.executeDeleteAction(instance.getType(), instance.getResourceId(), currentUserId,
                            currentOrgId);
                }
            }
        }
        if (ApprovalNodeTypeEnum.valueOf(node.getNodeType()) == ApprovalNodeTypeEnum.APPROVER) {
            handlerNextNodeApproverTasks((ApprovalNodeApproverResponse) node, instance, currentUserId,
                    ApprovalTaskType.NL.name(), currentOrgId);
        }
    }

    /**
     * 获取审批节点待办任务
     *
     * @param approverNode 审批节点
     * @param instance     实例
     * @param userId       当前用户ID
     * @param taskType     任务类型
     */
    public void handlerNextNodeApproverTasks(ApprovalNodeApproverResponse approverNode, ApprovalInstance instance,
            String userId, String taskType, String currentOrgId) {
        List<ApprovalTask> approvalTasks = getNodeApproverTasks(approverNode.getId(), approverNode.getApproverList(),
                approverNode.getAutoSkipUserIds(),
                SameSubmitterActionEnum.valueOf(approverNode.getSameSubmitterAction()),
                MultiApproverModeEnum.valueOf(approverNode.getMultiApproverMode()), instance, userId, taskType,
                currentOrgId);
        if (CollectionUtils.isNotEmpty(approvalTasks)) {
            approvalTaskMapper.batchInsert(approvalTasks);
            if (approvalTasks.stream().allMatch(task -> ApprovalStatus.AUTO_APPROVED.name().equals(task.getStatus()))) {
                // 全部自动同意后继续流转，避免节点没有待办却仍停留在审批中。
                approvedProcess(instance, approvalTasks.getLast(), userId, currentOrgId, getResourceName(instance));
            } else {
                // 发送待办消息通知
                sendApprovalTaskNotice(approvalTasks, instance, currentOrgId);
            }
        }
    }

    /**
     * 获取节点上的待办任务
     *
     * @param nodeId     节点ID
     * @param approvers  审批人集合
     * @param sameAction 提审人相同配置项
     * @param multiMode  多人审批方式
     * @param instance   审批实例
     * @param userId     当前用户ID
     * @param taskType   任务类型
     * @return 待办任务集合
     */
    public List<ApprovalTask> getNodeApproverTasks(String nodeId, List<String> approvers, List<String> autoSkipUser,
            SameSubmitterActionEnum sameAction, MultiApproverModeEnum multiMode, ApprovalInstance instance,
            String userId, String taskType, String currentOrgId) {
        List<ApprovalTask> approvalTasks = new ArrayList<>();
        if (CollectionUtils.isEmpty(approvers)) {
            return approvalTasks;
        }
        Integer nextRound = extApprovalInstanceMapper.getNextNodeRound(instance.getId(), nodeId);
        if (sameAction != SameSubmitterActionEnum.ALLOW) {
            // 同人自动跳过、转交但无上级时逐人跳过；有上级的提交人已在取人时替换。
            String sameSubmitterComment = sameAction == SameSubmitterActionEnum.ASSIGN_SUPERIOR
                    ? "审批人与提交人为同一人时, 直属上级为空, 自动通过"
                    : "审批人与提交人为同一人时, 自动同意跳过";
            switch (multiMode) {
            case SEQUENTIAL -> {
                // 依次审批需要循环发送待办, 直到该待办审批人没有跳过
                for (int i = 0; i < approvers.size(); i++) {
                    String seqUser = approvers.get(i);
                    ApprovalTask firstTask = buildTask(nodeId, instance.getId(), seqUser, taskType, userId, nextRound,
                            i);
                    if (Strings.CI.equals(seqUser, instance.getSubmitterId()) || autoSkipUser.contains(seqUser)) {
                        // 触发了自动同意, 跳过
                        firstTask.setAction(ApprovalAction.APPROVE.name());
                        firstTask.setStatus(ApprovalStatus.AUTO_APPROVED.name());
                        approvalFlowService.saveAutoRecord(instance, nodeId, ApprovalStatus.AUTO_APPROVED,
                                Strings.CI.equals(seqUser, instance.getSubmitterId()) ? sameSubmitterComment
                                        : "审批人重复出现, 后续节点自动通过",
                                firstTask.getId(), null, false, firstTask.getNodeRound(), currentOrgId);
                        approvalTasks.add(firstTask);
                    } else {
                        // 找到未自动跳过的审批人, 跳出循环
                        approvalTasks.add(firstTask);
                        break;
                    }
                }
            }
            case ALL -> {
                // 如果是会签, 需要发送所有审批人的待办
                for (int i = 0; i < approvers.size(); i++) {
                    String approver = approvers.get(i);
                    ApprovalTask approvalTask = buildTask(nodeId, instance.getId(), approver, taskType, userId,
                            nextRound, i);
                    if (Strings.CI.equals(approver, instance.getSubmitterId()) || autoSkipUser.contains(approver)) {
                        // 触发了自动同意
                        approvalTask.setAction(ApprovalAction.APPROVE.name());
                        approvalTask.setStatus(ApprovalStatus.AUTO_APPROVED.name());
                        approvalFlowService.saveAutoRecord(instance, nodeId, ApprovalStatus.AUTO_APPROVED,
                                Strings.CI.equals(approver, instance.getSubmitterId()) ? sameSubmitterComment
                                        : "审批人重复出现, 后续节点自动通过",
                                approvalTask.getId(), null, false, approvalTask.getNodeRound(), currentOrgId);
                    }
                    approvalTasks.add(approvalTask);
                }
            }
            default -> {
                // 或签流程执行的时候, 已经处理了提审人相同, 和自动跳过的逻辑
                for (int i = 0; i < approvers.size(); i++) {
                    String approver = approvers.get(i);
                    approvalTasks.add(buildTask(nodeId, instance.getId(), approver, taskType, userId, nextRound, i));
                }
            }
            }
        } else {
            // 并未配置自动跳过的逻辑, 正常逻辑
            if (multiMode == MultiApproverModeEnum.SEQUENTIAL) {
                // 依次审批需要循环发送待办, 直到该待办审批人没有跳过
                for (int i = 0; i < approvers.size(); i++) {
                    String seqUser = approvers.get(i);
                    ApprovalTask firstTask = buildTask(nodeId, instance.getId(), seqUser, taskType, userId, nextRound,
                            i);
                    if (autoSkipUser.contains(seqUser)) {
                        // 触发了自动同意, 跳过
                        firstTask.setAction(ApprovalAction.APPROVE.name());
                        firstTask.setStatus(ApprovalStatus.AUTO_APPROVED.name());
                        approvalFlowService.saveAutoRecord(instance, nodeId, ApprovalStatus.AUTO_APPROVED,
                                "审批人重复出现, 后续节点自动通过", firstTask.getId(), null, false, firstTask.getNodeRound(),
                                currentOrgId);
                        approvalTasks.add(firstTask);
                    } else {
                        // 找到未自动跳过的审批人, 跳出循环
                        approvalTasks.add(firstTask);
                        break;
                    }
                }
            } else {
                // 会签, 或签需要发送所有待办
                for (int i = 0; i < approvers.size(); i++) {
                    String approver = approvers.get(i);
                    ApprovalTask approvalTask = buildTask(nodeId, instance.getId(), approver, taskType, userId,
                            nextRound, i);
                    if (autoSkipUser.contains(approver)) {
                        // 触发了自动同意
                        approvalTask.setAction(ApprovalAction.APPROVE.name());
                        approvalTask.setStatus(ApprovalStatus.AUTO_APPROVED.name());
                        approvalFlowService.saveAutoRecord(instance, nodeId, ApprovalStatus.AUTO_APPROVED,
                                "审批人重复出现, 后续节点自动通过", approvalTask.getId(), null, false, approvalTask.getNodeRound(),
                                currentOrgId);
                    }
                    approvalTasks.add(approvalTask);
                }
            }
        }
        return approvalTasks;
    }

    /**
     * 获取节点抄送任务
     *
     * @param nodeId     节点ID
     * @param ccList     抄送人集合
     * @param instanceId 审批实例ID
     * @param userId     当前用户ID
     * @return 节点抄送任务集合
     */
    public List<ApprovalTask> getNodeCcTasks(String nodeId, List<String> ccList, String instanceId, String userId) {
        List<ApprovalTask> approvalTasks = new ArrayList<>();
        if (CollectionUtils.isNotEmpty(ccList)) {
            Integer nextRound = extApprovalInstanceMapper.getNextNodeRound(instanceId, nodeId);
            for (int i = 0; i < ccList.size(); i++) {
                String cc = ccList.get(i);
                ApprovalTask approvalTask = buildTask(nodeId, instanceId, cc, ApprovalTaskType.CC.name(), userId,
                        nextRound - 1, i);
                approvalTasks.add(approvalTask);
            }
        }
        return approvalTasks;
    }

    /**
     * 生成待办任务
     *
     * @param nodeId        节点ID
     * @param instanceId    实例ID
     * @param approverId    审批人ID
     * @param taskType      任务类型
     * @param currentUserId 当前用户ID
     * @param round         任务轮次
     * @return 待办任务
     */
    public ApprovalTask buildTask(String nodeId, String instanceId, String approverId, String taskType,
            String currentUserId, Integer round, Integer approverPos) {
        ApprovalTask approvalTask = new ApprovalTask();
        approvalTask.setId(IDGenerator.nextStr());
        approvalTask.setNodeId(nodeId);
        approvalTask.setNodeRound(round);
        approvalTask.setInstanceId(instanceId);
        approvalTask.setApproverId(approverId);
        approvalTask.setStatus(ApprovalStatus.APPROVING.name());
        approvalTask.setType(StringUtils.isBlank(taskType) ? ApprovalTaskType.NL.name() : taskType);
        approvalTask.setCreateTime(System.currentTimeMillis() + approverPos);
        approvalTask.setUpdateTime(System.currentTimeMillis() + approverPos);
        approvalTask.setCreateUser(currentUserId);
        approvalTask.setUpdateUser(currentUserId);
        return approvalTask;
    }

    /**
     * 保存审批执行的日志和消息通知
     *
     * @param instance 审批实例
     * @param userId   当前用户ID
     * @param orgId    当前组织ID
     */
    public void saveLogAndNotice(ApprovalInstance instance, String userId, String orgId, ApprovalAction action) {
        String resourceName = getResourceName(instance);
        saveLogAndNotice(instance, userId, orgId, action, resourceName);
    }

    /**
     * 保存审批执行的日志和消息通知
     *
     * @param instance 审批实例
     * @param userId   当前用户ID
     * @param orgId    当前组织ID
     */
    private void saveLogAndNotice(ApprovalInstance instance, String userId, String orgId, ApprovalAction action,
            String resourceName) {
        if (StringUtils.isBlank(resourceName)) {
            return;
        }
        // 日志
        LogDTO logDTO = new LogDTO(orgId, instance.getResourceId(), userId, LogType.APPROVAL,
                getLogModuleOfFormKey(FormKey.ofKey(instance.getType())), resourceName);
        logDTO.setDetail(Translator.get(StringUtils.lowerCase(action.name())));
        logService.add(logDTO);
        sendFinishNotice(instance, resourceName, userId, orgId);
    }

    private String getResourceName(ApprovalInstance instance) {
        String resourceName = null;
        ApprovalResourceService resourceService = CommonBeanFactory.getBean(ApprovalResourceService.class);
        if (resourceService != null) {
            resourceName = resourceService.getInstanceResourceName(FormKey.ofKey(instance.getType()),
                    instance.getResourceId());
        }
        return resourceName;
    }

    /**
     * 发送执行完成的通知
     *
     * @param instance     审批实例
     * @param resourceName 资源名称
     * @param userId       用户ID
     * @param orgId        组织ID
     */
    public void sendFinishNotice(ApprovalInstance instance, String resourceName, String userId, String orgId) {
        // 结束状态的数据发送消息通知
        if (StringUtils.isBlank(instance.getApprovalStatus()) || StringUtils.isBlank(instance.getSubmitterId())
                || StringUtils.isBlank(resourceName)) {
            return;
        }
        FormKey formKey = FormKey.ofKey(instance.getType());
        ApprovalStatus approvalStatus = ApprovalStatus.valueOf(instance.getApprovalStatus());
        if (approvalStatus != ApprovalStatus.APPROVED && approvalStatus != ApprovalStatus.UNAPPROVED) {
            return;
        }
        String state = approvalStatus == ApprovalStatus.APPROVED
                ? Translator.get("contract.approval_status.approved")
                : Translator.get("contract.approval_status.unapproved");

        String type = Translator.get(instance.getType(), instance.getType());

        if (Strings.CS.equals(type, instance.getType())) {
            // 自定义表单
            CustomForm customForm = customFormMapper.selectByPrimaryKey(instance.getType());
            if (customForm != null) {
                type = customForm.getName();
            }
        }

        String module;
        String event;
        if (formKey == null) {
            // 自定义表单（非 FormKey 枚举）：任务类型为表单ID，事件与初始化任务 approve_<formId> 对应
            module = instance.getType();
            event = "approve_" + instance.getType();
        } else {
            switch (formKey) {
            case CLUE -> {
                module = NotificationConstants.Module.CLUE;
                event = NotificationConstants.Event.CLUE_APPROVAL;
            }
            case CUSTOMER -> {
                module = NotificationConstants.Module.CUSTOMER;
                event = NotificationConstants.Event.CUSTOMER_APPROVAL;
            }
            case OPPORTUNITY -> {
                module = NotificationConstants.Module.OPPORTUNITY;
                event = NotificationConstants.Event.BUSINESS_APPROVAL;
            }
            case QUOTATION -> {
                module = NotificationConstants.Module.OPPORTUNITY;
                event = NotificationConstants.Event.BUSINESS_QUOTATION_APPROVAL;
            }
            case CONTRACT -> {
                module = NotificationConstants.Module.CONTRACT;
                event = NotificationConstants.Event.CONTRACT_APPROVAL;
            }
            case ORDER -> {
                module = NotificationConstants.Module.ORDER;
                event = NotificationConstants.Event.ORDER_APPROVAL;
            }
            case INVOICE -> {
                module = NotificationConstants.Module.CONTRACT;
                event = NotificationConstants.Event.INVOICE_APPROVAL;
            }
            default -> {
                return;
            }
            }
        }

        // 审批结果按配置化任务发送: 精确匹配 *_APPROVAL 事件, 接收人/模板由任务配置决定
        ApprovalResourceService resourceService = CommonBeanFactory.getBean(ApprovalResourceService.class);
        String owner = resourceService == null ? null
                : resourceService.getResourceOwner(instance.getType(), instance.getResourceId(), orgId);
        Map<String, Object> values = new HashMap<>(3);
        values.put("approvalStatus", instance.getApprovalStatus());
        values.put("name", resourceName);
        values.put("owner", owner);

        commonNoticeSendService.sendNoticeByConfig(NoticeSendContext.builder()
                .taskType(module)
                .action(event)
                .operatorId(instance.getSubmitterId())
                .organizationId(orgId)
                .resourceId(instance.getResourceId())
                .resourceName(resourceName)
                .paramMap(Map.of("type", type, "state", state))
                .oldValues(values)
                .newValues(values)
                .excludeSelf(false)
                .eventOnly(true)
                .build());
    }

    /**
     * 表单类型 => 日志模块
     *
     * @param formKey 表单Key
     * @return 日志模块
     */
    private String getLogModuleOfFormKey(FormKey formKey) {
        if (formKey == null) {
            // 自定义表单（非 FormKey 枚举）
            return LogModule.CUSTOM_FORM_DATA;
        }
        switch (formKey) {
        case CLUE -> {
            return LogModule.LEAD_INDEX;
        }
        case CUSTOMER -> {
            return LogModule.CUSTOMER_INDEX;
        }
        case OPPORTUNITY -> {
            return LogModule.OPPORTUNITY_INDEX;
        }
        case QUOTATION -> {
            return LogModule.OPPORTUNITY_QUOTATION;
        }
        case CONTRACT -> {
            return LogModule.CONTRACT_INDEX;
        }
        case INVOICE -> {
            return LogModule.CONTRACT_INVOICE;
        }
        case ORDER -> {
            return LogModule.ORDER_INDEX;
        }
        default -> {
            return null;
        }
        }
    }

    /**
     * 审批待办通知：按消息任务配置(APPROVAL_TODO)发送，接收人取 APPROVER 类型的待办任务审批人
     *
     * @param tasks        待办任务
     * @param instance     审批实例
     * @param currentOrgId 当前组织ID
     */
    private void sendApprovalTaskNotice(List<ApprovalTask> tasks, ApprovalInstance instance, String currentOrgId) {
        List<String> approvers = tasks.stream()
                .filter(task -> ApprovalStatus.APPROVING.name().equals(task.getStatus()))
                .map(ApprovalTask::getApproverId)
                .filter(StringUtils::isNotBlank)
                .distinct()
                .toList();
        if (approvers.isEmpty()) {
            return;
        }
        ApprovalResourceService resourceService = CommonBeanFactory.getBean(ApprovalResourceService.class);
        if (resourceService == null) {
            return;
        }
        String formName = Translator.get(instance.getType(), instance.getType());
        if (Strings.CS.equals(formName, instance.getType())) {
            // 自定义表单
            CustomForm customForm = customFormMapper.selectByPrimaryKey(instance.getType());
            if (customForm != null) {
                formName = customForm.getName();
            }
        }
        String resourceName = resourceService.getInstanceResourceName(FormKey.ofKey(instance.getType()),
                instance.getResourceId());
        Map<String, Object> paramMap = new HashMap<>(2);
        paramMap.put("type", formName);
        paramMap.put("name", StringUtils.defaultString(resourceName));
        paramMap.put("resourceType", instance.getType().toUpperCase());
        commonNoticeSendService.sendNoticeByConfig(NoticeSendContext.builder()
                .taskType(NotificationConstants.Module.APPROVAL)
                .action(NotificationConstants.Event.APPROVAL_TODO)
                .operatorId(instance.getSubmitterId())
                .organizationId(currentOrgId)
                .resourceId(instance.getResourceId())
                .resourceName(resourceName)
                .paramMap(paramMap)
                .approverIds(approvers)
                .excludeSelf(false)
                .eventOnly(true)
                .build());
    }

    /**
     * 刷新用户禁用/删除时的审批待办任务
     * <p>
     * 当用户被禁用或删除时，将该用户作为审批人的待办任务转移给上级，如果上级不存在则转移给admin
     *
     * @param userIds        被禁用/删除的用户ID 集合
     * @param organizationId 组织ID
     */
    public void refreshApprovingTasksForDisabledUser(List<String> userIds, String organizationId) {
        if (CollectionUtils.isEmpty(userIds) || StringUtils.isBlank(organizationId)) {
            return;
        }

        try {
            // 查询该用户作为审批人且状态为待处理的待办任务
            LambdaQueryWrapper<ApprovalTask> taskWrapper = new LambdaQueryWrapper<>();
            taskWrapper.in(ApprovalTask::getApproverId, userIds)
                    .eq(ApprovalTask::getStatus, ApprovalStatus.APPROVING.name());
            List<ApprovalTask> approvingTasks = approvalTaskMapper.selectListByLambda(taskWrapper);
            if (CollectionUtils.isEmpty(approvingTasks)) {
                return;
            }

            Map<String, List<ApprovalTask>> userTaskMaps = approvingTasks.stream()
                    .collect(Collectors.groupingBy(ApprovalTask::getApproverId));
            SqlSession sqlSession = sqlSessionFactory.openSession(ExecutorType.BATCH);
            ExtApprovalTaskMapper mapper = sqlSession.getMapper(ExtApprovalTaskMapper.class);

            // 批量更新待办任务的审批人
            userIds.forEach(userId -> {
                if (userTaskMaps.containsKey(userId)) {
                    String targetApprover = getTargetApproverId(userId, organizationId);
                    List<ApprovalTask> userTasks = userTaskMaps.get(userId);
                    for (ApprovalTask userTask : userTasks) {
                        userTask.setApproverId(targetApprover);
                        userTask.setUpdateTime(System.currentTimeMillis());
                        mapper.updateTaskById(userTask);
                    }
                }
            });
            sqlSession.flushStatements();
            SqlSessionUtils.closeSqlSession(sqlSession, sqlSessionFactory);
        } catch (Exception e) {
            log.error("转移待办任务失败, error:{}", e.getMessage(), e);
        }
    }

    /**
     * 获取目标审批人ID
     * 优先使用用户的上级，如果上级不存在或不可用，则使用admin用户
     *
     * @param userId         用户ID
     * @param organizationId 组织ID
     * @return 目标审批人ID
     */
    private String getTargetApproverId(String userId, String organizationId) {
        // 尝试获取用户的上级
        OrganizationUser criteria = new OrganizationUser();
        criteria.setUserId(userId);
        criteria.setOrganizationId(organizationId);
        OrganizationUser orgUser = organizationUserMapper.selectOne(criteria);

        if (orgUser != null && StringUtils.isNotBlank(orgUser.getSupervisorId())) {
            return orgUser.getSupervisorId();
        }
        return InternalUser.ADMIN.getValue();
    }
}
