import type { CordysAxios } from '@lib/shared/api/http/Axios';
import {
  AddFollowPlanCommentUrl,
  AddFollowPlanUrl,
  AddFollowPlanViewUrl,
  AddFollowRecordCommentUrl,
  AddFollowRecordUrl,
  AddFollowRecordViewUrl,
  DeleteFollowPlanCommentUrl,
  DeleteFollowPlanUrl,
  DeleteFollowPlanViewUrl,
  DeleteFollowRecordCommentUrl,
  DeleteFollowRecordUrl,
  DeleteFollowRecordViewUrl,
  DownloadFollowPlanTemplateUrl,
  DownloadFollowRecordTemplateUrl,
  DragFollowPlanViewUrl,
  DragFollowRecordViewUrl,
  EnableFollowPlanViewUrl,
  EnableFollowRecordViewUrl,
  ExportAllFollowPlanUrl,
  ExportAllFollowRecordUrl,
  ExportFollowPlanUrl,
  ExportFollowRecordUrl,
  FixedFollowPlanViewUrl,
  FixedFollowRecordViewUrl,
  GetFollowPlanCommentListUrl,
  GetFollowPlanPageUrl,
  GetFollowPlanStatisticUrl,
  GetFollowPlanTabUrl,
  GetFollowPlanUrl,
  GetFollowPlanViewDetailUrl,
  GetFollowPlanViewListUrl,
  GetFollowRecordCommentListUrl,
  GetFollowRecordPageUrl,
  GetFollowRecordStatisticUrl,
  GetFollowRecordTabUrl,
  GetFollowRecordUrl,
  GetFollowRecordViewDetailUrl,
  GetFollowRecordViewListUrl,
  ImportFollowPlanUrl,
  ImportFollowRecordUrl,
  PreCheckFollowPlanImportUrl,
  PreCheckFollowRecordImportUrl,
  UpdateFollowPlanCommentUrl,
  UpdateFollowPlanStatusUrl,
  UpdateFollowPlanUrl,
  UpdateFollowPlanViewUrl,
  UpdateFollowRecordCommentUrl,
  UpdateFollowRecordUrl,
  UpdateFollowRecordViewUrl,
} from '@lib/shared/api/requrls/follow';
import type {
  CommonList,
  ImportUploadParams,
  TableDraggedParams,
  TableExportParams,
  TableExportSelectedParams,
  TableStatisticQuery,
  TableStatisticResponse,
} from '@lib/shared/models/common';
import type {
  CustomerFollowRecordTableParams,
  CustomerTabHidden,
  FollowDetailItem,
  UpdateCustomerFollowRecordParams,
  UpdateFollowPlanStatusParams,
} from '@lib/shared/models/customer';
import type {
  FollowCommentListParams,
  FollowCommentPageResult,
  SaveFollowCommentParams,
  UpdateFollowCommentParams,
} from '@lib/shared/models/follow';
import type { ValidateInfo } from '@lib/shared/models/system/org';
import type { ViewItem, ViewParams } from '@lib/shared/models/view';
import type { RequestOptions } from '@lib/shared/types/axios';

export default function useFollowApi(CDR: CordysAxios) {
  // 跟进记录列表
  function getFollowRecordPage(data: CustomerFollowRecordTableParams, options?: RequestOptions) {
    return CDR.post<CommonList<FollowDetailItem>>({ url: GetFollowRecordPageUrl, data }, options);
  }

  function getFollowRecordStatistic(data: TableStatisticQuery) {
    return CDR.post<TableStatisticResponse>({ url: GetFollowRecordStatisticUrl, data }, { ignoreCancelToken: true });
  }

  // 跟进记录详情
  function getFollowRecordDetail(id: string) {
    return CDR.get<FollowDetailItem>({ url: `${GetFollowRecordUrl}/${id}` });
  }

  // 获取tab显隐藏
  function getFollowRecordTab(options?: RequestOptions) {
    return CDR.get<CustomerTabHidden>({ url: GetFollowRecordTabUrl }, options);
  }

  function deleteFollowRecord(id: string) {
    return CDR.get({ url: `${DeleteFollowRecordUrl}/${id}` });
  }

  // 跟进计划列表
  function getFollowPLanPage(data: CustomerFollowRecordTableParams, options?: RequestOptions) {
    return CDR.post<CommonList<FollowDetailItem>>({ url: GetFollowPlanPageUrl, data }, options);
  }

  function getFollowPlanStatistic(data: TableStatisticQuery) {
    return CDR.post<TableStatisticResponse>({ url: GetFollowPlanStatisticUrl, data }, { ignoreCancelToken: true });
  }

  // 跟进记录详情
  function getFollowPlanDetail(id: string) {
    return CDR.get<FollowDetailItem>({ url: `${GetFollowPlanUrl}/${id}` });
  }

  function updateFollowRecord(data: UpdateCustomerFollowRecordParams) {
    return CDR.post({ url: UpdateFollowRecordUrl, data });
  }

  function addFollowRecord(data: UpdateCustomerFollowRecordParams) {
    return CDR.post({ url: AddFollowRecordUrl, data });
  }

  function preCheckImportFollowRecord(params: ImportUploadParams) {
    return CDR.uploadFile<{ data: ValidateInfo }>({ url: PreCheckFollowRecordImportUrl }, params, 'file');
  }

  function downloadFollowRecordTemplate() {
    return CDR.get(
      { url: DownloadFollowRecordTemplateUrl, responseType: 'blob' },
      { isTransformResponse: false, isReturnNativeResponse: true }
    );
  }

  function importFollowRecord(params: ImportUploadParams) {
    return CDR.uploadFile({ url: ImportFollowRecordUrl }, params, 'file');
  }

  function exportFollowRecordAll(data: TableExportParams) {
    return CDR.post({ url: ExportAllFollowRecordUrl, data });
  }

  function exportFollowRecordSelected(data: TableExportSelectedParams) {
    return CDR.post({ url: ExportFollowRecordUrl, data });
  }

  // 获取tab显隐藏
  function getFollowPlanTab(options?: RequestOptions) {
    return CDR.get<CustomerTabHidden>({ url: GetFollowPlanTabUrl }, options);
  }

  function deleteFollowPlan(id: string) {
    return CDR.get({ url: `${DeleteFollowPlanUrl}/${id}` });
  }

  function updateFollowPlanStatus(data: UpdateFollowPlanStatusParams) {
    return CDR.post({ url: UpdateFollowPlanStatusUrl, data });
  }

  function updateFollowPlan(data: UpdateCustomerFollowRecordParams) {
    return CDR.post({ url: UpdateFollowPlanUrl, data });
  }

  function addFollowPlan(data: UpdateCustomerFollowRecordParams) {
    return CDR.post({ url: AddFollowPlanUrl, data });
  }

  function preCheckImportFollowPlan(params: ImportUploadParams) {
    return CDR.uploadFile<{ data: ValidateInfo }>({ url: PreCheckFollowPlanImportUrl }, params, 'file');
  }

  function downloadFollowPlanTemplate() {
    return CDR.get(
      { url: DownloadFollowPlanTemplateUrl, responseType: 'blob' },
      { isTransformResponse: false, isReturnNativeResponse: true }
    );
  }

  function importFollowPlan(params: ImportUploadParams) {
    return CDR.uploadFile({ url: ImportFollowPlanUrl }, params, 'file');
  }

  function exportFollowPlanAll(data: TableExportParams) {
    return CDR.post({ url: ExportAllFollowPlanUrl, data });
  }

  function exportFollowPlanSelected(data: TableExportSelectedParams) {
    return CDR.post({ url: ExportFollowPlanUrl, data });
  }

  // 跟进记录评论
  function getFollowRecordCommentList(data: FollowCommentListParams) {
    return CDR.post<FollowCommentPageResult>({ url: GetFollowRecordCommentListUrl, data });
  }

  function addFollowRecordComment(data: SaveFollowCommentParams) {
    return CDR.post({ url: AddFollowRecordCommentUrl, data });
  }

  function updateFollowRecordComment(data: UpdateFollowCommentParams) {
    return CDR.post({ url: UpdateFollowRecordCommentUrl, data });
  }

  function deleteFollowRecordComment(id: string) {
    return CDR.get({ url: `${DeleteFollowRecordCommentUrl}/${id}` });
  }

  // 跟进计划评论
  function getFollowPlanCommentList(data: FollowCommentListParams) {
    return CDR.post<FollowCommentPageResult>({ url: GetFollowPlanCommentListUrl, data });
  }

  function addFollowPlanComment(data: SaveFollowCommentParams) {
    return CDR.post({ url: AddFollowPlanCommentUrl, data });
  }

  function updateFollowPlanComment(data: UpdateFollowCommentParams) {
    return CDR.post({ url: UpdateFollowPlanCommentUrl, data });
  }

  function deleteFollowPlanComment(id: string) {
    return CDR.get({ url: `${DeleteFollowPlanCommentUrl}/${id}` });
  }

  // 视图
  function addFollowRecordView(data: ViewParams) {
    return CDR.post({ url: AddFollowRecordViewUrl, data });
  }

  function updateFollowRecordView(data: ViewParams) {
    return CDR.post({ url: UpdateFollowRecordViewUrl, data });
  }

  function getFollowRecordViewList(options?: RequestOptions) {
    return CDR.get<ViewItem[]>({ url: GetFollowRecordViewListUrl }, options);
  }

  function getFollowRecordViewDetail(id: string) {
    return CDR.get({ url: `${GetFollowRecordViewDetailUrl}/${id}` });
  }

  function fixedFollowRecordView(id: string) {
    return CDR.get({ url: `${FixedFollowRecordViewUrl}/${id}` });
  }

  function enableFollowRecordView(id: string) {
    return CDR.get({ url: `${EnableFollowRecordViewUrl}/${id}` });
  }

  function deleteFollowRecordView(id: string) {
    return CDR.get({ url: `${DeleteFollowRecordViewUrl}/${id}` });
  }

  function dragFollowRecordView(data: TableDraggedParams) {
    return CDR.post({ url: DragFollowRecordViewUrl, data });
  }

  // 跟进计划视图
  function addFollowPlanView(data: ViewParams) {
    return CDR.post({ url: AddFollowPlanViewUrl, data });
  }

  function updateFollowPlanView(data: ViewParams) {
    return CDR.post({ url: UpdateFollowPlanViewUrl, data });
  }

  function getFollowPlanViewList(options?: RequestOptions) {
    return CDR.get<ViewItem[]>({ url: GetFollowPlanViewListUrl }, options);
  }

  function getFollowPlanViewDetail(id: string) {
    return CDR.get({ url: `${GetFollowPlanViewDetailUrl}/${id}` });
  }

  function fixedFollowPlanView(id: string) {
    return CDR.get({ url: `${FixedFollowPlanViewUrl}/${id}` });
  }

  function enableFollowPlanView(id: string) {
    return CDR.get({ url: `${EnableFollowPlanViewUrl}/${id}` });
  }

  function deleteFollowPlanView(id: string) {
    return CDR.get({ url: `${DeleteFollowPlanViewUrl}/${id}` });
  }

  function dragFollowPlanView(data: TableDraggedParams) {
    return CDR.post({ url: DragFollowPlanViewUrl, data });
  }

  return {
    getFollowPlanDetail,
    getFollowPLanPage,
    getFollowPlanStatistic,
    getFollowRecordDetail,
    getFollowRecordPage,
    getFollowRecordStatistic,
    deleteFollowRecord,
    getFollowRecordTab,
    getFollowPlanTab,
    deleteFollowPlan,
    updateFollowPlanStatus,
    updateFollowPlan,
    updateFollowRecord,
    addFollowRecord,
    addFollowPlan,
    preCheckImportFollowRecord,
    downloadFollowRecordTemplate,
    importFollowRecord,
    exportFollowRecordAll,
    exportFollowRecordSelected,
    preCheckImportFollowPlan,
    downloadFollowPlanTemplate,
    importFollowPlan,
    exportFollowPlanAll,
    exportFollowPlanSelected,
    getFollowRecordCommentList,
    addFollowRecordComment,
    updateFollowRecordComment,
    deleteFollowRecordComment,
    getFollowPlanCommentList,
    addFollowPlanComment,
    updateFollowPlanComment,
    deleteFollowPlanComment,
    addFollowRecordView,
    updateFollowRecordView,
    getFollowRecordViewList,
    getFollowRecordViewDetail,
    fixedFollowRecordView,
    enableFollowRecordView,
    deleteFollowRecordView,
    dragFollowRecordView,
    addFollowPlanView,
    updateFollowPlanView,
    getFollowPlanViewList,
    getFollowPlanViewDetail,
    fixedFollowPlanView,
    enableFollowPlanView,
    deleteFollowPlanView,
    dragFollowPlanView,
  };
}
