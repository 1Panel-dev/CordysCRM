<template>
  <CrmTable
    ref="crmTableRef"
    v-model:checked-row-keys="checkedRowKeys"
    v-bind="propsRes"
    :aggregate-values="canAggregate ? currentAggregateValues : undefined"
    class="crm-customer-table"
    :columns="propsRes.columns"
    :not-show-table-filter="isAdvancedSearchMode"
    :action-config="tableActionConfig"
    @row-key-change="handleRowKeyChange"
    @aggregate-fields-change="setAggregateFields"
    @page-change="propsEvent.pageChange"
    @page-size-change="propsEvent.pageSizeChange"
    @sorter-change="propsEvent.sorterChange"
    @filter-change="propsEvent.filterChange"
    @batch-action="handleBatchAction"
    @refresh="searchData"
  >
    <template v-if="props.readonly" #tableTop>
      <slot name="searchTableTotal" :total="propsRes.crmPagination?.itemCount || 0"></slot>
    </template>
    <template #actionLeft>
      <div class="flex items-center gap-[12px]">
        <n-button
          v-if="hasAnyPermission(['CUSTOMER_MANAGEMENT:ADD']) && !props.readonly && !props.hideCreate"
          type="primary"
          @click="handleNewClick"
        >
          {{ t('customer.new') }}
        </n-button>
        <CrmImportButton
          v-if="hasAnyPermission(['CUSTOMER_MANAGEMENT:IMPORT']) && !props.hideCreate"
          :api-type="FormDesignKeyEnum.CUSTOMER"
          :title="t('module.customerManagement')"
          @import-success="() => searchData()"
        />
        <n-button
          v-if="!props.detailTabResourceId && hasAnyPermission(['CUSTOMER_MANAGEMENT:EXPORT']) && !props.readonly"
          type="primary"
          ghost
          class="n-btn-outline-primary"
          :disabled="exportAllDisabled"
          @click="handleExportAllClick"
        >
          {{ t('common.exportAll') }}
        </n-button>
      </div>
    </template>
    <template #actionRight>
      <CrmAdvanceFilter
        v-if="!props.hiddenAdvanceFilter"
        ref="tableAdvanceFilterRef"
        v-model:keyword="keyword"
        :custom-fields-config-list="customFieldsFilterConfig"
        :filter-config-list="filterConfigList"
        @adv-search="handleAdvSearch"
        @keyword-search="searchData"
      />
    </template>
    <template #view>
      <CrmViewSelect
        v-if="!props.hiddenAdvanceFilter && !props.detailTabResourceId"
        v-model:active-tab="activeTab"
        :type="FormDesignKeyEnum.CUSTOMER"
        :initial-views-ready="initialViewsReady"
        :custom-fields-config-list="customFieldsFilterConfig"
        :filter-config-list="filterConfigList"
        :advanced-original-form="advancedOriginalForm"
        :route-name="CustomerRouteEnum.CUSTOMER_INDEX"
        @refresh-table-data="refreshCurrentView"
        @generated-chart="handleGeneratedChart"
      />
    </template>
  </CrmTable>

  <TransferModal
    v-model:show="showTransferModal"
    :source-ids="checkedRowKeys"
    :save-api="batchTransferCustomer"
    :show-approval-tip="batchTransferApprovalTip"
    @load-list="searchData"
  />
  <customerOverviewDrawer
    v-model:show="showOverviewDrawer"
    :source-id="activeSourceId"
    @saved="searchData(undefined, activeSourceId)"
    @deleted="removeItemFromList(activeSourceId)"
    @delete-approved="searchData"
    @transfer="searchData"
    @approval-success="() => initApprovalPermission(true)"
    @refresh="searchData(undefined, activeSourceId)"
  />
  <CrmFormCreateDrawer
    v-model:visible="formCreateDrawerVisible"
    :form-key="activeFormKey"
    :source-id="activeSourceId"
    :need-init-detail="needInitDetail"
    :initial-source-name="initialSourceName"
    :other-save-params="otherFollowRecordSaveParams"
    :link-form-info="linkFormFieldMap"
    :link-form-key="FormDesignKeyEnum.CUSTOMER"
    :link-scenario="
      activeFormKey === FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER ? FormLinkScenarioEnum.CUSTOMER_TO_RECORD : undefined
    "
    @saved="handleFormCreateSaved"
    @review="handleFormReview"
  />
  <CrmTableExportModal
    v-model:show="showExportModal"
    :params="exportParams"
    :export-columns="exportColumns"
    :is-export-all="isExportAll"
    type="customer"
    @create-success="handleExportCreateSuccess"
  />
  <CrmMoveModal
    v-model:show="showMoveModal"
    :reason-key="ReasonTypeEnum.CUSTOMER_POOL_RS"
    :source-id="moveIds"
    :name="initialSourceName"
    type="warning"
    :show-approval-tip="Array.isArray(moveIds) ? batchMoveToOpenSeaApprovalTip : ''"
    @refresh="handleMoveRefresh"
  />

  <CrmBatchEditModal
    v-model:visible="showEditModal"
    v-model:field-list="editFieldList"
    :ids="checkedRowKeys"
    :form-key="FormDesignKeyEnum.CUSTOMER"
    :show-approval-tip="batchEditApprovalTip"
    @refresh="() => (tableRefreshId += 1)"
  />
  <mergeAccountModal
    v-model:show="showMergeModal"
    :selected-rows="selectedRows"
    :approval-tip="batchMergeApprovalTip"
    @saved="() => (tableRefreshId += 1)"
  />
</template>

<script setup lang="ts">
  import { useRoute } from 'vue-router';
  import { DataTableRowKey, NButton, TabPaneProps, useMessage } from 'naive-ui';

  import { FieldTypeEnum, FormDesignKeyEnum, FormLinkScenarioEnum } from '@lib/shared/enums/formDesignEnum';
  import { ModuleConfigEnum, ReasonTypeEnum } from '@lib/shared/enums/moduleEnum';
  import { ProcessStatusEnum } from '@lib/shared/enums/process';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import useLocale from '@lib/shared/locale/useLocale';
  import { characterLimit } from '@lib/shared/method';
  import { ExportTableColumnItem } from '@lib/shared/models/common';
  import { FormDetailTabQuery } from '@lib/shared/models/system/module';

  import CrmAdvanceFilter from '@/components/pure/crm-advance-filter/index.vue';
  import { FilterForm, FilterFormItem, FilterResult } from '@/components/pure/crm-advance-filter/type';
  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import type { ActionsItem } from '@/components/pure/crm-more-action/type';
  import CrmNameTooltip from '@/components/pure/crm-name-tooltip/index.vue';
  import { CrmPopConfirmIconType } from '@/components/pure/crm-pop-confirm/index.vue';
  import CrmTable from '@/components/pure/crm-table/index.vue';
  import { BatchActionConfig } from '@/components/pure/crm-table/type';
  import CrmTableButton from '@/components/pure/crm-table-button/index.vue';
  import { useAiListContext } from '@/components/business/ai-chat/composables/useAiPageContext';
  import CrmApprovalPopover from '@/components/business/crm-approval/components/crm-approval-popover.vue';
  import renderApprovalConfirmContent from '@/components/business/crm-approval/utils/renderApprovalConfirmContent';
  import CrmBatchEditModal from '@/components/business/crm-batch-edit-modal/index.vue';
  import CrmFormCreateDrawer from '@/components/business/crm-form-create-drawer/index.vue';
  import CrmImportButton from '@/components/business/crm-import-button/index.vue';
  import CrmMoveModal from '@/components/business/crm-move-modal/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import CrmTableExportModal from '@/components/business/crm-table-export-modal/index.vue';
  import TransferModal from '@/components/business/crm-transfer-modal/index.vue';
  import TransferForm from '@/components/business/crm-transfer-modal/transferForm.vue';
  import CrmViewSelect from '@/components/business/crm-view-select/index.vue';
  import customerOverviewDrawer from './customerOverviewDrawer.vue';
  import mergeAccountModal from './mergeAccountModal.vue';

  import {
    batchDeleteCustomer,
    batchTransferCustomer,
    deleteCustomer,
    getCustomerStatistic,
    transferCustomer,
  } from '@/api/modules';
  import { getModuleFilterConfigList } from '@/config/messageFilterConfig';
  import { processStatusOptions } from '@/config/process';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import useFormCreateTable from '@/hooks/useFormCreateTable';
  import useHiddenTab from '@/hooks/useHiddenTab';
  import useModal from '@/hooks/useModal';
  import { useRelatedTableChanges } from '@/hooks/useRelatedDataRefresh';
  import useTableAggregate from '@/hooks/useTableAggregate';
  import useUpdateReviewChange from '@/hooks/useUpdateReviewChange';
  import useViewChartParams, { STORAGE_VIEW_CHART_KEY, ViewChartResult } from '@/hooks/useViewChartParams';
  import useViewStore from '@/store/modules/view';
  import { getExportColumns } from '@/utils/export';
  import { hasAnyPermission } from '@/utils/permission';

  import { CustomerRouteEnum } from '@/enums/routeEnum';

  import { InternalRowData } from 'naive-ui/es/data-table/src/interface';

  const Message = useMessage();
  const { openModal } = useModal();
  const { t } = useI18n();
  const route = useRoute();
  const { currentLocale } = useLocale(Message.loading);
  const { getUpdateReviewExtraParams } = useUpdateReviewChange();

  const props = defineProps<{
    formKey: FormDesignKeyEnum.CUSTOMER | FormDesignKeyEnum.SEARCH_ADVANCED_CUSTOMER;
    hiddenAdvanceFilter?: boolean;
    readonly?: boolean;
    hideCreate?: boolean;
    isLimitShowDetail?: boolean; // 是否根据权限限查看详情
    hiddenTotal?: boolean;
    detailTabResourceId?: string;
    detailTabQuery?: FormDetailTabQuery;
    detailTabPageFormId?: string;
    tableKey?: string;
    hideOperationColumn?: boolean;
  }>();

  const emit = defineEmits<{
    (e: 'init', val: { filterConfigList: FilterFormItem[]; customFieldsFilterConfig: FilterFormItem[] }): void;
    (e: 'showCountDetail', row: Record<string, any>, type: 'opportunity' | 'lead'): void;
  }>();

  const activeTab = ref();

  const checkedRowKeys = ref<DataTableRowKey[]>([]);
  const keyword = ref('');
  const formCreateDrawerVisible = ref(false);
  const activeSourceId = ref('');
  const initialSourceName = ref('');
  const needInitDetail = ref(false);
  const activeFormKey = ref(FormDesignKeyEnum.CUSTOMER);
  const otherFollowRecordSaveParams = ref({
    type: 'CUSTOMER',
    customerId: '',
    id: '',
  });

  function handleNewClick() {
    needInitDetail.value = false;
    activeFormKey.value = FormDesignKeyEnum.CUSTOMER;
    activeSourceId.value = '';
    formCreateDrawerVisible.value = true;
  }

  const isConvertedView = computed(() => ['convertedToCustomer', 'convertedToOpportunity'].includes(activeTab.value));
  const tableRefreshId = ref(0);
  const tableRemoveRefreshId = ref('');
  const transferFormRef = ref<InstanceType<typeof TransferForm>>();
  const transferLoading = ref(false);
  const transferForm = ref<any>({
    owner: null,
  });

  const customerDataActionMap = (row: Record<string, any>): Record<string, ActionsItem> => {
    const actions: Record<string, ActionsItem> = {
      followUp: {
        label: t('opportunity.followUp'),
        key: 'followUp',
        permission: ['FOLLOW_RECORD:ADD'],
      },
    };

    actions.edit = {
      label: t('common.edit'),
      key: 'edit',
      permission: ['CUSTOMER_MANAGEMENT:UPDATE'],
    };
    actions.transfer = {
      label: t('common.transfer'),
      key: 'transfer',
      popConfirmProps: {
        loading: transferLoading.value,
        title: t('common.transfer'),
        positiveText: t('common.confirm'),
        iconType: 'primary' as CrmPopConfirmIconType,
      },
      popSlotName: 'transferPopTitle',
      popSlotContent: 'transferPopContent',
      permission: ['CUSTOMER_MANAGEMENT:TRANSFER'],
    };
    actions.moveToOpenSea = {
      label: t('customer.moveToOpenSea'),
      key: 'moveToOpenSea',
      permission: ['CUSTOMER_MANAGEMENT:RECYCLE'],
    };
    actions.delete = {
      label: t('common.delete'),
      key: 'delete',
      permission: ['CUSTOMER_MANAGEMENT:DELETE'],
    };

    return actions;
  };

  const {
    initApprovalPermission,
    resolveRowOperation,
    getBatchReviewActions,
    enableApproval,
    showApprovalStatus,
    updateExecute,
    deleteExecute,
    approvalPermissionReady,
    hasApprovalScopedPermission,
    getApprovalActionTip,
  } = useApprovalOperation<Record<string, any>>({
    formType: FormDesignKeyEnum.CUSTOMER,
    dataActionMap: customerDataActionMap,
    approvalStatusIndependentActionKeys: ['followUp'],
  });
  const batchEditApprovalTip = computed(() =>
    getApprovalActionTip(['CUSTOMER_MANAGEMENT:UPDATE'], 'common.batchEditApprovalTip')
  );
  const batchDeleteApprovalTip = computed(() =>
    getApprovalActionTip(['CUSTOMER_MANAGEMENT:DELETE'], 'common.batchDeleteApprovalTip')
  );
  const batchTransferApprovalTip = computed(() =>
    getApprovalActionTip(['CUSTOMER_MANAGEMENT:TRANSFER'], 'common.batchTransferApprovalTip')
  );
  const batchMergeApprovalTip = computed(() =>
    getApprovalActionTip(['CUSTOMER_MANAGEMENT:MERGE'], 'common.batchMergeApprovalTip')
  );
  const batchMoveToOpenSeaApprovalTip = computed(() =>
    getApprovalActionTip(['CUSTOMER_MANAGEMENT:RECYCLE'], 'common.batchMoveToOpenSeaApprovalTip')
  );

  const { reviewByFormResult, reviewByResourceId, revokeByResourceId, batchReviewByResourceIds } =
    useApprovalResourceAction({
      formKey: FormDesignKeyEnum.CUSTOMER,
      onBatchReviewSuccess: () => {
        tableRefreshId.value += 1;
      },
    });

  const actionConfig = computed<BatchActionConfig>(() => ({
    baseAction: [
      {
        label: t('common.exportChecked'),
        key: 'exportChecked',
        permission: ['CUSTOMER_MANAGEMENT:EXPORT'],
      },
      {
        label: t('common.batchTransfer'),
        key: 'batchTransfer',
        permission: ['CUSTOMER_MANAGEMENT:TRANSFER'],
      },
      {
        label: t('customer.moveToOpenSea'),
        key: 'moveToOpenSea',
        permission: ['CUSTOMER_MANAGEMENT:RECYCLE'],
      },
      {
        label: t('common.batchEdit'),
        key: 'batchEdit',
        permission: ['CUSTOMER_MANAGEMENT:UPDATE'],
      },
      {
        label: t('customer.mergeAccount'),
        key: 'merge',
        permission: ['CUSTOMER_MANAGEMENT:MERGE'],
      },
      ...(isConvertedView.value ? [] : getBatchReviewActions(batchReviewByResourceIds)),
      {
        label: t('common.batchDelete'),
        key: 'batchDelete',
        permission: ['CUSTOMER_MANAGEMENT:DELETE'],
      },
    ],
  }));
  const tableActionConfig = computed(() => (props.readonly ? undefined : actionConfig.value));

  // 概览
  const showOverviewDrawer = ref(false);
  const crmTableRef = ref<InstanceType<typeof CrmTable>>();
  const handleAdvanceFilter = ref<null | ((...args: any[]) => void)>(null);
  const handleSearchData = ref<null | ((...args: any[]) => void)>(null);

  defineExpose({
    handleAdvanceFilter,
    handleSearchData,
  });

  // 批量删除
  function handleBatchDelete() {
    openModal({
      type: 'error',
      size: 'medium',
      title: t('customer.batchDeleteTitleTip', { number: checkedRowKeys.value.length }),
      content: renderApprovalConfirmContent(t('customer.batchDeleteContentTip'), batchDeleteApprovalTip.value),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await batchDeleteCustomer(checkedRowKeys.value);
          if (!deleteExecute.value) {
            await initApprovalPermission(true);
          }
          tableRefreshId.value += 1;
          Message.success(t('common.deleteSuccess'));
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  const showMoveModal = ref(false);
  const moveIds = ref<(string | number) | (string | number)[]>('');

  function handleMoveToOpenSea(row?: any) {
    initialSourceName.value = row?.name ?? '';
    moveIds.value = row?.id ? row.id : checkedRowKeys.value;
    showMoveModal.value = true;
  }

  const showEditModal = ref(false);
  const { initFormConfig: initEditFormConfig, fieldList: editFieldList } = useFormCreateApi({
    formKey: ref(FormDesignKeyEnum.CUSTOMER),
  });
  function handleBatchEdit() {
    initEditFormConfig();
    showEditModal.value = true;
  }

  const selectedRows = ref<InternalRowData[]>([]);
  function handleRowKeyChange(keys: DataTableRowKey[], _rows: InternalRowData[]) {
    selectedRows.value = _rows;
  }

  const showMergeModal = ref(false);
  function handleMergeAccount() {
    showMergeModal.value = true;
  }

  // 批量转移
  const showTransferModal = ref<boolean>(false);
  const showExportModal = ref<boolean>(false);

  const isExportAll = ref(false);
  function handleBatchAction(item: ActionsItem) {
    switch (item.key) {
      case 'batchTransfer':
        showTransferModal.value = true;
        break;
      case 'batchEdit':
        handleBatchEdit();
        break;
      case 'batchDelete':
        handleBatchDelete();
        break;
      case 'moveToOpenSea':
        handleMoveToOpenSea();
        break;
      case 'merge':
        handleMergeAccount();
        break;
      case 'exportChecked':
        isExportAll.value = false;
        showExportModal.value = true;
        break;
      default:
        break;
    }
  }

  function handleExportCreateSuccess() {
    checkedRowKeys.value = [];
  }

  // 删除
  function handleDelete(row: any) {
    openModal({
      type: 'error',
      title: t('common.deleteConfirmTitle', { name: characterLimit(row.name) }),
      content: t('customer.batchDeleteContentTip'),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await deleteCustomer(row.id);
          Message.success(deleteExecute.value ? t('common.reviewSuccess') : t('common.deleteSuccess'));
          if (!deleteExecute.value) {
            await initApprovalPermission(true);
          }
          tableRemoveRefreshId.value = row.id;
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  // 转移
  function resetTransferForm() {
    transferForm.value.owner = null;
  }

  function handleTransferPopUpdate(key: string, show: boolean) {
    if (key === 'transfer' && show) {
      resetTransferForm();
    }
  }

  async function handleTransferCustomer(row: Record<string, any>) {
    try {
      const extraParams = await getUpdateReviewExtraParams(Boolean(row.approved && updateExecute.value));
      if (extraParams === false) {
        return;
      }

      transferLoading.value = true;
      await transferCustomer({
        id: activeSourceId.value,
        owner: transferForm.value.owner,
        ...extraParams,
      });

      Message.success(t('common.transferSuccess'));
      resetTransferForm();
      tableRefreshId.value += 1;
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    } finally {
      transferLoading.value = false;
    }
  }

  const {
    fieldList: customerFormFields,
    linkFormFieldMap,
    initFormConfig,
    initFormDetail,
  } = useFormCreateApi({
    formKey: computed(() => FormDesignKeyEnum.CUSTOMER),
    sourceId: activeSourceId,
    needInitDetail: computed(() => true),
  });

  async function handleActionSelect(row: any, actionKey: string) {
    switch (actionKey) {
      case 'review':
        reviewByResourceId(row.id, {
          onSuccess: (resourceId) => handleSearchData.value?.(undefined, resourceId),
        });
        break;
      case 'revoke':
        revokeByResourceId(row.id, {
          onSuccess: async (resourceId) => {
            await initApprovalPermission();
            handleSearchData.value?.(undefined, resourceId);
          },
        });
        break;
      case 'edit':
        activeFormKey.value = FormDesignKeyEnum.CUSTOMER;
        activeSourceId.value = row.id;
        needInitDetail.value = true;
        otherFollowRecordSaveParams.value.id = row.id;
        linkFormFieldMap.value = {};
        formCreateDrawerVisible.value = true;
        break;
      case 'followUp':
        activeFormKey.value = FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER;
        activeSourceId.value = row.id;
        needInitDetail.value = false;
        initialSourceName.value = row.name;
        otherFollowRecordSaveParams.value.customerId = row.id;
        if (customerFormFields.value.length === 0) {
          await initFormConfig();
        }
        await initFormDetail(false, true);
        formCreateDrawerVisible.value = true;
        break;
      case 'pop-transfer':
        activeSourceId.value = row.id;
        handleTransferCustomer(row);
        break;
      case 'delete':
        handleDelete(row);
        break;
      case 'moveToOpenSea':
        handleMoveToOpenSea(row);
        break;
      default:
        break;
    }
  }

  async function prepareCustomerViews() {
    const type = FormDesignKeyEnum.CUSTOMER;
    const viewStore = useViewStore();
    const { tabList, initTab } = useHiddenTab(type);
    await Promise.all([
      initTab().then(() => viewStore.loadInternalViews(type, tabList.value as TabPaneProps[])),
      viewStore.loadCustomViews(type),
    ]);
  }

  // 仅客户列表提前加载视图，和审批、表单配置并行；关联表格和高级搜索不需要视图。
  const isCustomerList =
    props.formKey === FormDesignKeyEnum.CUSTOMER && !props.detailTabResourceId && !props.hiddenAdvanceFilter;
  const initialViewsReady = isCustomerList ? prepareCustomerViews() : undefined;
  await initApprovalPermission();

  const { useTableRes, customFieldsFilterConfig, fieldList } = await useFormCreateTable({
    formKey: props.formKey,
    keepLatestQuery: isCustomerList,
    tableKey: props.tableKey,
    detailTabResourceId: props.detailTabResourceId,
    detailTabPageFormId: props.detailTabPageFormId,
    detailTabQuery: props.detailTabQuery,
    hideOperationColumn: props.hideOperationColumn,
    operationColumn: props.readonly
      ? undefined
      : {
          key: 'operation',
          width: currentLocale.value === 'en-US' ? 250 : 200,
          fixed: 'right',
          render: (row: any) => {
            if (isConvertedView.value) {
              return '-';
            }

            const operation = resolveRowOperation(row);
            return operation.groupList.length
              ? h(
                  CrmOperationButton,
                  {
                    groupList: operation.groupList,
                    moreList: operation.moreList,
                    onSelect: (key: string) => handleActionSelect(row, key),
                    onCancel: resetTransferForm,
                    onPopUpdate: handleTransferPopUpdate,
                  },
                  {
                    transferPopContent: () =>
                      h(TransferForm, {
                        class: 'w-[320px] mt-[16px]',
                        form: transferForm.value,
                        ref: transferFormRef,
                        moduleType: ModuleConfigEnum.LEAD_MANAGEMENT,
                      }),
                  }
                )
              : '-';
          },
        },
    specialRender: {
      name: (row: any) => {
        if (props.isLimitShowDetail && row.hasPermission === false) {
          return h(CrmNameTooltip, { text: row.name });
        }

        return hasApprovalScopedPermission(row, ['CUSTOMER_MANAGEMENT:READ'])
          ? h(
              CrmTableButton,
              {
                onClick: () => {
                  activeFormKey.value = FormDesignKeyEnum.CUSTOMER;
                  activeSourceId.value = row.id;
                  showOverviewDrawer.value = true;
                },
              },
              { trigger: () => row.name, default: () => row.name }
            )
          : h(CrmNameTooltip, { text: row.name });
      },
      opportunityCount: (row: any) => {
        return !row.opportunityCount
          ? row.opportunityCount ?? '-'
          : h(
              NButton,
              {
                text: true,
                type: 'primary',
                disabled: !row.opportunityModuleEnable || !hasAnyPermission(['OPPORTUNITY_MANAGEMENT:READ']),
                onClick: () => {
                  emit('showCountDetail', row, 'opportunity');
                },
              },
              { default: () => row.opportunityCount }
            );
      },
      clueCount: (row: any) => {
        return !row.clueCount
          ? row.clueCount ?? '-'
          : h(
              NButton,
              {
                text: true,
                type: 'primary',
                disabled:
                  !row.clueModuleEnable || !hasAnyPermission(['CLUE_MANAGEMENT:READ', 'CLUE_MANAGEMENT_POOL:READ']),
                onClick: () => {
                  emit('showCountDetail', row, 'lead');
                },
              },
              { default: () => row.clueCount }
            );
      },
      approvalStatus: (row: any) =>
        h(CrmApprovalPopover, {
          status: row.approvalStatus,
          formKey: FormDesignKeyEnum.CUSTOMER,
          sourceId: row.id,
          showMore: hasApprovalScopedPermission(row, ['CUSTOMER_MANAGEMENT:READ']),
          disabled: row.approvalStatus !== ProcessStatusEnum.UNAPPROVED,
          onMore: () => {
            activeFormKey.value = FormDesignKeyEnum.CUSTOMER;
            activeSourceId.value = row.id;
            showOverviewDrawer.value = true;
          },
        }),
    },
    permission: [
      'CUSTOMER_MANAGEMENT:RECYCLE',
      'CUSTOMER_MANAGEMENT:UPDATE',
      'CUSTOMER_MANAGEMENT:DELETE',
      'CUSTOMER_MANAGEMENT:TRANSFER',
    ],
    containerClass: '.crm-customer-table',
    hiddenTotal: ref(!!props.hiddenTotal),
    readonly: props.readonly,
    enableApproval,
    showApprovalStatus,
  });
  const { propsRes, propsEvent, tableQueryParams, loadList, setLoadListParams, setAdvanceFilter, listConditions } =
    useTableRes;
  const advancedOriginalForm = ref<FilterForm | undefined>();
  useAiListContext(
    'customer',
    () => !props.detailTabResourceId && props.formKey === FormDesignKeyEnum.CUSTOMER,
    checkedRowKeys,
    useTableRes,
    advancedOriginalForm,
    {
      ready: approvalPermissionReady,
      canRead: (row) => hasApprovalScopedPermission(row, ['CUSTOMER_MANAGEMENT:READ']),
    }
  );

  const canAggregate = computed(() => props.formKey === FormDesignKeyEnum.CUSTOMER && !props.detailTabResourceId);
  const { aggregateValues, getStatistic, setAggregateFields } = useTableAggregate('', async (aggregateFields) => {
    if (!canAggregate.value || !tableQueryParams.value.current) return undefined;
    return getCustomerStatistic({ ...listConditions.value, aggregateFields });
  });
  const currentAggregateValues = computed(() =>
    tableQueryParams.value.viewId === activeTab.value ? aggregateValues.value : {}
  );

  watch(tableQueryParams, ({ current }) => {
    if (current === 1) getStatistic();
  });

  const exportAllDisabled = computed(
    () =>
      !propsRes.value.data.length ||
      (isCustomerList && (propsRes.value.loading || tableQueryParams.value.viewId !== activeTab.value))
  );
  const exportParams = computed(() => {
    return {
      ...tableQueryParams.value,
      ids: checkedRowKeys.value,
    };
  });

  function handleExportAllClick() {
    isExportAll.value = true;
    showExportModal.value = true;
  }

  const filterConfigList = computed<FilterFormItem[]>(() =>
    getModuleFilterConfigList('customer', {
      approvalStatusOptions: showApprovalStatus.value ? processStatusOptions : undefined,
    })
  );

  const exportColumns = computed<ExportTableColumnItem[]>(() =>
    getExportColumns(propsRes.value.columns, customFieldsFilterConfig.value as FilterFormItem[], fieldList.value, true)
  );

  const isAdvancedSearchMode = ref(false);
  function handleAdvSearch(filter: FilterResult, isAdvancedMode: boolean, originalForm?: FilterForm) {
    keyword.value = '';
    advancedOriginalForm.value = originalForm;
    isAdvancedSearchMode.value = isAdvancedMode;
    setAdvanceFilter(filter);
    loadList();
    crmTableRef.value?.scrollTo({ top: 0 });
  }

  handleAdvanceFilter.value = handleAdvSearch;

  const tableAdvanceFilterRef = ref<InstanceType<typeof CrmAdvanceFilter>>();

  function searchData(val?: string, refreshId?: string) {
    setLoadListParams({
      keyword: val ?? keyword.value,
      ...(props.detailTabResourceId ? {} : { viewId: activeTab.value }),
    });
    loadList(false, refreshId);
    if (!refreshId) {
      crmTableRef.value?.scrollTo({ top: 0 });
    }
  }
  handleSearchData.value = searchData;

  function handleFormCreateSaved(res: any, isUpdateReview?: boolean, isContinue?: boolean) {
    if (needInitDetail.value || activeFormKey.value === FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER) {
      searchData(undefined, res.id);
    } else {
      searchData();
    }
    if (
      activeFormKey.value === FormDesignKeyEnum.CUSTOMER &&
      !needInitDetail.value &&
      !isContinue &&
      !isUpdateReview &&
      hasAnyPermission(['CUSTOMER_MANAGEMENT_CONTACT:ADD'])
    ) {
      // 新建客户后打开新建联系人
      activeSourceId.value = res.id;
      initialSourceName.value = res.name;
      activeFormKey.value = FormDesignKeyEnum.CONTACT;
      nextTick(() => {
        formCreateDrawerVisible.value = true;
      });
    }
  }

  function handleFormReview(res: any) {
    reviewByFormResult(res, {
      onSuccess: () => {
        handleFormCreateSaved(res, true);
      },
    });
  }

  function refreshCurrentView() {
    // 编辑视图、生成图表也可能切换视图，此时由 activeTab 监听器恢复排序后查询。
    if (listConditions.value.viewId === activeTab.value) searchData();
  }

  function handleGeneratedChart(res: FilterResult, form: FilterForm) {
    keyword.value = '';
    isAdvancedSearchMode.value = true;
    advancedOriginalForm.value = form;
    setAdvanceFilter(res);
    tableAdvanceFilterRef.value?.initFormModal(form, true);
    refreshCurrentView();
  }

  const { initTableViewChartParams } = useViewChartParams();

  function viewChartCallBack(params: ViewChartResult) {
    const { viewId, formModel, filterResult } = params;
    advancedOriginalForm.value = formModel;
    isAdvancedSearchMode.value = true;
    tableAdvanceFilterRef.value?.initFormModal(formModel, true);
    setAdvanceFilter(filterResult);
    if (viewId) activeTab.value = viewId;
  }

  watch(activeTab, (val, _, onCleanup) => {
    if (!val) return;
    checkedRowKeys.value = [];
    initTableViewChartParams(viewChartCallBack);
    if (val !== activeTab.value) return;
    setLoadListParams({ keyword: keyword.value, viewId: val });

    let stale = false;
    onCleanup(() => {
      stale = true;
    });
    crmTableRef.value?.setColumnSort(val, { waitForColumns: true, isCurrent: () => !stale });
  });

  watch(
    () => tableRefreshId.value,
    () => {
      checkedRowKeys.value = [];
      searchData();
    }
  );

  function removeItemFromList(id: string) {
    if (deleteExecute.value) {
      searchData();
      return;
    }

    checkedRowKeys.value = checkedRowKeys.value.filter((key) => key !== id);
    propsRes.value.data = propsRes.value.data.filter((item) => item.id !== id);
    propsRes.value.crmPagination = {
      ...propsRes.value.crmPagination,
      itemCount: (propsRes.value.crmPagination?.itemCount ?? 1) - 1,
    };
    getStatistic();
  }

  async function handleMoveRefresh() {
    await initApprovalPermission();
    if (Array.isArray(moveIds.value)) {
      tableRefreshId.value += 1;
      return;
    }
    removeItemFromList(moveIds.value.toString());
  }

  watch(
    () => tableRemoveRefreshId.value,
    (val) => {
      if (val) {
        removeItemFromList(val);
      }
    }
  );

  watch(
    () => props.detailTabResourceId,
    (resourceId) => {
      if (resourceId) {
        searchData();
      }
    },
    { immediate: true, flush: 'post' }
  );

  onMounted(() => {
    emit('init', {
      filterConfigList: filterConfigList.value,
      customFieldsFilterConfig: customFieldsFilterConfig.value as FilterFormItem[],
    });
    if (route.query.id) {
      activeFormKey.value = FormDesignKeyEnum.CUSTOMER;
      activeSourceId.value = route.query.id as string;
      showOverviewDrawer.value = true;
    }
  });

  onBeforeUnmount(() => {
    sessionStorage.removeItem(STORAGE_VIEW_CHART_KEY);
  });
  useRelatedTableChanges(props, [() => tableRefreshId.value, () => tableRemoveRefreshId.value]);
</script>

<style lang="less" scoped>
  :deep(.n-tabs-scroll-padding) {
    width: 16px !important;
  }
</style>
