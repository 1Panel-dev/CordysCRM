<template>
  <CrmTable
    ref="crmTableRef"
    v-model:checked-row-keys="checkedRowKeys"
    v-bind="propsRes"
    :fullscreen-target-ref="props.fullscreenTargetRef"
    :class="`crm-contract-payment-table-${FormDesignKeyEnum.INVOICE}`"
    :not-show-table-filter="isAdvancedSearchMode"
    :action-config="props.readonly ? undefined : actionConfig"
    :aggregate-values="canAggregate ? aggregateValues : undefined"
    @aggregate-fields-change="setAggregateFields"
    @page-change="propsEvent.pageChange"
    @page-size-change="propsEvent.pageSizeChange"
    @sorter-change="propsEvent.sorterChange"
    @filter-change="propsEvent.filterChange"
    @batch-action="handleBatchAction"
    @refresh="searchData"
  >
    <template #actionLeft>
      <div class="flex items-center gap-[12px]">
        <n-button
          v-if="!props.readonly && !props.hideCreate"
          v-permission="['CONTRACT_INVOICE:ADD']"
          :loading="createLoading"
          type="primary"
          @click="handleNewClick"
        >
          {{ t('invoice.new') }}
        </n-button>
        <CrmImportButton
          v-if="
            hasAnyPermission(['CONTRACT_INVOICE:IMPORT']) &&
            !props.isContractTab &&
            !props.readonly &&
            !props.hideCreate
          "
          :api-type="FormDesignKeyEnum.INVOICE"
          :title="t('module.invoice')"
          @import-success="() => searchData()"
        />
        <n-button
          v-if="!props.detailTabResourceId && !props.isContractTab && !props.customerId"
          v-permission="['CONTRACT_INVOICE:EXPORT']"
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
        :filter-config-list="filterConfigList"
        @adv-search="handleAdvSearch"
        @keyword-search="searchData"
      />
    </template>
    <template #view>
      <CrmViewSelect
        v-if="!props.isContractTab && !props.detailTabResourceId && !props.customerId"
        v-model:active-tab="activeTab"
        :type="FormDesignKeyEnum.INVOICE"
        :custom-fields-config-list="customFieldsFilterConfig"
        :filter-config-list="filterConfigList"
        :advanced-original-form="advancedOriginalForm"
        :route-name="ContractRouteEnum.CONTRACT_INVOICE"
        @refresh-table-data="searchData"
      />
    </template>
  </CrmTable>

  <CrmFormCreateDrawer
    v-model:visible="formCreateDrawerVisible"
    :form-key="FormDesignKeyEnum.INVOICE"
    :source-id="activeSourceId"
    :need-init-detail="needInitDetail"
    :initial-source-name="initialSourceName"
    :link-form-key="FormDesignKeyEnum.CONTRACT"
    :link-form-info="linkFormFieldMap"
    :link-scenario="FormLinkScenarioEnum.CONTRACT_TO_INVOICE"
    @saved="handleFormCreateSaved"
    @review="handleFormReview"
  />
  <CrmTableExportModal
    v-model:show="showExportModal"
    :params="exportParams"
    :export-columns="exportColumns"
    :is-export-all="isExportAll"
    :show-approval-tip="exportApprovalTip"
    type="invoice"
    @create-success="handleExportCreateSuccess"
  />

  <DetailDrawer
    v-model:visible="showDetailDrawer"
    :sourceId="activeSourceId"
    :readonly="props.readonly && !props.independentDetail"
    @approval-success="() => initApprovalPermission(true)"
    @refresh="searchData(undefined, activeSourceId)"
    @delete="removeItemFromList(activeSourceId)"
    @open-contract-drawer="showContractDrawer"
    @open-customer-drawer="showCustomerDrawer"
  />
</template>

<script setup lang="ts">
  import { useRoute } from 'vue-router';
  import { DataTableRowKey, NButton, useMessage } from 'naive-ui';

  import { FormDesignKeyEnum, FormLinkScenarioEnum } from '@lib/shared/enums/formDesignEnum';
  import { ProcessStatusEnum } from '@lib/shared/enums/process';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import useLocale from '@lib/shared/locale/useLocale';
  import { ExportTableColumnItem } from '@lib/shared/models/common';
  import type { ContractInvoiceItem } from '@lib/shared/models/contract';
  import { FormDetailTabQuery } from '@lib/shared/models/system/module';

  import { COMMON_SELECTION_OPERATORS } from '@/components/pure/crm-advance-filter/index';
  import CrmAdvanceFilter from '@/components/pure/crm-advance-filter/index.vue';
  import { FilterForm, FilterFormItem, FilterResult } from '@/components/pure/crm-advance-filter/type';
  import type { ActionsItem } from '@/components/pure/crm-more-action/type';
  import CrmNameTooltip from '@/components/pure/crm-name-tooltip/index.vue';
  import CrmTable from '@/components/pure/crm-table/index.vue';
  import { BatchActionConfig } from '@/components/pure/crm-table/type';
  import CrmTableButton from '@/components/pure/crm-table-button/index.vue';
  import CrmApprovalPopover from '@/components/business/crm-approval/components/crm-approval-popover.vue';
  import renderApprovalConfirmContent from '@/components/business/crm-approval/utils/renderApprovalConfirmContent';
  import CrmFormCreateDrawer from '@/components/business/crm-form-create-drawer/index.vue';
  import CrmImportButton from '@/components/business/crm-import-button/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import CrmTableExportModal from '@/components/business/crm-table-export-modal/index.vue';
  import CrmViewSelect from '@/components/business/crm-view-select/index.vue';
  import DetailDrawer from './detail.vue';

  import { batchDeleteInvoiced, deleteInvoiced, getCustomerInvoiceList, getInvoicedStatistic } from '@/api/modules';
  import { deleteInvoiceContentMap } from '@/config/contract';
  import { getModuleFilterConfigList } from '@/config/messageFilterConfig';
  import { processStatusOptions } from '@/config/process';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import useFormCreateTable from '@/hooks/useFormCreateTable';
  import useModal from '@/hooks/useModal';
  import { useRelatedTableChanges } from '@/hooks/useRelatedDataRefresh';
  import useTableAggregate from '@/hooks/useTableAggregate';
  import { getExportColumns } from '@/utils/export';
  import { hasAnyPermission } from '@/utils/permission';

  import { ContractRouteEnum } from '@/enums/routeEnum';

  const props = defineProps<{
    fullscreenTargetRef?: HTMLElement | null;
    isContractTab?: boolean;
    customerId?: string;
    sourceId?: string; // 合同详情下
    sourceName?: string;
    readonly?: boolean;
    hideCreate?: boolean;
    independentDetail?: boolean;
    parentFormId?: string;
    parentResourceId?: string;
    detailTabResourceId?: string;
    detailTabQuery?: FormDetailTabQuery;
    detailTabPageFormId?: string;
    tableKey?: string;
    hideOperationColumn?: boolean;
  }>();
  const emit = defineEmits<{
    (e: 'openBusinessTitleDrawer', params: { id: string }): void;
    (e: 'openContractDrawer', params: { id: string }): void;
    (e: 'openCustomerDrawer', params: { customerId: string; inCustomerPool: boolean; poolId: string }): void;
  }>();

  const { t } = useI18n();
  const route = useRoute();
  const Message = useMessage();
  const { currentLocale } = useLocale(Message.loading);
  const { openModal } = useModal();
  const activeTab = ref();
  const keyword = ref('');
  const tableRefreshId = ref(0);
  const tableRemoveRefreshSignal = ref({ id: '', key: 0 });
  const tableItemRefreshId = ref('');
  // 操作
  const checkedRowKeys = ref<DataTableRowKey[]>([]);

  const formCreateDrawerVisible = ref(false);
  const activeSourceId = ref(props.sourceId || '');
  const initialSourceName = ref('');
  const needInitDetail = ref(false);

  const createLoading = ref(false);
  const linkFormKey = ref(FormDesignKeyEnum.CONTRACT);
  const { initFormDetail, initFormConfig, linkFormFieldMap } = useFormCreateApi({
    formKey: linkFormKey,
    sourceId: activeSourceId,
  });

  async function handleNewClick() {
    try {
      createLoading.value = true;
      activeSourceId.value = props.isContractTab ? props.sourceId || '' : '';
      initialSourceName.value = props.isContractTab ? props.sourceName || '' : '';
      needInitDetail.value = false;
      if (props.isContractTab) {
        linkFormKey.value = FormDesignKeyEnum.CONTRACT;
        await initFormConfig();
        await initFormDetail(false, true);
      }
      formCreateDrawerVisible.value = true;
    } catch (error) {
      // eslint-disable-next-line no-console
      console.error(error);
    } finally {
      createLoading.value = false;
    }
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

  const invoiceDataActionMap = {
    edit: {
      label: t('common.edit'),
      key: 'edit',
      permission: ['CONTRACT_INVOICE:UPDATE'],
    },
    delete: {
      label: t('common.delete'),
      key: 'delete',
      permission: ['CONTRACT_INVOICE:DELETE'],
    },
  };

  const {
    initApprovalPermission,
    resolveRowOperation,
    getBatchReviewActions,
    enableApproval,
    showApprovalStatus,
    deleteExecute,
    hasApprovalScopedPermission,
    getApprovalActionTip,
  } = useApprovalOperation<ContractInvoiceItem>({
    formType: FormDesignKeyEnum.INVOICE,
    dataActionMap: invoiceDataActionMap,
    specialActionFilter: (_row, actionKeys) => {
      return props.readonly ? [] : actionKeys;
    },
  });

  const { reviewByFormResult, reviewByResourceId, revokeByResourceId, batchReviewByResourceIds } =
    useApprovalResourceAction({
      formKey: FormDesignKeyEnum.INVOICE,
      onBatchReviewSuccess: () => {
        tableRefreshId.value += 1;
      },
    });

  const actionConfig = computed<BatchActionConfig>(() => ({
    baseAction: [
      {
        label: t('common.exportChecked'),
        key: 'exportChecked',
        permission: ['CONTRACT_INVOICE:EXPORT'],
      },
      ...getBatchReviewActions(batchReviewByResourceIds),
      {
        label: t('common.batchDelete'),
        key: 'batchDelete',
        permission: ['CONTRACT_INVOICE:DELETE'],
      },
    ],
  }));

  const batchDeleteApprovalTip = computed(() =>
    getApprovalActionTip(['CONTRACT_INVOICE:DELETE'], 'common.batchDeleteApprovalTip')
  );

  // 批量删除
  function handleBatchDelete() {
    openModal({
      type: 'error',
      size: 'medium',
      title: t('invoice.batchDeleteTitle', { count: checkedRowKeys.value.length }),
      content: renderApprovalConfirmContent(t('invoice.batchDelete'), batchDeleteApprovalTip.value),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await batchDeleteInvoiced(checkedRowKeys.value as string[]);
          if (!deleteExecute.value) {
            await initApprovalPermission(true);
          }
          tableRefreshId.value += 1;
          Message.success(deleteExecute.value ? t('common.reviewSuccess') : t('common.deleteSuccess'));
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  function handleBatchAction(item: ActionsItem) {
    switch (item.key) {
      case 'exportChecked':
        isExportAll.value = false;
        showExportModal.value = true;
        break;
      case 'batchDelete':
        handleBatchDelete();
        break;
      default:
        break;
    }
  }

  const showDetailDrawer = ref(false);

  function handleDelete(row: ContractInvoiceItem, approvalEnable: boolean) {
    openModal({
      type: 'error',
      title: t('common.deleteConfirmTitle', { name: row.name }),
      content: approvalEnable
        ? deleteInvoiceContentMap[row.approvalStatus]
        : deleteInvoiceContentMap[ProcessStatusEnum.NONE],
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await deleteInvoiced(row.id);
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

  function handleEdit(id: string) {
    activeSourceId.value = id;
    needInitDetail.value = true;
    formCreateDrawerVisible.value = true;
  }

  function showDetail(row: ContractInvoiceItem) {
    if (row && !hasApprovalScopedPermission(row, ['CONTRACT_INVOICE:READ'])) {
      return;
    }
    activeSourceId.value = row.id;
    showDetailDrawer.value = true;
  }

  function handleRevoke(row: ContractInvoiceItem) {
    revokeByResourceId(row.id, {
      onSuccess: async (resourceId) => {
        await initApprovalPermission();
        tableItemRefreshId.value = resourceId;
      },
    });
  }

  function handleReview(row: ContractInvoiceItem) {
    reviewByResourceId(row.id, {
      onSuccess: (resourceId) => {
        tableItemRefreshId.value = resourceId;
      },
    });
  }

  async function handleActionSelect(row: ContractInvoiceItem, actionKey: string, approvalEnable: boolean) {
    switch (actionKey) {
      case 'edit':
        handleEdit(row.id);
        break;
      case 'revoke':
        handleRevoke(row);
        break;
      case 'delete':
        handleDelete(row, approvalEnable);
        break;
      case 'review':
        handleReview(row);
        break;
      default:
        break;
    }
  }

  function showContractDrawer(params: { id: string }) {
    if (props.isContractTab) {
      showDetailDrawer.value = false;
    } else {
      emit('openContractDrawer', {
        id: params.id,
      });
    }
  }

  function showCustomerDrawer(params: { customerId: string; inCustomerPool: boolean; poolId: string }) {
    if (props.customerId && params.customerId === props.customerId) {
      showDetailDrawer.value = false;
      return;
    }
    emit('openCustomerDrawer', {
      customerId: params.customerId,
      inCustomerPool: params.inCustomerPool,
      poolId: params.poolId,
    });
  }

  function showBusinessTitleDetail(businessTitleId: string) {
    emit('openBusinessTitleDrawer', {
      id: businessTitleId,
    });
  }

  function getOperationWidth(approvalEnable: boolean) {
    if (approvalEnable) {
      return currentLocale.value === 'en-US' ? 180 : 180;
    }
    return 170;
  }

  await initApprovalPermission();

  const { useTableRes, customFieldsFilterConfig, fieldList } = await useFormCreateTable({
    formKey: props.isContractTab ? FormDesignKeyEnum.CONTRACT_INVOICE : FormDesignKeyEnum.INVOICE,
    listApi: props.customerId ? getCustomerInvoiceList : undefined,
    readonly: props.readonly,
    tableKey: props.tableKey,
    detailTabResourceId: props.detailTabResourceId,
    detailTabPageFormId: props.detailTabPageFormId,
    detailTabQuery: props.detailTabQuery,
    hideOperationColumn: props.hideOperationColumn,
    operationColumn: {
      key: 'operation',
      width: computed(() => getOperationWidth(enableApproval.value)) as unknown as number,
      fixed: 'right',
      render: (row: ContractInvoiceItem) => {
        const operation = resolveRowOperation(row);
        return operation.groupList.length
          ? h(CrmOperationButton, {
              groupList: operation.groupList,
              moreList: operation.moreList,
              onSelect: (key: string) => handleActionSelect(row, key, enableApproval.value),
            })
          : '-';
      },
    },
    specialRender: {
      name: (row: ContractInvoiceItem) => {
        return hasApprovalScopedPermission(row, ['CONTRACT_INVOICE:READ'])
          ? h(
              CrmTableButton,
              {
                onClick: () => {
                  showDetail(row);
                },
              },
              { default: () => row.name, trigger: () => row.name }
            )
          : h(CrmNameTooltip, { text: row.name });
      },
      contractId: (row: ContractInvoiceItem) => {
        return props.isContractTab || !hasAnyPermission(['CONTRACT:READ']) || !row.contractName
          ? h(
              CrmNameTooltip,
              { text: row.contractName },
              {
                default: () => row.contractName,
              }
            )
          : h(
              CrmTableButton,
              {
                onClick: () => {
                  showContractDrawer({ id: row.contractId });
                },
              },
              { default: () => row.contractName, trigger: () => row.contractName }
            );
      },
      approvalStatus: (row: ContractInvoiceItem) =>
        h(CrmApprovalPopover, {
          status: row.approvalStatus,
          formKey: FormDesignKeyEnum.INVOICE,
          sourceId: row.id,
          showMore: hasApprovalScopedPermission(row, ['CONTRACT_INVOICE:READ']),
          disabled: row.approvalStatus !== ProcessStatusEnum.UNAPPROVED,
          onMore: () => {
            showDetail(row);
          },
        }),
      businessTitleId: (row: ContractInvoiceItem) =>
        hasAnyPermission(['CONTRACT_BUSINESS_TITLE:READ'])
          ? h(
              CrmTableButton,
              {
                onClick: () => {
                  showBusinessTitleDetail(row.businessTitleId);
                },
              },
              { default: () => row.businessTitleName, trigger: () => row.businessTitleName }
            )
          : h(
              CrmNameTooltip,
              { text: row.businessTitleName },
              {
                default: () => row.businessTitleName,
              }
            ),
    },
    permission: ['CONTRACT_INVOICE:EXPORT', 'CONTRACT_INVOICE:DELETE'],
    containerClass: `.crm-contract-payment-table-${FormDesignKeyEnum.INVOICE}`,
    enableApproval,
    showApprovalStatus,
  });
  const { propsRes, propsEvent, tableQueryParams, loadList, setLoadListParams, setAdvanceFilter, listConditions } =
    useTableRes;

  const canAggregate = computed(() => !props.isContractTab && !props.detailTabResourceId && !props.customerId);
  const { aggregateValues, getStatistic, setAggregateFields } = useTableAggregate('', async (aggregateFields) => {
    if (!canAggregate.value || !tableQueryParams.value.current) return undefined;
    return getInvoicedStatistic({ ...listConditions.value, aggregateFields });
  });

  watch(tableQueryParams, ({ current }) => {
    if (current === 1) getStatistic();
  });

  const exportColumns = computed<ExportTableColumnItem[]>(() =>
    getExportColumns(propsRes.value.columns, customFieldsFilterConfig.value as FilterFormItem[], fieldList.value, true)
  );

  const exportParams = computed(() => {
    return {
      ...tableQueryParams.value,
      ids: checkedRowKeys.value,
      contractId: props.sourceId,
    };
  });

  const exportApprovalTip = computed(() =>
    getApprovalActionTip(['CONTRACT_INVOICE:EXPORT'], 'common.exportApprovalTip')
  );

  // 表格
  const filterConfigList = computed<FilterFormItem[]>(() =>
    getModuleFilterConfigList('invoice', {
      approvalStatusOptions: showApprovalStatus.value ? processStatusOptions : undefined,
      selectionOperators: COMMON_SELECTION_OPERATORS,
    })
  );

  const crmTableRef = ref<InstanceType<typeof CrmTable>>();
  const tableAdvanceFilterRef = ref<InstanceType<typeof CrmAdvanceFilter>>();

  const isAdvancedSearchMode = ref(false);
  const advancedOriginalForm = ref<FilterForm | undefined>();
  function handleAdvSearch(filter: FilterResult, isAdvancedMode: boolean, originalForm?: FilterForm) {
    keyword.value = '';
    advancedOriginalForm.value = originalForm;
    isAdvancedSearchMode.value = isAdvancedMode;
    setAdvanceFilter(filter);
    loadList();
    crmTableRef.value?.scrollTo({ top: 0 });
  }

  function searchData(val?: string, refreshId?: string) {
    setLoadListParams({
      keyword: val ?? keyword.value,
      ...(props.detailTabResourceId || props.customerId ? {} : { viewId: activeTab.value }),
      ...(props.customerId ? { customerId: props.customerId } : { contractId: props.sourceId }),
    });
    loadList(false, refreshId);
    if (!refreshId) {
      crmTableRef.value?.scrollTo({ top: 0 });
    }
  }

  onMounted(() => {
    if (route.query.id) {
      activeSourceId.value = String(route.query.id);
      showDetailDrawer.value = true;
    }
    if (props.detailTabResourceId || props.customerId) {
      searchData();
    }
  });

  watch(
    () => tableRefreshId.value,
    () => {
      checkedRowKeys.value = [];
      searchData();
    }
  );

  const notifyRelatedDataChange = useRelatedTableChanges(props, [
    () => tableRefreshId.value,
    () => tableRemoveRefreshSignal.value,
    () => tableItemRefreshId.value,
  ]);

  function handleFormCreateSaved(res: any) {
    if (needInitDetail.value) {
      searchData(undefined, res.id);
    } else {
      searchData();
    }
    notifyRelatedDataChange();
  }

  function handleFormReview(res: any) {
    reviewByFormResult(res, {
      onSuccess: () => {
        handleFormCreateSaved(res);
      },
    });
  }

  function removeItemFromList(id: string) {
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

  watch(
    () => tableRemoveRefreshSignal.value,
    (val) => {
      if (val.id) {
        removeItemFromList(val.id);
      }
    }
  );

  watch(
    () => tableItemRefreshId.value,
    (val) => {
      if (val) {
        searchData(undefined, val);
        tableItemRefreshId.value = '';
      }
    }
  );

  onBeforeMount(async () => {
    await initApprovalPermission();
    if (props.isContractTab) {
      searchData();
    }
  });

  watch(
    () => activeTab.value,
    (val) => {
      if (val) {
        checkedRowKeys.value = [];
        setLoadListParams({
          keyword: keyword.value,
          viewId: activeTab.value,
          contractId: props.sourceId,
        });
        crmTableRef.value?.setColumnSort(val);
      }
    }
  );

  watch(
    () => showExportModal.value,
    (val) => {
      if (val) {
        initApprovalPermission();
      }
    }
  );
</script>
