import type { CordysAxios } from '@lib/shared/api/http/Axios';
import {
  AddCustomerCapacityUrl,
  AddCustomerPoolUrl,
  AddLeadCapacityUrl,
  AddLeadPoolUrl,
  addOpportunityRuleUrl,
  AddReasonUrl,
  CheckRepeatUrl,
  DeleteAttachmentUrl,
  DeleteCustomerCapacityUrl,
  DeleteCustomerPoolUrl,
  DeleteLeadCapacityUrl,
  DeleteLeadPoolUrl,
  deleteOpportunityUrl,
  DeleteReasonUrl,
  DownloadAttachmentUrl,
  DownloadPictureUrl,
  GetAdvancedSwitchUrl,
  GetCustomerCapacityPageUrl,
  GetCustomerPoolPageUrl,
  GetFieldBusinessTitleListUrl,
  GetFieldConfigUrl,
  GetFieldContactListUrl,
  GetFieldContractListUrl,
  GetFieldContractPaymentPlanListUrl,
  GetFieldContractPaymentRecordListUrl,
  GetFieldCustomerListUrl,
  GetFieldCustomFormListUrl,
  GetFieldDeptTreeUrl,
  GetFieldDeptUerTreeUrl,
  GetFieldDisplayListUrl,
  GetFieldInvoiceListUrl,
  GetFieldLeadListUrl,
  GetFieldOpportunityListUrl,
  GetFieldOrderListUrl,
  GetFieldPriceListUrl,
  GetFieldProductListUrl,
  GetFieldQuotationListUrl,
  GetFieldRefDetailListUrl,
  GetFormDesignConfigUrl,
  GetFormDetailTabOptionsUrl,
  GetFormDetailTabPageUrl,
  GetLeadCapacityPageUrl,
  GetLeadPoolPageUrl,
  GetModuleMaskSearchConfigUrl,
  getModuleNavConfigListUrl,
  GetModuleTopNavListUrl,
  getOpportunityListUrl,
  GetReasonConfigUrl,
  GetReasonUrl,
  GetSearchConfigUrl,
  ModuleMaskSearchConfigUrl,
  moduleNavListSortUrl,
  ModuleRoleTreeUrl,
  ModuleUserDeptTreeUrl,
  NoPickCustomerPoolUrl,
  NoPickLeadPoolUrl,
  PreviewAttachmentUrl,
  PreviewPictureUrl,
  PreviewRichTextImageUrl,
  QuickUpdateCustomerPoolUrl,
  QuickUpdateLeadPoolUrl,
  ResetSearchConfigUrl,
  SaveFormDesignConfigUrl,
  SearchConfigUrl,
  SetDisplayAdvancedUrl,
  SetModuleTopNavSortUrl,
  SortReasonUrl,
  SwitchCustomerPoolStatusUrl,
  SwitchLeadPoolStatusUrl,
  switchOpportunityStatusUrl,
  toggleModuleNavStatusUrl,
  UpdateCustomerCapacityUrl,
  UpdateCustomerPoolUrl,
  UpdateLeadCapacityUrl,
  UpdateLeadPoolUrl,
  updateOpportunityRuleUrl,
  UpdateReasonEnableUrl,
  UpdateReasonUrl,
  UploadRichTextImageUrl,
  UploadTempAttachmentUrl,
  UploadTempFileUrl,
} from '@lib/shared/api/requrls/system/module';
import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
import { ModuleConfigEnum, ReasonTypeEnum } from '@lib/shared/enums/moduleEnum';
import type {
  CommonList,
  TableQueryParams,
  TableStatisticQuery,
  TableStatisticResponse,
} from '@lib/shared/models/common';
import type { BusinessTitleItem, ContractItem, PaymentPlanItem, PaymentRecordItem } from '@lib/shared/models/contract';
import type { CustomerContractListItem, CustomerListItem } from '@lib/shared/models/customer';
import { type CustomFormDetail, CustomFormPageItem } from '@lib/shared/models/customForm';
import type { LeadListItem } from '@lib/shared/models/lead';
import type { QuotationItem } from '@lib/shared/models/opportunity';
import type { OrderItem } from '@lib/shared/models/order';
import type { ProductListItem } from '@lib/shared/models/product';
import type { RichTextImageUploadParams, RichTextImageUploadResult } from '@lib/shared/models/richText';
import type {
  CapacityItem,
  CapacityParams,
  CheckRepeatInfo,
  CheckRepeatParams,
  DefaultSearchSetFormModel,
  FormDesignConfigDetailParams,
  FormDesignDataSourceTableQueryParams,
  FormDetailTabOption,
  FormDetailTabPageQuery,
  GetRefDataSourceFieldParams,
  LeadPoolItem,
  LeadPoolParams,
  ModuleNavBaseInfoItem,
  ModuleNavTopItem,
  ModuleSortParams,
  OpportunityItem,
  OpportunityParams,
  ReasonConfig,
  ReasonItem,
  ReasonParams,
  RefDataSourceFieldItem,
  SaveFormDesignConfigParams,
  SortReasonParams,
  UpdateReasonEnableParams,
} from '@lib/shared/models/system/module';
import type { DeptUserTreeNode } from '@lib/shared/models/system/role';
import type { Result } from '@lib/shared/types/axios';

export default function useProductApi(CDR: CordysAxios) {
  // 模块首页-导航模块列表
  function getModuleNavConfigList(data: { organizationId: string }) {
    return CDR.post<ModuleNavBaseInfoItem[]>({ url: getModuleNavConfigListUrl, data });
  }

  // 模块首页-导航模块排序
  function moduleNavListSort(data: ModuleSortParams) {
    return CDR.post({ url: moduleNavListSortUrl, data });
  }

  // 模块首页-导航模块状态切换
  function toggleModuleNavStatus(id: string) {
    return CDR.get({ url: `${toggleModuleNavStatusUrl}/${id}` });
  }

  // 模块首页-顶导配置列表
  function getModuleTopNavList() {
    return CDR.get<ModuleNavTopItem[]>({ url: GetModuleTopNavListUrl });
  }

  // 模块首页-导航模块排序
  function setTopNavListSort(data: ModuleSortParams) {
    return CDR.post({ url: SetModuleTopNavSortUrl, data });
  }

  // 获取部门用户树
  function getModuleUserDeptTree(params?: { includeDisabled?: boolean }) {
    return CDR.get<DeptUserTreeNode[]>({ url: ModuleUserDeptTreeUrl, params });
  }
  // 获取角色树
  function getModuleRoleTree() {
    return CDR.get<DeptUserTreeNode[]>({ url: ModuleRoleTreeUrl });
  }

  // 模块-商机-商机规则列表
  function getOpportunityRuleList(data: TableQueryParams) {
    return CDR.post<CommonList<OpportunityItem>>({ url: getOpportunityListUrl, data });
  }

  // 模块-商机-添加商机规则
  function addOpportunityRule(data: OpportunityParams) {
    return CDR.post({ url: addOpportunityRuleUrl, data });
  }

  // 模块-商机-更新商机规则
  function updateOpportunityRule(data: OpportunityParams) {
    return CDR.post({ url: updateOpportunityRuleUrl, data });
  }

  // 模块-商机-更新商机规则状态
  function switchOpportunityStatus(ruleId: string) {
    return CDR.get({ url: `${switchOpportunityStatusUrl}/${ruleId}` });
  }

  // 模块-商机-删除商机规则
  function deleteOpportunity(ruleId: string) {
    return CDR.get({ url: `${deleteOpportunityUrl}/${ruleId}` });
  }

  // 线索池相关API
  function getLeadPoolPage(data: TableQueryParams) {
    return CDR.post<CommonList<LeadPoolItem>>({ url: GetLeadPoolPageUrl, data });
  }

  function addLeadPool(data: LeadPoolParams) {
    return CDR.post({ url: AddLeadPoolUrl, data });
  }

  function updateLeadPool(data: LeadPoolParams, quick = false) {
    return CDR.post({ url: quick ? QuickUpdateLeadPoolUrl : UpdateLeadPoolUrl, data });
  }

  function switchLeadPoolStatus(id: string) {
    return CDR.get({ url: `${SwitchLeadPoolStatusUrl}/${id}` });
  }

  function deleteModuleLeadPool(id: string) {
    return CDR.get({ url: `${DeleteLeadPoolUrl}/${id}` });
  }

  function noPickLeadPool(id: string) {
    return CDR.get({ url: `${NoPickLeadPoolUrl}/${id}` });
  }

  // 库容相关API
  function getCapacityPage(type: ModuleConfigEnum) {
    return CDR.get<CapacityItem[]>({
      url: type === ModuleConfigEnum.LEAD_MANAGEMENT ? GetLeadCapacityPageUrl : GetCustomerCapacityPageUrl,
    });
  }

  function deleteCapacity(id: string, type: ModuleConfigEnum) {
    return CDR.get({
      url: `${type === ModuleConfigEnum.LEAD_MANAGEMENT ? DeleteLeadCapacityUrl : DeleteCustomerCapacityUrl}/${id}`,
    });
  }

  function updateCapacity(data: CapacityParams, type: ModuleConfigEnum) {
    return CDR.post({
      url: type === ModuleConfigEnum.LEAD_MANAGEMENT ? UpdateLeadCapacityUrl : UpdateCustomerCapacityUrl,
      data,
    });
  }

  function addCapacity(data: CapacityParams, type: ModuleConfigEnum) {
    return CDR.post({
      url: type === ModuleConfigEnum.LEAD_MANAGEMENT ? AddLeadCapacityUrl : AddCustomerCapacityUrl,
      data,
    });
  }

  // 公海相关API
  function getCustomerPoolPage(data: TableQueryParams) {
    return CDR.post<CommonList<LeadPoolItem>>({ url: GetCustomerPoolPageUrl, data });
  }

  function addCustomerPool(data: LeadPoolParams) {
    return CDR.post({ url: AddCustomerPoolUrl, data });
  }

  function updateCustomerPool(data: LeadPoolParams, quick = false) {
    return CDR.post({ url: quick ? QuickUpdateCustomerPoolUrl : UpdateCustomerPoolUrl, data });
  }

  function switchCustomerPoolStatus(id: string) {
    return CDR.get({ url: `${SwitchCustomerPoolStatusUrl}/${id}` });
  }

  function deleteCustomerPool(id: string) {
    return CDR.get({ url: `${DeleteCustomerPoolUrl}/${id}` });
  }

  function noPickCustomerPool(id: string) {
    return CDR.get({ url: `${NoPickCustomerPoolUrl}/${id}` });
  }

  // 表单设计
  function saveFormDesignConfig(data: SaveFormDesignConfigParams) {
    return CDR.post({ url: SaveFormDesignConfigUrl, data });
  }

  function getFormDesignConfig(id: string) {
    return CDR.get<FormDesignConfigDetailParams>(
      { url: `${GetFormDesignConfigUrl}/${id}` },
      { ignoreCancelToken: true }
    );
  }

  // 获取当前表单可配置的内置标签及关联表单候选项。
  function getFormDetailTabOptions(formKey: string) {
    return CDR.get<FormDetailTabOption[]>({ url: `${GetFormDetailTabOptionsUrl}/${formKey}` });
  }

  // 系统表单传 FormDesignKeyEnum，自定义表单传 customFormId。
  function getFormDetailTabPage<T = any>(formKey: string, resourceId: string, data: FormDetailTabPageQuery) {
    return CDR.post<CommonList<T>>({ url: `${GetFormDetailTabPageUrl}/${formKey}/${resourceId}/page`, data });
  }

  // 详情关联标签金额统计（商机、合同、订单、回款记录标签支持），查询条件与标签分页接口保持一致。
  function getFormDetailTabStatistic(
    formKey: string,
    resourceId: string,
    data: FormDetailTabPageQuery & TableStatisticQuery
  ) {
    return CDR.post<TableStatisticResponse>({
      url: `${GetFormDetailTabPageUrl}/${formKey}/${resourceId}/statistic`,
      data,
    });
  }

  function getFieldDeptUerTree(params?: { includeDisabled?: boolean }) {
    return CDR.get<DeptUserTreeNode[]>({ url: GetFieldDeptUerTreeUrl, params });
  }

  function getFieldDeptTree() {
    return CDR.get<DeptUserTreeNode[]>({ url: GetFieldDeptTreeUrl }, { ignoreCancelToken: true });
  }

  function getFieldLeadList(data: FormDesignDataSourceTableQueryParams) {
    return CDR.post<CommonList<LeadListItem>>({ url: GetFieldLeadListUrl, data });
  }

  function getFieldContractList(data: FormDesignDataSourceTableQueryParams) {
    return CDR.post<CommonList<ContractItem>>({ url: GetFieldContractListUrl, data });
  }

  function getFieldInvoiceList(data: FormDesignDataSourceTableQueryParams) {
    return CDR.post<CommonList<ContractItem>>({ url: GetFieldInvoiceListUrl, data });
  }

  function getFieldContractPaymentPlanList(data: FormDesignDataSourceTableQueryParams) {
    return CDR.post<CommonList<PaymentPlanItem>>({ url: GetFieldContractPaymentPlanListUrl, data });
  }

  function getFieldContractPaymentRecordList(data: FormDesignDataSourceTableQueryParams) {
    return CDR.post<CommonList<PaymentRecordItem>>({ url: GetFieldContractPaymentRecordListUrl, data });
  }

  function getFieldContactList(data: FormDesignDataSourceTableQueryParams) {
    return CDR.post<CommonList<CustomerContractListItem>>({ url: GetFieldContactListUrl, data });
  }

  function getFieldCustomerList(data: FormDesignDataSourceTableQueryParams) {
    return CDR.post<CommonList<CustomerListItem>>({ url: GetFieldCustomerListUrl, data });
  }

  function getFieldOpportunityList(data: FormDesignDataSourceTableQueryParams) {
    return CDR.post<CommonList<OpportunityItem>>({ url: GetFieldOpportunityListUrl, data });
  }

  function getFieldProductList(data: FormDesignDataSourceTableQueryParams) {
    return CDR.post<CommonList<ProductListItem>>({ url: GetFieldProductListUrl, data });
  }

  function getFieldCustomFormList(data: FormDesignDataSourceTableQueryParams) {
    return CDR.post<CommonList<CustomFormPageItem>>({ url: GetFieldCustomFormListUrl, data });
  }

  function checkRepeat(data: CheckRepeatParams) {
    return CDR.post<CheckRepeatInfo>({ url: CheckRepeatUrl, data }, { ignoreCancelToken: true });
  }

  function uploadRichTextImage(file: File, params: RichTextImageUploadParams) {
    return CDR.uploadFile<Result<RichTextImageUploadResult>>(
      { url: UploadRichTextImageUrl },
      { fileList: [file], formFields: { ...params } }
    );
  }

  function previewRichTextImage(id: string, signal: AbortSignal, approvalTaskId?: string) {
    return CDR.get<Blob>(
      {
        url: `${PreviewRichTextImageUrl}/${id}`,
        responseType: 'blob',
        headers: approvalTaskId ? { 'Approval-Task-Id': approvalTaskId } : undefined,
        signal,
      },
      { isTransformResponse: false, ignoreCancelToken: true, noErrorTip: true }
    );
  }

  function uploadTempFile(file: File | null) {
    return CDR.uploadFile<Result<string[]>>({ url: UploadTempFileUrl }, { fileList: [file] }, 'files', true);
  }

  function uploadTempAttachment(file: File | null) {
    return CDR.uploadFile<Result<string[]>>({ url: UploadTempAttachmentUrl }, { fileList: [file] }, 'files', true);
  }

  function previewAttachment(id: string) {
    return CDR.get({ url: `${PreviewAttachmentUrl}/${id}` });
  }

  function downloadAttachment(id: string) {
    return CDR.get({ url: `${DownloadAttachmentUrl}/${id}`, responseType: 'blob' }, { isTransformResponse: false });
  }

  function deleteAttachment(id: string) {
    return CDR.get({ url: `${DeleteAttachmentUrl}/${id}` });
  }

  function previewPicture(id: string) {
    return CDR.get({ url: `${PreviewPictureUrl}/${id}` });
  }

  function downloadPicture(id: string) {
    return CDR.get({ url: `${DownloadPictureUrl}/${id}` });
  }

  // 模块配置-原因配置
  function getReasonList(type: ReasonTypeEnum) {
    return CDR.get<ReasonItem[]>({ url: `${GetReasonUrl}/${type}` });
  }

  function addReason(data: ReasonParams) {
    return CDR.post({ url: AddReasonUrl, data });
  }

  function updateReason(data: ReasonParams) {
    return CDR.post({ url: UpdateReasonUrl, data });
  }

  function deleteReasonItem(id: string) {
    return CDR.get({ url: `${DeleteReasonUrl}/${id}` });
  }

  function getReasonConfig(type: ReasonTypeEnum) {
    return CDR.get<ReasonConfig>({ url: `${GetReasonConfigUrl}/${type}` });
  }

  function updateReasonEnable(data: UpdateReasonEnableParams) {
    return CDR.post<ReasonConfig>({ url: UpdateReasonEnableUrl, data });
  }

  function sortReason(data: SortReasonParams) {
    return CDR.post({ url: SortReasonUrl, data });
  }

  function searchConfig(data: DefaultSearchSetFormModel) {
    return CDR.post({ url: SearchConfigUrl, data });
  }

  function getSearchConfig() {
    return CDR.get<DefaultSearchSetFormModel>({ url: GetSearchConfigUrl });
  }

  function resetSearchConfig() {
    return CDR.get({ url: ResetSearchConfigUrl });
  }

  function moduleSearchMaskConfig(data: Record<string, any>) {
    return CDR.post({ url: ModuleMaskSearchConfigUrl, data });
  }

  function getModuleSearchMaskConfig() {
    return CDR.get<Pick<DefaultSearchSetFormModel, 'searchFields'>>({ url: GetModuleMaskSearchConfigUrl });
  }

  function getFieldPriceList(data: FormDesignDataSourceTableQueryParams) {
    return CDR.post<CommonList<LeadListItem>>({ url: GetFieldPriceListUrl, data });
  }

  function getFieldQuotationList(data: FormDesignDataSourceTableQueryParams) {
    return CDR.post<CommonList<QuotationItem>>({ url: GetFieldQuotationListUrl, data });
  }

  function getFieldOrderList(data: FormDesignDataSourceTableQueryParams) {
    return CDR.post<CommonList<OrderItem>>({ url: GetFieldOrderListUrl, data });
  }

  function getFieldDisplayList(formKey: FormDesignKeyEnum | string) {
    return CDR.get<FormDesignConfigDetailParams>({ url: `${GetFieldDisplayListUrl}/${formKey}` });
  }

  function getFieldBusinessTitleList(data: FormDesignDataSourceTableQueryParams) {
    return CDR.post<CommonList<BusinessTitleItem>>({ url: GetFieldBusinessTitleListUrl, data });
  }

  function getDatasourceRefDetailList(data: GetRefDataSourceFieldParams) {
    return CDR.post<RefDataSourceFieldItem[]>({ url: GetFieldRefDetailListUrl, data }, { ignoreCancelToken: true });
  }

  // 设置高级筛选开关
  function setDisplayAdvanced() {
    return CDR.get({ url: SetDisplayAdvancedUrl });
  }

  // 高级筛选开关
  function getAdvancedSwitch() {
    return CDR.get({ url: GetAdvancedSwitchUrl });
  }

  function getDatasourceFieldConfig(
    type: FormDesignKeyEnum | string,
    approvalTaskId?: string,
    commentMentionId?: string
  ) {
    return CDR.get<FormDesignConfigDetailParams | CustomFormDetail>({
      url: `${GetFieldConfigUrl}/${type}`,
      params: { approvalTaskId, commentMentionId },
    });
  }

  return {
    getFieldDisplayList,
    getModuleNavConfigList,
    moduleNavListSort,
    toggleModuleNavStatus,
    getModuleUserDeptTree,
    getModuleRoleTree,
    getOpportunityRuleList,
    addOpportunityRule,
    updateOpportunityRule,
    switchOpportunityStatus,
    deleteOpportunity,
    getLeadPoolPage,
    addLeadPool,
    updateLeadPool,
    switchLeadPoolStatus,
    deleteModuleLeadPool,
    noPickLeadPool,
    getCapacityPage,
    updateCapacity,
    addCapacity,
    deleteCapacity,
    getCustomerPoolPage,
    addCustomerPool,
    updateCustomerPool,
    switchCustomerPoolStatus,
    deleteCustomerPool,
    noPickCustomerPool,
    saveFormDesignConfig,
    getFormDesignConfig,
    getFormDetailTabOptions,
    getFormDetailTabPage,
    getFormDetailTabStatistic,
    getFieldDeptUerTree,
    getFieldDeptTree,
    getFieldLeadList,
    getFieldContractList,
    getFieldInvoiceList,
    getFieldContractPaymentPlanList,
    getFieldContractPaymentRecordList,
    getFieldContactList,
    getFieldCustomerList,
    getFieldOpportunityList,
    getFieldProductList,
    checkRepeat,
    uploadTempFile,
    uploadRichTextImage,
    previewRichTextImage,
    previewPicture,
    downloadPicture,
    getReasonList,
    addReason,
    updateReason,
    deleteReasonItem,
    getReasonConfig,
    updateReasonEnable,
    sortReason,
    searchConfig,
    getSearchConfig,
    resetSearchConfig,
    moduleSearchMaskConfig,
    getModuleSearchMaskConfig,
    getModuleTopNavList,
    setTopNavListSort,
    setDisplayAdvanced,
    getAdvancedSwitch,
    uploadTempAttachment,
    previewAttachment,
    deleteAttachment,
    downloadAttachment,
    getFieldPriceList,
    getFieldQuotationList,
    getFieldOrderList,
    getFieldBusinessTitleList,
    getDatasourceRefDetailList,
    getFieldCustomFormList,
    getDatasourceFieldConfig,
  };
}
