import type { CordysAxios } from '@lib/shared/api/http/Axios';
import {
  AddLeadFollowPlanUrl,
  AddLeadFollowRecordUrl,
  AddLeadUrl,
  AddLeadViewUrl,
  AddPoolLeadViewUrl,
  AssignLeadUrl,
  BatchAssignLeadUrl,
  BatchDeleteLeadPoolUrl,
  BatchDeleteLeadUrl,
  BatchPickLeadUrl,
  BatchToPoolLeadUrl,
  BatchTransferLeadUrl,
  BatchUpdateLeadPoolUrl,
  BatchUpdateLeadUrl,
  DeleteLeadFollowPlanUrl,
  DeleteLeadFollowRecordUrl,
  DeleteLeadPoolUrl,
  DeleteLeadUrl,
  DeleteLeadViewUrl,
  DeletePoolLeadViewUrl,
  DownloadPoolLeadTemplateUrl,
  DownloadTemplateUrl,
  DragLeadViewUrl,
  DragPoolLeadViewUrl,
  EnableLeadViewUrl,
  EnablePoolLeadViewUrl,
  ExportLeadAllUrl,
  ExportLeadPoolAllUrl,
  ExportLeadPoolSelectedUrl,
  ExportLeadSelectedUrl,
  FixedLeadViewUrl,
  FixedPoolLeadViewUrl,
  FreezeLeadUrl,
  GenerateLeadChartUrl,
  GenerateLeadPoolChartUrl,
  GetAdvancedLeadPoolListUrl,
  GetAdvancedSearchLeadDetailUrl,
  GetAdvancedSearchLeadListUrl,
  GetGlobalLeadPoolListUrl,
  GetGlobalSearchLeadListUrl,
  GetLeadFollowPlanListUrl,
  GetLeadFollowPlanUrl,
  GetLeadFollowRecordListUrl,
  GetLeadFollowRecordUrl,
  GetLeadFormConfigUrl,
  GetLeadHeaderListUrl,
  GetLeadListUrl,
  GetLeadPoolFollowRecordListUrl,
  GetLeadPoolListUrl,
  GetLeadStatisticUrl,
  GetLeadTabUrl,
  GetLeadTransitionCustomerListUrl,
  GetLeadTransitionCustomerRecordListUrl,
  GetLeadUrl,
  GetLeadViewDetailUrl,
  GetLeadViewListUrl,
  GetPoolLeadStatisticUrl,
  GetPoolLeadUrl,
  GetPoolLeadViewDetailUrl,
  GetPoolLeadViewListUrl,
  GetPoolOptionsUrl,
  ImportLeadUrl,
  ImportPoolLeadUrl,
  LeadTransitionCustomerUrl,
  MoveToPoolLeadUrl,
  PickLeadUrl,
  PreCheckImportUrl,
  PreCheckPoolLeadImportUrl,
  ReTransitionCustomerUrl,
  TransformLeadUrl,
  UnfreezeLeadUrl,
  UpdateLeadFollowPlanStatusUrl,
  UpdateLeadFollowPlanUrl,
  UpdateLeadFollowRecordUrl,
  UpdateLeadStatusUrl,
  UpdateLeadUrl,
  UpdateLeadViewUrl,
  UpdatePoolLeadViewUrl,
} from '@lib/shared/api/requrls/lead';
import { CustomerFollowPlanStatusEnum } from '@lib/shared/enums/customerEnum';
import type {
  ChartResponseDataItem,
  CommonList,
  GenerateChartParams,
  ImportUploadParams,
  TableDraggedParams,
  TableExportParams,
  TableExportSelectedParams,
  TableStatisticQuery,
  TableStatisticResponse,
} from '@lib/shared/models/common';
import type {
  BatchMoveToPublicPoolParams,
  BatchUpdatePoolAccountParams,
  CustomerContractTableParams,
  CustomerFollowPlanTableParams,
  CustomerFollowRecordTableParams,
  CustomerListItem,
  CustomerTabHidden,
  CustomerTableParams,
  FollowDetailItem,
  MoveToPublicPoolParams,
  PoolTableExportParams,
  SaveCustomerFollowPlanParams,
  SaveCustomerFollowRecordParams,
  TransferParams,
  UpdateCustomerFollowPlanParams,
  UpdateCustomerFollowRecordParams,
  UpdateFollowPlanStatusParams,
} from '@lib/shared/models/customer';
import type {
  AssignLeadParams,
  BatchAssignLeadParams,
  BatchPickLeadParams,
  ConvertLeadParams,
  FreezeLeadParams,
  LeadDetail,
  LeadListItem,
  LeadPoolListItem,
  LeadPoolTableParams,
  LeadTransitionCustomerParams,
  LeadTransitionCustomerRecordRes,
  PickLeadParams,
  SaveLeadParams,
  UnfreezeLeadParams,
  UpdateLeadParams,
} from '@lib/shared/models/lead';
import type { FormDesignConfigDetailParams, LeadPoolItem } from '@lib/shared/models/system/module';
import { ValidateInfo } from '@lib/shared/models/system/org';
import type { ViewItem, ViewParams } from '@lib/shared/models/view';
import type { RequestOptions } from '@lib/shared/types/axios';

export default function useProductApi(CDR: CordysAxios) {
  // 添加线索
  function addLead(data: SaveLeadParams) {
    return CDR.post({ url: AddLeadUrl, data });
  }

  // 更新线索
  function updateLead(data: UpdateLeadParams, approvalTaskId?: string) {
    return CDR.post({ url: UpdateLeadUrl, data, params: { approvalTaskId } });
  }

  // 更新线索状态
  function updateLeadStatus(data: { id: string; stage: string; comment?: string }) {
    return CDR.post({ url: UpdateLeadStatusUrl, data });
  }

  // 获取线索列表
  function getLeadList(data: CustomerTableParams, options?: RequestOptions) {
    return CDR.post<CommonList<LeadListItem>>({ url: GetLeadListUrl, data }, options);
  }

  function getLeadStatistic(data: TableStatisticQuery) {
    return CDR.post<TableStatisticResponse>({ url: GetLeadStatisticUrl, data }, { ignoreCancelToken: true });
  }

  // 获取线索转为客户列表
  function getLeadTransitionCustomerList(data: CustomerTableParams) {
    return CDR.post<CommonList<LeadListItem>>({ url: GetLeadTransitionCustomerListUrl, data });
  }

  // 批量转移线索
  function batchTransferLead(data: TransferParams) {
    return CDR.post({ url: BatchTransferLeadUrl, data });
  }

  // 线索合并客户
  function reTransitionCustomer(data: { clueIds: (string | number)[]; customerId: string }) {
    return CDR.post({ url: ReTransitionCustomerUrl, data });
  }

  // 批量移入线索池
  function batchToLeadPool(data: BatchMoveToPublicPoolParams) {
    return CDR.post({ url: BatchToPoolLeadUrl, data });
  }

  // 移入线索池
  function moveToLeadPool(data: MoveToPublicPoolParams) {
    return CDR.post({ url: MoveToPoolLeadUrl, data });
  }

  // 导出全量线索池列表
  function exportLeadPoolAll(data: PoolTableExportParams) {
    return CDR.post({ url: ExportLeadPoolAllUrl, data });
  }

  // 导出选中线索池列表
  function exportLeadPoolSelected(data: TableExportSelectedParams) {
    return CDR.post({ url: ExportLeadPoolSelectedUrl, data });
  }

  // 批量删除线索
  function batchDeleteLead(data: string[]) {
    return CDR.post({ url: BatchDeleteLeadUrl, data });
  }

  // 获取线索表单配置
  function getLeadFormConfig(_id?: string, approvalTaskId?: string, commentMentionId?: string) {
    return CDR.get<FormDesignConfigDetailParams>({
      url: GetLeadFormConfigUrl,
      params: { approvalTaskId, commentMentionId },
    });
  }

  // 获取线索详情
  function getLead(id: string, approvalTaskId?: string, commentMentionId?: string) {
    return CDR.get<LeadDetail>({ url: `${GetLeadUrl}/${id}`, params: { approvalTaskId, commentMentionId } });
  }

  // 删除线索
  function deleteLead(id: string) {
    return CDR.get({ url: `${DeleteLeadUrl}/${id}` });
  }

  // 转为客户
  function LeadTransitionCustomer(data: LeadTransitionCustomerParams) {
    return CDR.post({ url: LeadTransitionCustomerUrl, data });
  }

  // 添加线索跟进记录
  function addLeadFollowRecord(data: SaveCustomerFollowRecordParams) {
    return CDR.post({ url: AddLeadFollowRecordUrl, data });
  }

  // 更新线索跟进记录
  function updateLeadFollowRecord(data: UpdateCustomerFollowRecordParams) {
    return CDR.post({ url: UpdateLeadFollowRecordUrl, data });
  }

  // 获取线索跟进记录列表
  function getLeadFollowRecordList(data: CustomerFollowRecordTableParams) {
    return CDR.post<CommonList<FollowDetailItem>>({ url: GetLeadFollowRecordListUrl, data });
  }

  // 删除线索跟进记录
  function deleteLeadFollowRecord(id: string) {
    return CDR.get({ url: `${DeleteLeadFollowRecordUrl}/${id}` });
  }

  // 获取线索跟进记录详情
  function getLeadFollowRecord(id: string) {
    return CDR.get<FollowDetailItem>({ url: `${GetLeadFollowRecordUrl}/${id}` });
  }

  // 添加线索跟进计划
  function addLeadFollowPlan(data: SaveCustomerFollowPlanParams) {
    return CDR.post({ url: AddLeadFollowPlanUrl, data });
  }

  // 更新线索跟进计划
  function updateLeadFollowPlan(data: UpdateCustomerFollowPlanParams) {
    return CDR.post({ url: UpdateLeadFollowPlanUrl, data });
  }

  // 删除线索跟进计划
  function deleteLeadFollowPlan(id: string) {
    return CDR.get({ url: `${DeleteLeadFollowPlanUrl}/${id}` });
  }

  // 获取线索跟进计划列表
  function getLeadFollowPlanList(data: CustomerFollowPlanTableParams) {
    return CDR.post<CommonList<FollowDetailItem>>({ url: GetLeadFollowPlanListUrl, data });
  }

  // 获取线索跟进计划详情
  function getLeadFollowPlan(id: string) {
    return CDR.get<FollowDetailItem>({ url: `${GetLeadFollowPlanUrl}/${id}` });
  }

  // 更新线索跟进计划状态
  function updateLeadFollowPlanStatus(data: UpdateFollowPlanStatusParams) {
    return CDR.post({ url: UpdateLeadFollowPlanStatusUrl, data });
  }

  // 取消跟进计划
  function cancelLeadFollowPlan(id: string) {
    return updateLeadFollowPlanStatus({ id, status: CustomerFollowPlanStatusEnum.CANCELLED });
  }

  // 获取线索负责人列表
  function getLeadHeaderList(data: CustomerContractTableParams) {
    return CDR.get({ url: `${GetLeadHeaderListUrl}/${data.sourceId}` });
  }

  // 线索池领取线索
  function pickLead(data: PickLeadParams) {
    return CDR.post({ url: PickLeadUrl, data });
  }

  // 获取线索池线索列表
  function getLeadPoolList(data: LeadPoolTableParams) {
    return CDR.post<CommonList<LeadPoolListItem>>({ url: GetLeadPoolListUrl, data });
  }

  function getLeadPoolStatistic(data: TableStatisticQuery & { poolId: string }) {
    return CDR.post<TableStatisticResponse>({ url: GetPoolLeadStatisticUrl, data }, { ignoreCancelToken: true });
  }

  // 批量领取线索池线索
  function batchPickLead(data: BatchPickLeadParams) {
    return CDR.post({ url: BatchPickLeadUrl, data });
  }

  // 批量删除线索池线索
  function batchDeleteLeadPool(data: string[]) {
    return CDR.post({ url: BatchDeleteLeadPoolUrl, data });
  }

  // 批量分配线索池线索
  function batchAssignLead(data: BatchAssignLeadParams) {
    return CDR.post({ url: BatchAssignLeadUrl, data });
  }

  // 批量更新线索池线索
  function batchUpdateLeadPool(data: BatchUpdatePoolAccountParams) {
    return CDR.post({ url: BatchUpdateLeadPoolUrl, data });
  }

  // 分配线索池线索
  function assignLead(data: AssignLeadParams) {
    return CDR.post({ url: AssignLeadUrl, data });
  }

  // 冻结线索池线索
  function freezeLead(data: FreezeLeadParams) {
    return CDR.post({ url: FreezeLeadUrl, data });
  }

  // 解冻线索池线索
  function unfreezeLead(data: UnfreezeLeadParams) {
    return CDR.post({ url: UnfreezeLeadUrl, data });
  }

  // 获取当前用户线索池选项
  function getPoolOptions() {
    return CDR.get<LeadPoolItem[]>({ url: GetPoolOptionsUrl });
  }

  // 删除线索池线索
  function deleteLeadPool(id: string) {
    return CDR.get({ url: `${DeleteLeadPoolUrl}/${id}` });
  }

  // 获取线索池跟进记录列表
  function getLeadPoolFollowRecordList(data: CustomerFollowRecordTableParams) {
    return CDR.post<CommonList<FollowDetailItem>>({ url: GetLeadPoolFollowRecordListUrl, data });
  }

  // 获取线索池详情
  function getPoolLead(id: string, approvalTaskId?: string, commentMentionId?: string) {
    return CDR.get<LeadDetail>({ url: `${GetPoolLeadUrl}/${id}`, params: { approvalTaskId, commentMentionId } });
  }

  // 生成线索池图表
  function generateLeadPoolChart(data: GenerateChartParams) {
    return CDR.post<ChartResponseDataItem[]>({ url: GenerateLeadPoolChartUrl, data });
  }

  // 获取线索tab显隐藏
  function getLeadTab() {
    return CDR.get<CustomerTabHidden>({ url: GetLeadTabUrl });
  }

  // 导出全量线索列表
  function exportLeadAll(data: TableExportParams) {
    return CDR.post({ url: ExportLeadAllUrl, data });
  }

  // 导出选中线索列表
  function exportLeadSelected(data: TableExportSelectedParams) {
    return CDR.post({ url: ExportLeadSelectedUrl, data });
  }

  // 转换线索
  function transformLead(data: ConvertLeadParams) {
    return CDR.post({ url: TransformLeadUrl, data });
  }

  // 生成线索图表
  function generateLeadChart(data: GenerateChartParams) {
    return CDR.post<ChartResponseDataItem[]>({ url: GenerateLeadChartUrl, data });
  }

  // 视图
  function addLeadView(data: ViewParams) {
    return CDR.post({ url: AddLeadViewUrl, data });
  }

  function updateLeadView(data: ViewParams) {
    return CDR.post({ url: UpdateLeadViewUrl, data });
  }

  function getLeadViewList() {
    return CDR.get<ViewItem[]>({ url: GetLeadViewListUrl });
  }

  function getLeadViewDetail(id: string) {
    return CDR.get({ url: `${GetLeadViewDetailUrl}/${id}` });
  }

  function fixedLeadView(id: string) {
    return CDR.get({ url: `${FixedLeadViewUrl}/${id}` });
  }

  function enableLeadView(id: string) {
    return CDR.get({ url: `${EnableLeadViewUrl}/${id}` });
  }

  function deleteLeadView(id: string) {
    return CDR.get({ url: `${DeleteLeadViewUrl}/${id}` });
  }

  function dragLeadView(data: TableDraggedParams) {
    return CDR.post({ url: DragLeadViewUrl, data });
  }

  function preCheckImportLead(params: ImportUploadParams) {
    return CDR.uploadFile<{ data: ValidateInfo }>({ url: PreCheckImportUrl }, params, 'file');
  }

  function downloadLeadTemplate() {
    return CDR.get(
      {
        url: DownloadTemplateUrl,
        responseType: 'blob',
      },
      { isTransformResponse: false, isReturnNativeResponse: true }
    );
  }

  function importLead(params: ImportUploadParams) {
    return CDR.uploadFile({ url: ImportLeadUrl }, params, 'file');
  }

  function preCheckImportPoolLead(params: ImportUploadParams) {
    return CDR.uploadFile<{ data: ValidateInfo }>({ url: PreCheckPoolLeadImportUrl }, params, 'file');
  }

  function downloadPoolLeadTemplate() {
    return CDR.get(
      {
        url: DownloadPoolLeadTemplateUrl,
        responseType: 'blob',
      },
      { isTransformResponse: false, isReturnNativeResponse: true }
    );
  }

  function importPoolLead(params: ImportUploadParams) {
    return CDR.uploadFile({ url: ImportPoolLeadUrl }, params, 'file');
  }

  function getAdvancedSearchLeadList(data: CustomerTableParams) {
    return CDR.post<CommonList<LeadListItem>>({ url: GetAdvancedSearchLeadListUrl, data }, { ignoreCancelToken: true });
  }

  function getAdvancedSearchLeadDetail(data: CustomerTableParams) {
    return CDR.post<CommonList<LeadListItem>>({ url: GetAdvancedSearchLeadDetailUrl, data });
  }

  function getAdvancedLeadPoolList(data: LeadPoolTableParams) {
    return CDR.post<CommonList<LeadPoolListItem>>(
      { url: GetAdvancedLeadPoolListUrl, data },
      { ignoreCancelToken: true }
    );
  }

  function getGlobalSearchLeadList(data: CustomerTableParams) {
    return CDR.post<CommonList<LeadListItem>>({ url: GetGlobalSearchLeadListUrl, data }, { ignoreCancelToken: true });
  }

  function getGlobalLeadPoolList(data: LeadPoolTableParams) {
    return CDR.post<CommonList<LeadPoolListItem>>({ url: GetGlobalLeadPoolListUrl, data }, { ignoreCancelToken: true });
  }

  // 线索池视图
  function addLeadPoolView(data: ViewParams) {
    return CDR.post({ url: AddPoolLeadViewUrl, data });
  }

  function updateLeadPoolView(data: ViewParams) {
    return CDR.post({ url: UpdatePoolLeadViewUrl, data });
  }

  function getLeadPoolViewList() {
    return CDR.get<ViewItem[]>({ url: GetPoolLeadViewListUrl });
  }

  function getLeadPoolViewDetail(id: string) {
    return CDR.get({ url: `${GetPoolLeadViewDetailUrl}/${id}` });
  }

  function fixedLeadPoolView(id: string) {
    return CDR.get({ url: `${FixedPoolLeadViewUrl}/${id}` });
  }

  function enableLeadPoolView(id: string) {
    return CDR.get({ url: `${EnablePoolLeadViewUrl}/${id}` });
  }

  function deleteLeadPoolView(id: string) {
    return CDR.get({ url: `${DeletePoolLeadViewUrl}/${id}` });
  }

  function dragLeadPoolView(data: TableDraggedParams) {
    return CDR.post({ url: DragPoolLeadViewUrl, data });
  }

  // 批量更新线索
  function batchUpdateLead(data: BatchUpdatePoolAccountParams) {
    return CDR.post({ url: BatchUpdateLeadUrl, data });
  }

  // 获取线索转换客户记录
  function getLeadTransitionCustomerRecordList(id: string) {
    return CDR.get<LeadTransitionCustomerRecordRes>({ url: `${GetLeadTransitionCustomerRecordListUrl}/${id}` });
  }

  return {
    addLead,
    updateLead,
    updateLeadStatus,
    getLeadList,
    getLeadStatistic,
    batchTransferLead,
    batchToLeadPool,
    batchDeleteLead,
    getLeadFormConfig,
    getLead,
    deleteLead,
    LeadTransitionCustomer,
    addLeadFollowRecord,
    updateLeadFollowRecord,
    getLeadFollowRecordList,
    deleteLeadFollowRecord,
    getLeadFollowRecord,
    addLeadFollowPlan,
    updateLeadFollowPlan,
    deleteLeadFollowPlan,
    getLeadFollowPlanList,
    getLeadFollowPlan,
    cancelLeadFollowPlan,
    getLeadHeaderList,
    pickLead,
    getLeadPoolList,
    getLeadPoolStatistic,
    batchPickLead,
    batchDeleteLeadPool,
    batchAssignLead,
    assignLead,
    freezeLead,
    unfreezeLead,
    getPoolOptions,
    deleteLeadPool,
    getLeadPoolFollowRecordList,
    getPoolLead,
    getLeadTab,
    updateLeadFollowPlanStatus,
    exportLeadAll,
    exportLeadSelected,
    getLeadTransitionCustomerList,
    reTransitionCustomer,
    moveToLeadPool,
    addLeadView,
    deleteLeadView,
    fixedLeadView,
    getLeadViewDetail,
    getLeadViewList,
    updateLeadView,
    enableLeadView,
    dragLeadView,
    preCheckImportLead,
    downloadLeadTemplate,
    importLead,
    preCheckImportPoolLead,
    downloadPoolLeadTemplate,
    importPoolLead,
    getAdvancedSearchLeadList,
    getAdvancedLeadPoolList,
    getAdvancedSearchLeadDetail,
    getGlobalLeadPoolList,
    getGlobalSearchLeadList,
    exportLeadPoolAll,
    exportLeadPoolSelected,
    transformLead,
    batchUpdateLeadPool,
    addLeadPoolView,
    deleteLeadPoolView,
    fixedLeadPoolView,
    getLeadPoolViewDetail,
    getLeadPoolViewList,
    updateLeadPoolView,
    enableLeadPoolView,
    dragLeadPoolView,
    batchUpdateLead,
    generateLeadChart,
    generateLeadPoolChart,
    getLeadTransitionCustomerRecordList,
  };
}
