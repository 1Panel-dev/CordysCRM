import type { CordysAxios } from '@lib/shared/api/http/Axios';
import {
  AddCustomFormDataUrl,
  AddCustomFormUrl,
  BatchDeleteCustomFormDataUrl,
  BatchUpdateCustomFormDataUrl,
  CustomFormExportAllUrl,
  CustomFormExportSelectedUrl,
  CustomFormUserViewUrl,
  DeleteCustomFormDataUrl,
  DeleteCustomFormUrl,
  DisableCustomFormUrl,
  DownloadCustomFormTemplateUrl,
  EnableCustomFormUrl,
  GetCustomFormAdminUrl,
  GetCustomFormAllOptionsUrl,
  GetCustomFormCreatePermissionUrl,
  GetCustomFormDataDetailUrl,
  GetCustomFormDataPageUrl,
  GetCustomFormDataStatisticUrl,
  GetCustomFormDataTabUrl,
  GetCustomFormListUrl,
  GetCustomFormOptionsUrl,
  GetCustomFormRoleListUrl,
  GetCustomFormRoleUserDeptTreeUrl,
  GetCustomFormRoleUserRoleTreeUrl,
  GetCustomFormRoleUsersUrl,
  GetCustomFormUrl,
  ImportCustomFormUrl,
  PreCheckCustomFormImportUrl,
  RefreshStatisticUrl,
  RelateCustomFormMemberUrl,
  RemoveCustomFormMemberUrl,
  SaveCustomFormAdminUrl,
  UpdateCustomFormDataUrl,
  UpdateCustomFormUrl,
} from '@lib/shared/api/requrls/customForm';
import type {
  CommonList,
  ImportUploadParams,
  TableDraggedParams,
  TableExportParams,
  TableExportSelectedParams,
  TableStatisticQuery,
  TableStatisticResponse,
} from '@lib/shared/models/common';
import type { CustomerTabHidden } from '@lib/shared/models/customer';
import type {
  AddCustomFormDataParams,
  BatchUpdateCustomFormDataParams,
  CustomFormAdminParams,
  CustomFormDataDetail,
  CustomFormDetail,
  CustomFormItem,
  CustomFormMemberItem,
  CustomFormPageItem,
  CustomFormRoleItem,
  CustomFormRoleUserQueryParams,
  CustomFormSaveRequest,
  CustomFormUserViewDetail,
  CustomFormUserViewItem,
  GetCustomFormDataPageParams,
  RelateCustomFormMemberParams,
  UpdateCustomFormDataParams,
} from '@lib/shared/models/customForm';
import type { SelectedUsersItem } from '@lib/shared/models/system/module';
import { ValidateInfo } from '@lib/shared/models/system/org';
import type { DeptUserTreeNode } from '@lib/shared/models/system/role';
import type { ViewParams } from '@lib/shared/models/view';
import type { RequestOptions } from '@lib/shared/types/axios';

export default function useCustomFormApi(CDR: CordysAxios) {
  function addCustomForm(data: CustomFormSaveRequest) {
    return CDR.post({ url: AddCustomFormUrl, data });
  }

  function updateCustomForm(data: CustomFormSaveRequest) {
    return CDR.post({ url: UpdateCustomFormUrl, data });
  }

  function getCustomFormDetail(id?: string, options?: RequestOptions, resourceId?: string) {
    return CDR.get<CustomFormDetail>({ url: `${GetCustomFormUrl}/${id}`, params: { resourceId } }, options);
  }

  function getCustomFormAdmins(customFormId: string) {
    return CDR.get<SelectedUsersItem[]>({ url: `${GetCustomFormAdminUrl}/${customFormId}` });
  }

  function saveCustomFormAdmins(data: CustomFormAdminParams) {
    return CDR.post({ url: SaveCustomFormAdminUrl, data });
  }

  // 表单成员
  function relateCustomFormMember(data: RelateCustomFormMemberParams) {
    return CDR.post({ url: RelateCustomFormMemberUrl, data });
  }

  function getCustomFormRoles(customFormId: string) {
    return CDR.get<CustomFormRoleItem[]>({ url: `${GetCustomFormRoleListUrl}/${customFormId}` });
  }

  function getCustomFormRoleUsers(data: CustomFormRoleUserQueryParams) {
    return CDR.post<CommonList<CustomFormMemberItem>>({ url: GetCustomFormRoleUsersUrl, data });
  }

  function getCustomFormRoleUserDeptTree() {
    return CDR.get<DeptUserTreeNode[]>({ url: GetCustomFormRoleUserDeptTreeUrl });
  }

  function getCustomFormRoleUserRoleTree() {
    return CDR.get<DeptUserTreeNode[]>({ url: GetCustomFormRoleUserRoleTreeUrl });
  }

  function removeCustomFormMember(data: RelateCustomFormMemberParams) {
    return CDR.post({ url: RemoveCustomFormMemberUrl, data });
  }

  function deleteCustomForm(id: string) {
    return CDR.get({ url: `${DeleteCustomFormUrl}/${id}` });
  }

  function enableCustomForm(id: string) {
    return CDR.get({ url: `${EnableCustomFormUrl}/${id}` });
  }

  function disableCustomForm(id: string) {
    return CDR.get({ url: `${DisableCustomFormUrl}/${id}` });
  }

  function getCustomFormList(options?: RequestOptions) {
    return CDR.get<CustomFormItem[]>({ url: GetCustomFormListUrl }, options);
  }

  function getCustomFormDataDetail(id: string, approvalTaskId?: string, commentMentionId?: string) {
    return CDR.get<CustomFormDataDetail>({
      url: `${GetCustomFormDataDetailUrl}/${id}`,
      params: { approvalTaskId, commentMentionId },
    });
  }

  function getCustomFormDataPage(data: GetCustomFormDataPageParams) {
    return CDR.post<CommonList<CustomFormPageItem>>({ url: GetCustomFormDataPageUrl, data });
  }

  function getCustomFormDataStatistic(data: TableStatisticQuery & { customFormId: string }) {
    return CDR.post<TableStatisticResponse>({ url: GetCustomFormDataStatisticUrl, data }, { ignoreCancelToken: true });
  }

  function getCustomFormViewList(customFormId: string) {
    return CDR.get<CustomFormUserViewItem[]>({ url: `${CustomFormUserViewUrl}/${customFormId}/list` });
  }

  function getCustomFormViewDetail(customFormId: string, viewId: string) {
    return CDR.get<CustomFormUserViewDetail>({ url: `${CustomFormUserViewUrl}/${customFormId}/detail/${viewId}` });
  }

  function addCustomFormView(customFormId: string, data: ViewParams) {
    return CDR.post<{ id: string }>({ url: `${CustomFormUserViewUrl}/${customFormId}/add`, data });
  }

  function updateCustomFormView(customFormId: string, data: ViewParams) {
    return CDR.post({ url: `${CustomFormUserViewUrl}/${customFormId}/update`, data });
  }

  function deleteCustomFormView(customFormId: string, viewId: string) {
    return CDR.get({ url: `${CustomFormUserViewUrl}/${customFormId}/delete/${viewId}` });
  }

  function toggleCustomFormViewFixed(customFormId: string, viewId: string) {
    return CDR.get({ url: `${CustomFormUserViewUrl}/${customFormId}/fixed/${viewId}` });
  }

  function toggleCustomFormViewEnabled(customFormId: string, viewId: string) {
    return CDR.get({ url: `${CustomFormUserViewUrl}/${customFormId}/enable/${viewId}` });
  }

  function dragCustomFormView(customFormId: string, data: TableDraggedParams) {
    return CDR.post({ url: `${CustomFormUserViewUrl}/${customFormId}/edit/pos`, data });
  }

  function addCustomFormData(data: AddCustomFormDataParams) {
    return CDR.post({ url: AddCustomFormDataUrl, data });
  }

  function updateCustomFormData(data: UpdateCustomFormDataParams, approvalTaskId?: string) {
    return CDR.post({ url: UpdateCustomFormDataUrl, data, params: { approvalTaskId } });
  }

  function deleteCustomFormData(id: string) {
    return CDR.get({ url: `${DeleteCustomFormDataUrl}/${id}` });
  }

  function batchDeleteCustomFormData(ids: string[]) {
    return CDR.post({ url: BatchDeleteCustomFormDataUrl, data: ids });
  }

  function batchUpdateCustomFormData(data: BatchUpdateCustomFormDataParams) {
    return CDR.post({ url: BatchUpdateCustomFormDataUrl, data });
  }

  function getCustomFormOptions() {
    return CDR.get<CustomFormItem[]>({ url: GetCustomFormOptionsUrl });
  }

  function getCustomFormAllOptions() {
    return CDR.get<Pick<CustomFormItem, 'id' | 'name'>[]>({ url: GetCustomFormAllOptionsUrl });
  }

  function getCustomFormCreatePermission(customFormId: string) {
    return CDR.get<boolean>({ url: `${GetCustomFormCreatePermissionUrl}/${customFormId}` });
  }

  function refreshStatistic(resourceId: string, fieldId: string) {
    return CDR.post<number>({ url: `${RefreshStatisticUrl}/${resourceId}/${fieldId}` });
  }

  function preCheckImportCustomForm(params: ImportUploadParams) {
    return CDR.uploadFile<{ data: ValidateInfo }>({ url: PreCheckCustomFormImportUrl }, params, 'file');
  }

  function downloadCustomFormTemplate(customFormId?: string) {
    return CDR.get(
      {
        url: DownloadCustomFormTemplateUrl,
        responseType: 'blob',
        params: { customFormId },
      },
      { isTransformResponse: false, isReturnNativeResponse: true }
    );
  }

  function importCustomForm(params: ImportUploadParams) {
    return CDR.uploadFile({ url: ImportCustomFormUrl }, params, 'file');
  }

  function exportCustomFormAll(data: TableExportParams) {
    return CDR.post({ url: CustomFormExportAllUrl, data });
  }

  function exportCustomFormSelected(data: TableExportSelectedParams) {
    return CDR.post({ url: CustomFormExportSelectedUrl, data });
  }

  function getCustomFormDataTab(customFormId?: string) {
    return CDR.get<CustomerTabHidden>({ url: `${GetCustomFormDataTabUrl}/${customFormId}` });
  }

  return {
    addCustomForm,
    updateCustomForm,
    getCustomFormDetail,
    saveCustomFormAdmins,
    getCustomFormAdmins,
    relateCustomFormMember,
    getCustomFormRoles,
    getCustomFormRoleUsers,
    getCustomFormRoleUserDeptTree,
    getCustomFormRoleUserRoleTree,
    removeCustomFormMember,
    getCustomFormList,
    getCustomFormDataDetail,
    getCustomFormDataPage,
    getCustomFormDataStatistic,
    getCustomFormViewList,
    getCustomFormViewDetail,
    addCustomFormView,
    updateCustomFormView,
    deleteCustomFormView,
    toggleCustomFormViewFixed,
    toggleCustomFormViewEnabled,
    dragCustomFormView,
    addCustomFormData,
    updateCustomFormData,
    deleteCustomFormData,
    batchDeleteCustomFormData,
    batchUpdateCustomFormData,
    getCustomFormOptions,
    getCustomFormAllOptions,
    deleteCustomForm,
    enableCustomForm,
    disableCustomForm,
    preCheckImportCustomForm,
    downloadCustomFormTemplate,
    importCustomForm,
    exportCustomFormAll,
    exportCustomFormSelected,
    getCustomFormCreatePermission,
    refreshStatistic,
    getCustomFormDataTab,
  };
}
