import type { CordysAxios } from '@lib/shared/api/http/Axios';
import {
  AddApprovalCommentUrl,
  AddApprovalProcessUrl,
  AddSignApprovalUrl,
  AgreeApprovalUrl,
  ApprovalFlowFormOptionsUrl,
  ApprovalPermissionsUrl,
  ApprovalProcessDetailUrl,
  ApprovalProcessPageUrl,
  BackApprovalUrl,
  BatchApprovalApprovalUrl,
  BatchRejectApprovalUrl,
  BatchReviewResourceUrl,
  DeleteApprovalCommentUrl,
  DeleteApprovalProcessUrl,
  GetApprovalCommentListUrl,
  GetApprovalConfigDetailUrl,
  GetApprovalResourceDetailUrl,
  GetApprovalResourceInstanceDetailListUrl,
  GetApprovalResubmitNodesUrl,
  GetCcApprovalTodosUrl,
  GetCCStatisticUrl,
  GetInitiatedApprovalTodosUrl,
  GetMentionedApprovalTodosUrl,
  GetPendingApprovalTodosUrl,
  GetProcessedApprovalTodosUrl,
  GetResourceApprovingDetailUrl,
  GetTodoStatisticUrl,
  RejectApprovalUrl,
  ReviewResourceUrl,
  RevokeApprovalUrl,
  RevokeResourceUrl,
  TestApprovalWebHookUrl,
  ToggleApprovalProcessUrl,
  UpdateApprovalCommentUrl,
  UpdateApprovalProcessUrl,
} from '@lib/shared/api/requrls/system/process';
import type { CommonList, TableQueryParams } from '@lib/shared/models/common';
import type {
  FollowCommentListParams,
  FollowCommentPageResult,
  SaveFollowCommentParams,
  UpdateFollowCommentParams,
} from '@lib/shared/models/follow';
import type { OptionDTO } from '@lib/shared/models/system/business';
import {
  AddApprovalProcessParams,
  type ApprovalAddSignParams,
  type ApprovalBackParams,
  type ApprovalDetail,
  type ApprovalOperationParams,
  ApprovalPermissionsDetail,
  ApprovalProcessDetail,
  ApprovalProcessItem,
  type ApprovalRejectParams,
  type ApprovalResubmitNode,
  type ApprovalTodoItem,
  type ApprovalTodoTableParams,
  ApprovalWebhookConfig,
  type BatchApprovalParams,
  type BatchRejectApprovalParams,
  type BatchReviewResourceParams,
  CommonApprovalActionParams,
  ReviewResourceResult,
  type TodoStatistic,
  UpdateApprovalProcessParams,
} from '@lib/shared/models/system/process';

export default function useProcessApi(CDR: CordysAxios) {
  // 审批流数据权限
  function getApprovalPermissions(type: string) {
    return CDR.get<ApprovalPermissionsDetail>({ url: `${ApprovalPermissionsUrl}/${type}` });
  }
  // 审批流配置详情 用于列表里边查询对应状态审批流详情
  function getApprovalConfigDetail(type: string, poolId?: string | number) {
    return CDR.get<ApprovalProcessDetail>({ url: `${GetApprovalConfigDetailUrl}/${type}`, params: { poolId } });
  }
  // 审批流数据权限
  function getApprovalProcessList(data: TableQueryParams) {
    return CDR.post<CommonList<ApprovalProcessItem>>({ url: ApprovalProcessPageUrl, data });
  }
  // 添加审批流
  function addApprovalProcess(data: AddApprovalProcessParams) {
    return CDR.post({ url: AddApprovalProcessUrl, data });
  }
  // 更新审批流
  function updateApprovalProcess(data: UpdateApprovalProcessParams) {
    return CDR.post({ url: UpdateApprovalProcessUrl, data });
  }
  // 审批流详情
  function approvalProcessDetail(id: string) {
    return CDR.get<ApprovalProcessDetail>({ url: `${ApprovalProcessDetailUrl}/${id}` });
  }
  // 删除审批流
  function deleteApprovalProcess(id: string) {
    return CDR.get({ url: `${DeleteApprovalProcessUrl}/${id}` });
  }
  // 切换审批流
  function toggleApprovalProcess(id: string, enable: boolean) {
    return CDR.get({ url: `${ToggleApprovalProcessUrl}/${id}`, params: { enable } });
  }
  // 获取审批流表单选项
  function getApprovalFlowFormOptions() {
    return CDR.get<OptionDTO[]>({ url: ApprovalFlowFormOptionsUrl });
  }
  // 获取对应资源审批状态详情用于（列表小卡片）
  function getResourceApprovingDetail(sourceId: string) {
    return CDR.get({ url: `${GetResourceApprovingDetailUrl}/${sourceId}` });
  }

  // 获取已处理审批待办列表
  function getProcessedApprovalList(data: ApprovalTodoTableParams) {
    return CDR.post<CommonList<ApprovalTodoItem>>({ url: GetProcessedApprovalTodosUrl, data });
  }

  // 获取待处理审批待办列表
  function getPendingApprovalList(data: ApprovalTodoTableParams) {
    return CDR.post<CommonList<ApprovalTodoItem>>({ url: GetPendingApprovalTodosUrl, data });
  }

  // 获取我发起的审批待办列表
  function getInitiatedApprovalList(data: ApprovalTodoTableParams) {
    return CDR.post<CommonList<ApprovalTodoItem>>({ url: GetInitiatedApprovalTodosUrl, data });
  }

  // 获取抄送我的审批待办列表
  function getCcApprovalList(data: ApprovalTodoTableParams) {
    return CDR.post<CommonList<ApprovalTodoItem>>({ url: GetCcApprovalTodosUrl, data });
  }

  // 获取@我的审批待办列表
  function getMentionedApprovalList(data: ApprovalTodoTableParams) {
    return CDR.post<CommonList<ApprovalTodoItem>>({ url: GetMentionedApprovalTodosUrl, data });
  }

  // 驳回
  function rejectApproval(data: ApprovalRejectParams) {
    return CDR.post({ url: RejectApprovalUrl, data });
  }

  function getApprovalResubmitNodes(taskId: string) {
    return CDR.get<ApprovalResubmitNode[]>({ url: `${GetApprovalResubmitNodesUrl}/${taskId}` });
  }

  // 退回
  function backApproval(data: ApprovalBackParams) {
    return CDR.post({ url: BackApprovalUrl, data });
  }

  // 加签
  function addSignApproval(data: ApprovalAddSignParams) {
    return CDR.post({ url: AddSignApprovalUrl, data });
  }

  // 撤回
  function revokeApproval(data: { id: string }) {
    return CDR.post({ url: RevokeApprovalUrl, data });
  }

  // 同意
  function agreeApproval(data: ApprovalOperationParams) {
    return CDR.post({ url: AgreeApprovalUrl, data });
  }

  // 批量驳回
  function batchRejectApproval(data: BatchRejectApprovalParams) {
    return CDR.post({ url: BatchRejectApprovalUrl, data });
  }

  // 批量同意
  function batchAgreeApproval(data: BatchApprovalParams) {
    return CDR.post({ url: BatchApprovalApprovalUrl, data });
  }

  // 获取审批资源详情
  function getApprovalResourceDetail(id: string, commentMentionId?: string) {
    return CDR.get<ApprovalDetail>({ url: `${GetApprovalResourceDetailUrl}/${id}`, params: { commentMentionId } });
  }

  function getApprovalResourceInstanceDetailList(resourceId: string, commentMentionId?: string) {
    return CDR.get<ApprovalDetail[]>({
      url: `${GetApprovalResourceInstanceDetailListUrl}/${resourceId}`,
      params: { commentMentionId },
    });
  }

  function getApprovalCommentList(data: FollowCommentListParams) {
    return CDR.post<FollowCommentPageResult>({
      url: GetApprovalCommentListUrl,
      data,
    });
  }

  function addApprovalComment(data: SaveFollowCommentParams) {
    return CDR.post({
      url: AddApprovalCommentUrl,
      data,
    });
  }

  function updateApprovalComment(data: UpdateFollowCommentParams) {
    return CDR.post({ url: UpdateApprovalCommentUrl, data });
  }

  function deleteApprovalComment(id: string) {
    return CDR.get({ url: `${DeleteApprovalCommentUrl}/${id}` });
  }

  // 获取待办统计
  function getTodoStatistic() {
    return CDR.get<TodoStatistic>({ url: GetTodoStatisticUrl });
  }

  // 获取抄送统计
  function getCCStatistic() {
    return CDR.get<TodoStatistic>({ url: GetCCStatisticUrl });
  }

  // 提审
  function reviewResource(data: CommonApprovalActionParams) {
    return CDR.post<ReviewResourceResult>({ url: ReviewResourceUrl, data });
  }

  function batchReviewResource(data: BatchReviewResourceParams) {
    return CDR.post<void>({ url: BatchReviewResourceUrl, data });
  }

  // 撤销
  function revokeResource(data: CommonApprovalActionParams) {
    return CDR.post({ url: RevokeResourceUrl, data });
  }

  // WebHook连接测试
  function testApprovalWebHook(data: ApprovalWebhookConfig) {
    return CDR.post({ url: TestApprovalWebHookUrl, data });
  }

  return {
    getApprovalProcessList,
    getApprovalPermissions,
    addApprovalProcess,
    updateApprovalProcess,
    approvalProcessDetail,
    deleteApprovalProcess,
    toggleApprovalProcess,
    getApprovalFlowFormOptions,
    getApprovalConfigDetail,
    getResourceApprovingDetail,
    reviewResource,
    batchReviewResource,
    revokeResource,
    getProcessedApprovalList,
    getPendingApprovalList,
    getInitiatedApprovalList,
    getCcApprovalList,
    getMentionedApprovalList,
    rejectApproval,
    getApprovalResubmitNodes,
    backApproval,
    addSignApproval,
    getApprovalResourceDetail,
    getApprovalResourceInstanceDetailList,
    getApprovalCommentList,
    addApprovalComment,
    updateApprovalComment,
    deleteApprovalComment,
    getTodoStatistic,
    revokeApproval,
    agreeApproval,
    batchRejectApproval,
    batchAgreeApproval,
    testApprovalWebHook,
    getCCStatistic,
  };
}
