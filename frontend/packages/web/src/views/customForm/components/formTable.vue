<template>
  <CrmTable
    ref="crmTableRef"
    v-model:checked-row-keys="checkedRowKeys"
    v-bind="propsRes"
    :aggregate-values="props.detailTabResourceId ? undefined : aggregateValues"
    class="crm-customForm-table"
    :not-show-table-filter="isAdvancedSearchMode"
    :action-config="props.readonly ? undefined : actionConfig"
    :columns="formColumns"
    :table-key="currentTableKey"
    @row-key-change="handleRowKeyChange"
    @page-change="propsEvent.pageChange"
    @page-size-change="propsEvent.pageSizeChange"
    @sorter-change="propsEvent.sorterChange"
    @filter-change="propsEvent.filterChange"
    @batch-action="handleBatchAction"
    @refresh="searchData"
    @aggregate-fields-change="setAggregateFields"
  >
    <template #actionLeft>
      <div class="flex items-center gap-[12px]">
        <n-button v-if="!props.readonly && !props.hideCreate" type="primary" @click="handleNewClick">
          {{ t('common.add') }}
        </n-button>
        <CrmImportButton
          v-if="!props.readonly && !props.hideCreate"
          :api-type="FormDesignKeyEnum.CUSTOM_FORM"
          :custom-form-id="props.formKey"
          @import-success="handleDataChanged"
        />
        <n-button
          v-if="!props.detailTabResourceId && canExportCustomFormData"
          type="primary"
          ghost
          class="n-btn-outline-primary"
          :disabled="propsRes.data.length === 0"
          @click="handleExportAllClick"
        >
          {{ t('common.exportAll') }}
        </n-button>
      </div>
    </template>
    <template #actionRight>
      <CrmAdvanceFilter
        ref="tableAdvanceFilterRef"
        v-model:keyword="keyword"
        :custom-fields-config-list="customFieldsFilterConfig"
        :filter-config-list="customFormFilterConfigList"
        @adv-search="handleAdvSearch"
        @keyword-search="searchData"
      />
    </template>
    <template #view>
      <CrmViewSelect
        v-if="!props.detailTabResourceId"
        ref="viewSelectRef"
        :key="props.formKey"
        v-model:active-tab="activeViewId"
        :type="FormDesignKeyEnum.CUSTOM_FORM"
        :custom-form-id="props.formKey"
        :filter-config-list="customFormFilterConfigList"
        :custom-fields-config-list="customFieldsFilterConfig"
        @view-change="handleViewChange"
        @refresh-table-data="searchData"
      />
    </template>
  </CrmTable>

  <CrmBatchEditModal
    v-model:visible="showEditModal"
    v-model:field-list="editFieldList"
    :ids="checkedRowKeys"
    :form-key="FormDesignKeyEnum.CUSTOM_FORM"
    :show-approval-tip="batchEditApprovalTip"
    :otherSaveParams="{
      customFormId: props.formKey,
    }"
    @refresh="handleDataChanged"
  />
  <CrmFormCreateDrawer
    v-model:visible="formCreateDrawerVisible"
    :form-key="FormDesignKeyEnum.CUSTOM_FORM"
    :source-id="activeSourceId"
    :need-init-detail="needInitDetail"
    :initial-source-name="initialSourceName"
    :custom-form-id="props.formKey"
    @saved="handleFormCreateSaved"
    @review="handleFormReview"
  />
  <detail
    v-model:visible="showOverviewDrawer"
    :source-id="activeSourceId"
    :customFormId="props.formKey"
    :refreshId="refreshKey"
    @edit="handleEdit"
    @approval-success="() => initApprovalPermission(true)"
    @refresh="handleDataChanged"
    @delete="removeItemFromList(activeSourceId)"
  />

  <CrmTableExportModal
    v-model:show="showExportModal"
    :params="exportParams"
    :export-columns="exportColumns"
    :is-export-all="isExportAll"
    :show-approval-tip="exportApprovalTip"
    type="customForm"
    :custom-form-id="props.formKey"
    :custom-form-type-string="formKeyName"
    @create-success="handleExportCreateSuccess"
  />
</template>

<script setup lang="ts">
  import { useRoute } from 'vue-router';
  import { type DataTableRowKey, NButton, useMessage } from 'naive-ui';

  import { FieldTypeEnum, FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { ProcessStatusEnum } from '@lib/shared/enums/process';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import useLocale from '@lib/shared/locale/useLocale';
  import { characterLimit } from '@lib/shared/method';
  import { ExportTableColumnItem } from '@lib/shared/models/common';
  import type { CustomFormPageItem } from '@lib/shared/models/customForm.js';
  import type { FormDetailTabQuery } from '@lib/shared/models/system/module';

  import CrmAdvanceFilter from '@/components/pure/crm-advance-filter/index.vue';
  import { type FilterForm, FilterFormItem, type FilterResult } from '@/components/pure/crm-advance-filter/type';
  import type { ActionsItem } from '@/components/pure/crm-more-action/type';
  import CrmNameTooltip from '@/components/pure/crm-name-tooltip/index.vue';
  import CrmTable from '@/components/pure/crm-table/index.vue';
  import type { BatchActionConfig, CrmDataTableColumn } from '@/components/pure/crm-table/type';
  import CrmTableButton from '@/components/pure/crm-table-button/index.vue';
  import CrmApprovalPopover from '@/components/business/crm-approval/components/crm-approval-popover.vue';
  import renderApprovalConfirmContent from '@/components/business/crm-approval/utils/renderApprovalConfirmContent';
  import CrmBatchEditModal from '@/components/business/crm-batch-edit-modal/index.vue';
  import CrmFormCreateDrawer from '@/components/business/crm-form-create-drawer/index.vue';
  import CrmImportButton from '@/components/business/crm-import-button/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import CrmTableExportModal from '@/components/business/crm-table-export-modal/index.vue';
  import CrmViewSelect from '@/components/business/crm-view-select/index.vue';
  import detail from './detail.vue';

  import { batchDeleteCustomFormData, deleteCustomFormData, getCustomFormDataStatistic } from '@/api/modules';
  import { baseFilterConfigList } from '@/config/lead';
  import { processStatusOptions } from '@/config/process';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import useFormCreateTable from '@/hooks/useFormCreateTable';
  import useModal from '@/hooks/useModal';
  import useTableAggregate from '@/hooks/useTableAggregate';
  import { getExportColumns } from '@/utils/export';

  import type { InternalRowData } from 'naive-ui/es/data-table/src/interface';

  const props = defineProps<{
    formKey: string;
    formKeyName: string;
    readonly?: boolean;
    hideCreate?: boolean;
    detailTabResourceId?: string;
    detailTabQuery?: FormDetailTabQuery;
    detailTabPageFormId?: string;
    tableKey?: string;
    hideOperationColumn?: boolean;
  }>();

  const emit = defineEmits<{
    (e: 'init'): void;
    (e: 'dataChanged'): void;
    (e: 'showCountDetail', row: Record<string, any>, type: 'opportunity' | 'lead'): void;
  }>();

  const { t } = useI18n();
  const route = useRoute();
  const Message = useMessage();
  const { currentLocale } = useLocale(Message.loading);
  const { openModal } = useModal();

  const crmTableRef = ref<InstanceType<typeof CrmTable>>();
  const viewSelectRef = ref<InstanceType<typeof CrmViewSelect>>();
  const keyword = ref('');
  const activeViewId = ref('');
  const isAdvancedSearchMode = ref(false);
  const advancedOriginalForm = ref<FilterForm | undefined>();
  const handleAdvanceFilter = ref<null | ((...args: any[]) => void)>(null);
  const handleSearchData = ref<null | ((val?: string, refreshId?: string) => void)>(null);
  const checkedRowKeys = ref<DataTableRowKey[]>([]);
  const tableRefreshId = ref(0);
  const tableRemoveRefreshSignal = ref({ id: '', key: 0 });
  const formCreateDrawerVisible = ref(false);
  const activeSourceId = ref('');
  const initialSourceName = ref('');
  const needInitDetail = ref(false);
  const refreshKey = ref(0);

  function handleNewClick() {
    needInitDetail.value = false;
    activeSourceId.value = '';
    formCreateDrawerVisible.value = true;
  }

  const tableAdvanceFilterRef = ref<InstanceType<typeof CrmAdvanceFilter>>();
  function handleEdit(id: string) {
    activeSourceId.value = id;
    needInitDetail.value = true;
    formCreateDrawerVisible.value = true;
  }

  const CUSTOM_FORM_DATA_PERMISSIONS = {
    read: 'CUSTOM_FORM_DATA:READ',
    update: 'CUSTOM_FORM_DATA:UPDATE',
    delete: 'CUSTOM_FORM_DATA:DELETE',
    export: 'CUSTOM_FORM_DATA:EXPORT',
  } as const;

  const customFormId = computed(() => props.formKey);
  const customFormActionMap: Record<string, ActionsItem> = {
    edit: {
      label: t('common.edit'),
      key: 'edit',
      permission: [CUSTOM_FORM_DATA_PERMISSIONS.update],
    },
    delete: {
      label: t('common.delete'),
      key: 'delete',
      permission: [CUSTOM_FORM_DATA_PERMISSIONS.delete],
    },
  };
  const {
    initApprovalPermission,
    resolveRowOperation,
    getBatchReviewActions,
    canReview,
    enableApproval,
    showApprovalStatus,
    deleteExecute,
    hasApprovalScopedPermission,
    getApprovalActionTip,
    getAllowedStatuses,
  } = useApprovalOperation<CustomFormPageItem>({
    formType: customFormId,
    dataActionMap: customFormActionMap,
    specialActionFilter: (row, actionKeys) => {
      if (row.isAdmin) {
        return actionKeys;
      }

      return actionKeys.filter((key) => !['edit', 'delete'].includes(key));
    },
    ignoreRolePermissionCheck: true,
  });
  const { reviewByFormResult, reviewByResourceId, revokeByResourceId, batchReviewByResourceIds } =
    useApprovalResourceAction({
      formKey: customFormId,
      onBatchReviewSuccess: () => {
        tableRefreshId.value += 1;
      },
    });

  function clearCustomFormDataActionPermission(actions: ActionsItem[]) {
    return actions.map((action) => ({
      ...action,
      permission: [],
    }));
  }

  // 删除
  function handleDelete(row: CustomFormPageItem) {
    openModal({
      type: 'error',
      title: t('common.deleteConfirmTitle', { name: characterLimit(row.name) }),
      content: t('common.deleteConfirmContent'),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await deleteCustomFormData(row.id);
          if (!deleteExecute.value) {
            await initApprovalPermission(true);
          }
          Message.success(deleteExecute.value ? t('common.reviewSuccess') : t('common.deleteSuccess'));
          tableRemoveRefreshSignal.value = {
            id: row.id,
            key: tableRemoveRefreshSignal.value.key + 1,
          };
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }
  async function handleActionSelect(row: CustomFormPageItem, actionKey: string) {
    switch (actionKey) {
      case 'edit':
        handleEdit(row.id);
        break;
      case 'delete':
        handleDelete(row);
        break;
      case 'review':
        reviewByResourceId(row.id, {
          onSuccess: () => handleSearchData.value?.(undefined, row.id),
        });
        break;
      case 'revoke':
        revokeByResourceId(row.id, {
          onSuccess: async () => {
            await initApprovalPermission();
            handleSearchData.value?.(undefined, row.id);
          },
        });
        break;
      default:
        break;
    }
  }

  const showOverviewDrawer = ref(false);
  watch(
    () => [route.query.resourceId ?? route.query.id, route.query.customFormId ?? route.query.templateId, props.formKey],
    ([resourceId, queryTemplateId, formKey]) => {
      if (!resourceId || String(queryTemplateId ?? '') !== formKey) return;
      activeSourceId.value = String(resourceId);
      showOverviewDrawer.value = true;
    },
    { immediate: true }
  );
  // 关联详情 Tab 使用独立列缓存，避免继承普通自定义表格的操作列配置。
  const currentTableKey = computed(() => props.tableKey || customFormId.value);
  const operationColumn = computed<CrmDataTableColumn | undefined>(() => {
    if (props.readonly) return undefined;
    return {
      key: 'operation',
      width: currentLocale.value === 'en-US' ? 180 : 170,
      fixed: 'right',
      render: (row: CustomFormPageItem) => {
        const actions = resolveRowOperation(row);
        const groupList = clearCustomFormDataActionPermission(actions.groupList);
        const moreList = clearCustomFormDataActionPermission(actions.moreList);

        if (!groupList.length && !moreList.length) {
          return '-';
        }

        return h(CrmOperationButton, {
          groupList,
          moreList,
          onSelect: (key: string) => handleActionSelect(row, key),
        });
      },
    };
  });

  const { useTableRes, customFieldsFilterConfig, initFormConfig, columns, fieldList } = await useFormCreateTable({
    formKey: FormDesignKeyEnum.CUSTOM_FORM,
    readonly: props.readonly,
    tableKey: props.tableKey,
    detailTabResourceId: props.detailTabResourceId,
    detailTabPageFormId: props.detailTabPageFormId,
    detailTabQuery: props.detailTabQuery,
    hideOperationColumn: props.hideOperationColumn,
    customFormId,
    disabledSelection: (row: CustomFormPageItem) => {
      return (
        !canReview(row) &&
        (!row.isAdmin || !hasApprovalScopedPermission(row, [CUSTOM_FORM_DATA_PERMISSIONS.update])) &&
        (!row.isAdmin || !hasApprovalScopedPermission(row, [CUSTOM_FORM_DATA_PERMISSIONS.delete])) &&
        !hasApprovalScopedPermission(row, [CUSTOM_FORM_DATA_PERMISSIONS.export])
      );
    },
    operationColumn: operationColumn.value,
    specialRender: {
      name: (row: CustomFormPageItem) => {
        return hasApprovalScopedPermission(row, [CUSTOM_FORM_DATA_PERMISSIONS.read])
          ? h(
              CrmTableButton,
              {
                onClick: () => {
                  activeSourceId.value = row.id;
                  showOverviewDrawer.value = true;
                },
              },
              { trigger: () => row.name, default: () => row.name }
            )
          : h(CrmNameTooltip, { text: row.name });
      },
      approvalStatus: (row: CustomFormPageItem) => {
        if (!row.approvalStatus) {
          return '-';
        }

        return h(CrmApprovalPopover, {
          status: row.approvalStatus,
          formKey: customFormId.value,
          sourceId: row.id,
          showMore: hasApprovalScopedPermission(row, [CUSTOM_FORM_DATA_PERMISSIONS.read]),
          disabled: row.approvalStatus !== ProcessStatusEnum.UNAPPROVED,
          onMore: () => {
            activeSourceId.value = row.id;
            showOverviewDrawer.value = true;
          },
        });
      },
    },
    permission: [],
    containerClass: '.crm-customForm-table',
    enableApproval,
    showApprovalStatus,
  });

  const { propsRes, propsEvent, loadList, setLoadListParams, tableQueryParams, setAdvanceFilter, listConditions } =
    useTableRes;
  const { aggregateValues, getStatistic, setAggregateFields } = useTableAggregate('', async (aggregateFields) => {
    if (props.detailTabResourceId || !tableQueryParams.value.current) return undefined;
    return getCustomFormDataStatistic({ ...listConditions.value, customFormId: customFormId.value, aggregateFields });
  });
  watch(tableQueryParams, ({ current }) => {
    if (current === 1) getStatistic();
  });
  const formColumns = computed(() => columns.value);
  const customFormFilterConfigList = computed<FilterFormItem[]>(() => [
    ...(showApprovalStatus.value
      ? [
          {
            title: t('common.approvalStatus'),
            dataIndex: 'approvalStatus',
            type: FieldTypeEnum.SELECT_MULTIPLE,
            selectProps: { options: processStatusOptions },
          },
        ]
      : []),
    {
      title: t('opportunity.department'),
      dataIndex: 'departmentId',
      type: FieldTypeEnum.TREE_SELECT,
      treeSelectProps: {
        labelField: 'name',
        keyField: 'id',
        multiple: true,
        clearFilterAfterSelect: false,
        type: 'department',
        checkable: true,
        showContainChildModule: true,
        containChildIds: [],
      },
    },
    ...baseFilterConfigList,
  ]);
  function searchData(val?: string, refreshId?: string) {
    setLoadListParams({
      keyword: val ?? keyword.value,
      customFormId: customFormId.value,
      ...(props.detailTabResourceId || !activeViewId.value ? {} : { viewId: activeViewId.value }),
    });
    loadList(false, refreshId, customFormId.value);
    if (!refreshId) {
      crmTableRef.value?.scrollTo({ top: 0 });
    }
  }
  handleSearchData.value = searchData;

  function handleViewChange(viewId: string) {
    checkedRowKeys.value = [];
    activeViewId.value = viewId;
    // 视图筛选条件由后端按 viewId 拼装，这里只清空前端的临时筛选条件
    setAdvanceFilter({ searchMode: 'AND', conditions: [] });
    searchData();
  }

  function handleAdvSearch(filter: FilterResult, isAdvancedMode: boolean, originalForm?: FilterForm) {
    keyword.value = '';
    advancedOriginalForm.value = originalForm;
    isAdvancedSearchMode.value = isAdvancedMode;
    setAdvanceFilter(filter);
    loadList(false, undefined, customFormId.value);
    crmTableRef.value?.scrollTo({ top: 0 });
  }

  handleAdvanceFilter.value = handleAdvSearch;

  const exportColumns = computed<ExportTableColumnItem[]>(() =>
    getExportColumns(formColumns.value, customFieldsFilterConfig.value as FilterFormItem[], fieldList.value, true)
  );
  const exportParams = computed(() => {
    return {
      ...tableQueryParams.value,
      ids: checkedRowKeys.value,
    };
  });

  const exportApprovalTip = computed(() =>
    getApprovalActionTip([CUSTOM_FORM_DATA_PERMISSIONS.export], 'common.exportApprovalTip')
  );
  const batchEditApprovalTip = computed(() =>
    getApprovalActionTip([CUSTOM_FORM_DATA_PERMISSIONS.update], 'common.batchEditApprovalTip')
  );
  const batchDeleteApprovalTip = computed(() =>
    getApprovalActionTip([CUSTOM_FORM_DATA_PERMISSIONS.delete], 'common.batchDeleteApprovalTip')
  );
  // CUSTOM_FORM_DATA:* 只用于审批状态权限，不在角色权限树中，批量按钮需要绕开通用 permission 过滤。
  const canExportCustomFormData = computed(
    () =>
      !props.readonly && (!enableApproval.value || getAllowedStatuses([CUSTOM_FORM_DATA_PERMISSIONS.export]).length > 0)
  );
  const canUpdateCustomFormData = computed(
    () =>
      !props.readonly && (!enableApproval.value || getAllowedStatuses([CUSTOM_FORM_DATA_PERMISSIONS.update]).length > 0)
  );
  const canDeleteCustomFormData = computed(
    () =>
      !props.readonly && (!enableApproval.value || getAllowedStatuses([CUSTOM_FORM_DATA_PERMISSIONS.delete]).length > 0)
  );

  const actionConfig = computed<BatchActionConfig>(() => ({
    baseAction: [
      ...(canExportCustomFormData.value
        ? [
            {
              label: t('common.exportChecked'),
              key: 'exportChecked',
              permission: [],
            },
          ]
        : []),
      ...(canUpdateCustomFormData.value
        ? [
            {
              label: t('common.batchEdit'),
              key: 'batchEdit',
              permission: [],
            },
          ]
        : []),
      ...getBatchReviewActions(batchReviewByResourceIds),
      ...(canDeleteCustomFormData.value
        ? [
            {
              label: t('common.batchDelete'),
              key: 'batchDelete',
              permission: [],
            },
          ]
        : []),
    ],
  }));

  const selectedRows = ref<InternalRowData[]>([]);
  function handleRowKeyChange(keys: DataTableRowKey[], _rows: InternalRowData[]) {
    selectedRows.value = _rows;
  }

  const showEditModal = ref(false);
  const { initFormConfig: initEditFormConfig, fieldList: editFieldList } = useFormCreateApi({
    formKey: ref(FormDesignKeyEnum.CUSTOM_FORM),
    customFormId,
  });
  function handleBatchEdit() {
    initEditFormConfig();
    showEditModal.value = true;
  }

  const showExportModal = ref<boolean>(false);
  const isExportAll = ref(false);
  function handleExportAllClick() {
    isExportAll.value = true;
    showExportModal.value = true;
  }

  function handleExportCreateSuccess() {
    checkedRowKeys.value = [];
  }

  // 批量删除
  function handleBatchDelete() {
    openModal({
      type: 'error',
      size: 'medium',
      title: t('common.batchDeleteTitle', { count: checkedRowKeys.value.length }),
      content: renderApprovalConfirmContent(t('common.deleteConfirmContent'), batchDeleteApprovalTip.value),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await batchDeleteCustomFormData(checkedRowKeys.value as string[]);
          if (!deleteExecute.value) {
            await initApprovalPermission(true);
          }
          Message.success(deleteExecute.value ? t('common.reviewSuccess') : t('common.deleteSuccess'));
          emit('dataChanged');
          tableRefreshId.value += 1;
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  function handleBatchAction(item: ActionsItem) {
    switch (item.key) {
      case 'batchEdit':
        handleBatchEdit();
        break;
      case 'batchDelete':
        handleBatchDelete();
        break;
      case 'exportChecked':
        isExportAll.value = false;
        showExportModal.value = true;
        break;
      default:
        break;
    }
  }

  function refreshOpenedDetail() {
    if (showOverviewDrawer.value) {
      refreshKey.value += 1;
    }
  }

  function handleFormCreateSaved(res: any) {
    emit('dataChanged');
    refreshOpenedDetail();
    if (needInitDetail.value) {
      searchData(undefined, res?.id);
    } else {
      searchData();
    }
  }

  function handleFormReview(res: any) {
    reviewByFormResult(res, {
      onSuccess: () => {
        handleFormCreateSaved(res);
      },
    });
  }

  function removeItemFromList(id: string) {
    emit('dataChanged');
    if (deleteExecute.value) {
      searchData();
      return;
    }
    propsRes.value.data = propsRes.value.data.filter((item) => item.id !== id);
    propsRes.value.crmPagination = {
      ...propsRes.value.crmPagination,
      itemCount: (propsRes.value.crmPagination?.itemCount ?? 1) - 1,
    };
    getStatistic();
  }

  function handleDataChanged() {
    emit('dataChanged');
    searchData();
  }

  watch(
    () => tableRemoveRefreshSignal.value,
    (val) => {
      if (val.id) {
        removeItemFromList(val.id);
      }
    }
  );

  watch(tableRefreshId, () => {
    checkedRowKeys.value = [];
    searchData();
  });

  function refreshPermissions() {
    checkedRowKeys.value = [];
    viewSelectRef.value?.loadViews();
  }

  async function init(val: string, refreshConfig = true) {
    checkedRowKeys.value = [];
    keyword.value = '';
    propsRes.value.tableKey = currentTableKey.value;
    await initApprovalPermission(true);
    if (refreshConfig) {
      await initFormConfig(props.readonly, operationColumn.value);
    } else if (!props.detailTabResourceId) {
      // 等待 CrmViewSelect 选好有权访问的视图，避免先用空 viewId 查询全部数据。
      return;
    }
    tableAdvanceFilterRef.value?.clearFilter();
    setLoadListParams({ customFormId: val });
    searchData();
  }

  watch(
    () => props.formKey,
    (val) => {
      init(val, false);
    },
    {
      immediate: true,
    }
  );

  defineExpose({
    init,
    refreshPermissions,
  });
</script>

<style lang="less" scoped></style>
