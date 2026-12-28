<template>
  <CrmTable
    ref="crmTableRef"
    v-model:checked-row-keys="checkedRowKeys"
    v-bind="propsRes"
    :aggregate-values="canAggregate ? aggregateValues : undefined"
    :class="`crm-quotation-table-${props.formKey}`"
    :action-config="props.readonly ? undefined : actionConfig"
    :not-show-table-filter="isAdvancedSearchMode"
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
        <n-button
          v-if="!props.readonly && !props.hideCreate && hasAnyPermission(['OPPORTUNITY_QUOTATION:ADD'])"
          type="primary"
          :loading="createLoading"
          @click="handleCreate"
        >
          {{ t('opportunity.quotation.new') }}
        </n-button>
      </div>
    </template>
    <template #actionRight>
      <CrmAdvanceFilter
        ref="tableAdvanceFilterRef"
        v-model:keyword="keyword"
        :search-placeholder="t('opportunity.quotation.searchPlaceholder')"
        :custom-fields-config-list="customFieldsFilterConfig"
        :filter-config-list="filterConfigList"
        @adv-search="handleAdvSearch"
        @keyword-search="searchByKeyword"
      />
    </template>

    <template #view>
      <CrmViewSelect
        v-if="!props.sourceId && !props.detailTabResourceId"
        v-model:active-tab="activeTab"
        :type="FormDesignKeyEnum.OPPORTUNITY_QUOTATION"
        :custom-fields-config-list="customFieldsFilterConfig"
        :filter-config-list="filterConfigList"
        @refresh-table-data="searchData"
      />
    </template>
  </CrmTable>
  <approvalModal v-model:show="showApprovalModal" :quotationIds="checkedRowKeys" @refresh="handleApprovalSuccess" />
  <detailDrawer
    v-model:visible="showDetailDrawer"
    :source-id="activeSourceId"
    @edit="handleEdit"
    @approval-success="() => initApprovalPermission(true)"
    @refresh="() => searchData(undefined, activeSourceId)"
    @remove="removeItemFromList(activeSourceId)"
  />
  <CrmFormCreateDrawer
    v-model:visible="formCreateDrawerVisible"
    :form-key="activeFormKey"
    :source-id="activeSourceId"
    :need-init-detail="needInitDetail"
    :initial-source-name="initialSourceName"
    :other-save-params="otherSaveParams"
    :link-form-info="linkFormInfo"
    :link-form-key="linkFormKey"
    @saved="handleFormCreateSaved"
    @review="handleFormReview"
  />
  <batchOperationResultModal v-model:visible="resultVisible" :result="batchResult" :name="batchOperationName" />
  <CrmBatchEditModal
    v-model:visible="showEditModal"
    v-model:field-list="editFieldList"
    :ids="checkedRowKeys"
    :form-key="FormDesignKeyEnum.OPPORTUNITY_QUOTATION"
    :show-approval-tip="batchEditApprovalTip"
    @refresh="handleRefresh"
  />

  <OptOverviewDrawer
    v-model:show="showOverviewDrawer"
    :detail="activeOpportunity"
    @refresh="handleRefresh"
    @open-customer-drawer="handleShowCustomerDrawer"
  />

  <customerOverviewDrawer
    v-model:show="showCustomerOverviewDrawer"
    :source-id="activeSourceCustomerId"
    :readonly="isCustomerReadonly"
  />
  <openSeaOverviewDrawer
    v-model:show="showCustomerOpenseaOverviewDrawer"
    :source-id="activeSourceCustomerId"
    :readonly="isCustomerReadonly"
    :pool-id="poolId"
    :hidden-columns="hiddenColumns"
  />
</template>

<script setup lang="ts">
  import { useRoute } from 'vue-router';
  import { DataTableRowKey, NButton, useMessage } from 'naive-ui';

  import { FieldTypeEnum, FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { ProcessStatusEnum } from '@lib/shared/enums/process';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import useLocale from '@lib/shared/locale/useLocale';
  import { characterLimit } from '@lib/shared/method';
  import { BatchOperationResult, QuotationItem } from '@lib/shared/models/opportunity';
  import { FormDetailTabQuery, LeadPoolItem } from '@lib/shared/models/system/module';

  import CrmAdvanceFilter from '@/components/pure/crm-advance-filter/index.vue';
  import { FilterForm, FilterFormItem, FilterResult } from '@/components/pure/crm-advance-filter/type';
  import type { ActionsItem } from '@/components/pure/crm-more-action/type';
  import CrmNameTooltip from '@/components/pure/crm-name-tooltip/index.vue';
  import CrmTable from '@/components/pure/crm-table/index.vue';
  import CrmTableButton from '@/components/pure/crm-table-button/index.vue';
  import CrmTag from '@/components/pure/crm-tag/index.vue';
  import CrmApprovalPopover from '@/components/business/crm-approval/components/crm-approval-popover.vue';
  import batchOperationResultModal from '@/components/business/crm-batch-edit-modal/components/batchOperationResultModal.vue';
  import CrmBatchEditModal from '@/components/business/crm-batch-edit-modal/index.vue';
  import CrmFormCreateDrawer from '@/components/business/crm-form-create-drawer/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import CrmViewSelect from '@/components/business/crm-view-select/index.vue';
  import OptOverviewDrawer from '../optOverviewDrawer.vue';
  import approvalModal from './approvalModal.vue';
  import detailDrawer from './detail.vue';
  import customerOverviewDrawer from '@/views/customer/components/customerOverviewDrawer.vue';
  import openSeaOverviewDrawer from '@/views/customer/components/openSeaOverviewDrawer.vue';

  import { batchVoided, deleteQuotation, getOpenSeaOptions, getQuotationStatistic, voidQuotation } from '@/api/modules';
  import { getModuleFilterConfigList } from '@/config/messageFilterConfig';
  import { quotationDataActionMap } from '@/config/opportunity';
  import { processStatusOptions } from '@/config/process';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import useFormCreateTable from '@/hooks/useFormCreateTable';
  import useModal from '@/hooks/useModal';
  import useOpenNewPage from '@/hooks/useOpenNewPage';
  import { useRelatedTableChanges } from '@/hooks/useRelatedDataRefresh';
  import useTableAggregate from '@/hooks/useTableAggregate';
  import { hasAnyPermission } from '@/utils/permission';

  import { FullPageEnum } from '@/enums/routeEnum';

  const { openModal } = useModal();
  const { t } = useI18n();
  const Message = useMessage();
  const { currentLocale } = useLocale(Message.loading);

  const { openNewPage } = useOpenNewPage();

  const props = defineProps<{
    formKey: FormDesignKeyEnum.OPPORTUNITY_QUOTATION;
    sourceName?: string;
    sourceId?: string;
    readonly?: boolean;
    hideCreate?: boolean;
    openseaHiddenColumns?: string[];
    refreshKey?: number;
    parentFormId?: string;
    parentResourceId?: string;
    detailTabResourceId?: string;
    detailTabQuery?: FormDetailTabQuery;
    detailTabPageFormId?: string;
    tableKey?: string;
    hideOperationColumn?: boolean;
  }>();

  const route = useRoute();
  const checkedRowKeys = ref<DataTableRowKey[]>([]);
  const resultVisible = ref(false);
  const batchResult = ref<BatchOperationResult>({
    success: 0,
    fail: 0,
    errorMessages: '',
  });
  const batchOperationName = ref(t('common.batchVoid'));
  const formCreateDrawerVisible = ref(false);
  const activeSourceId = ref('');
  const initialSourceName = ref('');
  const needInitDetail = ref(false);
  const activeFormKey = ref(FormDesignKeyEnum.OPPORTUNITY_QUOTATION);

  const activeTab = ref();
  const keyword = ref('');
  const tableRefreshId = ref(0);
  const tableRemoveRefreshSignal = ref({ id: '', key: 0 });
  const tableRefreshItemId = ref('');

  const showApprovalModal = ref(false);
  const showEditModal = ref(false);
  function handleBatchApproval() {
    showApprovalModal.value = true;
    batchOperationName.value = t('common.batchApproval');
  }

  const { initFormConfig: initEditFormConfig, fieldList: editFieldList } = useFormCreateApi({
    formKey: ref(FormDesignKeyEnum.OPPORTUNITY_QUOTATION),
  });
  function handleBatchEdit() {
    initEditFormConfig();
    showEditModal.value = true;
  }

  function handleRefresh() {
    checkedRowKeys.value = [];
    tableRefreshId.value += 1;
  }

  function handleApprovalSuccess(val: BatchOperationResult) {
    batchResult.value = val;
    resultVisible.value = true;
    handleRefresh();
  }

  const batchVoidApprovalContentTip = ref('');
  // 批量作废
  function handleBatchVoid() {
    batchOperationName.value = t('common.batchVoid');
    const content = `${batchVoidApprovalContentTip.value} ${t('opportunity.quotation.invalidContentTip')}`;
    openModal({
      type: 'error',
      title: t('opportunity.quotation.batchInvalidTitleTip', { number: checkedRowKeys.value.length }),
      content,
      positiveText: t('common.confirmVoid'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          const result = await batchVoided({
            ids: checkedRowKeys.value,
          });
          batchResult.value = result;
          resultVisible.value = true;
          handleRefresh();
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  function handleBatchAction(item: ActionsItem) {
    switch (item.key) {
      case 'approval':
        handleBatchApproval();
        break;
      case 'batchEdit':
        handleBatchEdit();
        break;
      case 'voided':
        handleBatchVoid();
        break;
      default:
        break;
    }
  }

  const otherSaveParams = ref<Record<string, any>>({
    id: '',
  });

  const createLoading = ref(false);
  const linkFormKey = ref(FormDesignKeyEnum.BUSINESS);
  const linkFormInfo = ref();
  const sourceId = ref(props.sourceId || '');
  const { initFormDetail, initFormConfig, linkFormFieldMap } = useFormCreateApi({
    formKey: computed(() => linkFormKey.value),
    sourceId,
  });
  async function handleCreate() {
    try {
      createLoading.value = true;
      activeFormKey.value = FormDesignKeyEnum.OPPORTUNITY_QUOTATION;
      activeSourceId.value = props.sourceId ?? '';
      initialSourceName.value = props.sourceId ? props.sourceName ?? '' : '';
      needInitDetail.value = false;
      if (props.sourceId) {
        linkFormKey.value = FormDesignKeyEnum.BUSINESS;
        await initFormConfig();
        await initFormDetail(false, true);
      }
      linkFormInfo.value = linkFormFieldMap.value;
      formCreateDrawerVisible.value = true;
    } catch (error) {
      // eslint-disable-next-line no-console
      console.error(error);
    } finally {
      createLoading.value = false;
    }
  }

  function handleEdit(id: string) {
    activeFormKey.value = FormDesignKeyEnum.OPPORTUNITY_QUOTATION;
    activeSourceId.value = id;
    needInitDetail.value = true;
    otherSaveParams.value.id = id;
    linkFormInfo.value = undefined;
    formCreateDrawerVisible.value = true;
  }

  function handleVoid(row: QuotationItem) {
    openModal({
      type: 'error',
      title: t('opportunity.quotation.voidTitleTip', { name: characterLimit(row.name) }),
      content: t('opportunity.quotation.invalidContentTip'),
      positiveText: t('common.confirmVoid'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await voidQuotation(row.id);
          Message.success(t('common.voidSuccess'));
          tableRefreshItemId.value = row.id;
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  const showDetailDrawer = ref(false);
  function handleDownload(id: string) {
    openNewPage(FullPageEnum.FULL_PAGE_EXPORT_QUOTATION, { id });
  }

  const {
    initApprovalPermission,
    resolveRowOperation,
    getBatchReviewActions,
    enableApproval,
    showApprovalStatus,
    deleteExecute,
    hasApprovalScopedPermission,
    getApprovalActionTip,
  } = useApprovalOperation<QuotationItem>({
    formType: FormDesignKeyEnum.OPPORTUNITY_QUOTATION,
    dataActionMap: quotationDataActionMap,
    shouldUseRolePermissionOnly: (row) => row.invalid,
    specialActionFilter: (row, actionKeys) => {
      if (row.invalid) {
        return actionKeys.filter((key) => key === 'delete');
      }
      return actionKeys;
    },
  });

  const batchEditApprovalTip = computed(() =>
    getApprovalActionTip(['OPPORTUNITY_QUOTATION:UPDATE'], 'common.batchEditApprovalTip')
  );

  const batchVoidApprovalTip = computed(() =>
    getApprovalActionTip(['OPPORTUNITY_QUOTATION:VOIDED'], 'common.batchVoidApprovalTip')
  );

  watch(
    () => batchVoidApprovalTip.value,
    (val) => {
      batchVoidApprovalContentTip.value = val ? `${val}，` : val;
    }
  );

  const { reviewByFormResult, reviewByResourceId, revokeByResourceId, batchReviewByResourceIds } =
    useApprovalResourceAction({
      formKey: FormDesignKeyEnum.OPPORTUNITY_QUOTATION,
      onBatchReviewSuccess: handleRefresh,
    });

  function handleDelete(row: QuotationItem) {
    openModal({
      type: 'error',
      title: t('opportunity.quotation.deleteTitleTip', { name: characterLimit(row.name) }),
      content: t('opportunity.quotation.deleteContentTip'),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await deleteQuotation(row.id);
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

  function handleApproval(row: QuotationItem) {
    if (!hasApprovalScopedPermission(row, ['OPPORTUNITY_QUOTATION:READ'])) {
      return;
    }
    activeSourceId.value = row.id;
    showDetailDrawer.value = true;
  }

  function handleReview(row: QuotationItem) {
    reviewByResourceId(row.id, {
      onSuccess: (resourceId) => {
        tableRefreshItemId.value = resourceId;
      },
    });
  }

  function handleRevoke(row: QuotationItem) {
    revokeByResourceId(row.id, {
      onSuccess: async (resourceId) => {
        await initApprovalPermission();
        tableRefreshItemId.value = resourceId;
      },
    });
  }

  function handleActionSelect(row: QuotationItem, actionKey: string, done?: () => void) {
    switch (actionKey) {
      case 'edit':
        handleEdit(row.id);
        break;
      case 'review':
        handleReview(row);
        break;
      case 'voided':
        handleVoid(row);
        break;
      case 'revoke':
        handleRevoke(row);
        break;
      case 'delete':
        handleDelete(row);
        break;
      case 'download':
        handleDownload(row.id);
        break;
      default:
        break;
    }
  }

  const showOverviewDrawer = ref<boolean>(false);
  const activeOpportunity = ref();
  function showOpportunityDrawer(row: QuotationItem) {
    showOverviewDrawer.value = true;
    activeOpportunity.value = {
      id: row.opportunityId,
      name: row.opportunityName,
    };
  }
  const showCustomerOverviewDrawer = ref(false);
  const showCustomerOpenseaOverviewDrawer = ref(false);
  const poolId = ref<string>('');
  const activeSourceCustomerId = ref<string>('');
  const isCustomerReadonly = ref(false);

  const openSeaOptions = ref<LeadPoolItem[]>([]);
  function handleOpenCustomerDrawer(
    params: { customerId: string; inCustomerPool: boolean; poolId: string },
    readonly = false
  ) {
    activeSourceCustomerId.value = params.customerId;
    if (params.inCustomerPool) {
      if (hasAnyPermission(['CUSTOMER_MANAGEMENT_POOL:READ'])) {
        showCustomerOpenseaOverviewDrawer.value = true;
        poolId.value = params.poolId;
      } else {
        Message.warning(t('opportunity.noOpenSeaPermission'));
      }
    } else {
      showCustomerOverviewDrawer.value = true;
    }
    isCustomerReadonly.value = readonly;
  }

  function handleShowCustomerDrawer(params: { customerId: string; inCustomerPool: boolean; poolId: string }) {
    handleOpenCustomerDrawer(params, true);
  }

  async function initOpenSeaOptions() {
    if (hasAnyPermission(['CUSTOMER_MANAGEMENT_POOL:READ'])) {
      const res = await getOpenSeaOptions();
      openSeaOptions.value = res;
    }
  }

  const hiddenColumns = computed<string[]>(() => {
    const openSeaSetting = openSeaOptions.value.find((item) => item.id === poolId.value);
    return openSeaSetting?.fieldConfigs.filter((item) => !item.enable).map((item) => item.fieldId) || [];
  });

  onBeforeMount(() => {
    initOpenSeaOptions();
  });

  await initApprovalPermission();

  const { useTableRes, customFieldsFilterConfig, fieldList } = await useFormCreateTable({
    formKey: props.formKey,
    tableKey: props.tableKey,
    detailTabResourceId: props.detailTabResourceId,
    detailTabPageFormId: props.detailTabPageFormId,
    detailTabQuery: props.detailTabQuery,
    hideOperationColumn: props.hideOperationColumn,
    containerClass: `.crm-quotation-table-${props.formKey}`,
    operationColumn: props.readonly
      ? undefined
      : {
          key: 'operation',
          width: currentLocale.value === 'en-US' ? 235 : 170,
          fixed: 'right',
          render: (row: QuotationItem) => {
            const operation = resolveRowOperation(row);
            return operation.groupList.length
              ? h(CrmOperationButton, {
                  groupList: operation.groupList,
                  moreList: operation.moreList,
                  onSelect: (key: string, done?: () => void) => handleActionSelect(row, key, done),
                })
              : '-';
          },
        },
    specialRender: {
      name: (row: QuotationItem) => {
        const canOpenDetail = hasApprovalScopedPermission(row, ['OPPORTUNITY_QUOTATION:READ']);
        const createNameButton = () =>
          h(
            CrmTableButton,
            {
              onClick: () => {
                activeSourceId.value = row.id;
                showDetailDrawer.value = true;
              },
            },
            { default: () => row.name, trigger: () => row.name }
          );
        return canOpenDetail ? createNameButton() : h(CrmNameTooltip, { text: row.name });
      },
      opportunityId: (row: QuotationItem) => {
        return hasAnyPermission(['OPPORTUNITY_MANAGEMENT:READ']) && row.opportunityName
          ? h(
              CrmTableButton,
              {
                onClick: () => {
                  showOpportunityDrawer(row);
                },
              },
              { default: () => row.opportunityName, trigger: () => row.opportunityName }
            )
          : h(CrmNameTooltip, { text: row.opportunityName });
      },
      invalid: (row: QuotationItem) => {
        return h(
          CrmTag,
          {
            type: row.invalid ? 'default' : 'info',
            theme: 'light',
          },
          {
            default: () => (row.invalid ? t('common.voided') : t('common.normal')),
          }
        );
      },
      approvalStatus: (row: QuotationItem) => {
        const canOpenDetail = hasApprovalScopedPermission(row, ['OPPORTUNITY_QUOTATION:READ']);
        return h(CrmApprovalPopover, {
          status: row.approvalStatus,
          formKey: props.formKey,
          sourceId: row.id,
          showMore: canOpenDetail,
          disabled: row.approvalStatus !== ProcessStatusEnum.UNAPPROVED,
          onMore: () => {
            handleApproval(row);
          },
        });
      },
    },
    permission: ['OPPORTUNITY_QUOTATION:VOIDED', 'OPPORTUNITY_QUOTATION:UPDATE'],
    readonly: props.readonly,
    enableApproval,
    showApprovalStatus,
  });

  const actionConfig = computed(<BatchActionConfig>() => {
    return {
      baseAction: [
        {
          label: t('common.batchEdit'),
          key: 'batchEdit',
          permission: ['OPPORTUNITY_QUOTATION:UPDATE'],
        },
        ...getBatchReviewActions(batchReviewByResourceIds),
        {
          label: t('common.batchVoid'),
          key: 'voided',
          permission: ['OPPORTUNITY_QUOTATION:VOIDED'],
        },
      ],
    };
  });
  const { propsRes, propsEvent, loadList, setLoadListParams, setAdvanceFilter, listConditions, tableQueryParams } =
    useTableRes;
  const canAggregate = computed(() => !props.sourceId && !props.detailTabResourceId);
  const { aggregateValues, getStatistic, setAggregateFields } = useTableAggregate('amount', async (aggregateFields) => {
    if (!canAggregate.value || !tableQueryParams.value.current) return undefined;
    return getQuotationStatistic({ ...listConditions.value, aggregateFields });
  });
  watch(tableQueryParams, ({ current }) => {
    if (current === 1) getStatistic();
  });
  const isAdvancedSearchMode = ref(false);
  const crmTableRef = ref<InstanceType<typeof CrmTable>>();

  const filterConfigList = computed<FilterFormItem[]>(() =>
    getModuleFilterConfigList('quotation', {
      approvalStatusOptions: showApprovalStatus.value ? processStatusOptions : undefined,
    })
  );

  function handleAdvSearch(filter: FilterResult, isAdvancedMode: boolean, originalForm?: FilterForm) {
    keyword.value = '';
    isAdvancedSearchMode.value = isAdvancedMode;
    setAdvanceFilter(filter);
    loadList();
    crmTableRef.value?.scrollTo({ top: 0 });
  }

  function searchData(_keyword?: string, refreshId?: string) {
    setLoadListParams({
      keyword: _keyword ?? keyword.value,
      ...(props.detailTabResourceId ? {} : { viewId: props.sourceId ? 'ALL' : activeTab.value }),
      opportunityId: props.sourceId,
    });
    loadList(false, refreshId);
    if (!refreshId) {
      crmTableRef.value?.scrollTo({ top: 0 });
    }
  }

  function searchByKeyword(val: string) {
    keyword.value = val;
    nextTick(() => {
      searchData();
    });
  }

  const notifyRelatedDataChange = useRelatedTableChanges(props, [
    () => tableRefreshId.value,
    () => tableRemoveRefreshSignal.value,
    () => tableRefreshItemId.value,
  ]);

  function handleFormCreateSaved() {
    if (needInitDetail.value) {
      searchData(undefined, activeSourceId.value);
    } else {
      searchData();
    }
    notifyRelatedDataChange();
  }

  function handleFormReview(res: any) {
    reviewByFormResult(res, {
      onSuccess: () => {
        handleFormCreateSaved();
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
    () => tableRefreshItemId.value,
    (val) => {
      if (val) {
        searchData(undefined, val);
        tableRefreshItemId.value = '';
      }
    }
  );

  onBeforeMount(() => {
    if (props.sourceId) {
      searchData();
    }
  });

  watch(
    () => activeTab.value,
    async (val) => {
      if (val) {
        checkedRowKeys.value = [];
        setLoadListParams({
          keyword: keyword.value,
          viewId: props.sourceId ? 'ALL' : activeTab.value,
          opportunityId: props.sourceId,
        });
        crmTableRef.value?.setColumnSort(val);
      }
    },
    { immediate: true }
  );

  watch([() => tableRefreshId.value, () => props.refreshKey], () => {
    checkedRowKeys.value = [];
    searchData();
  });

  onMounted(() => {
    if (props.detailTabResourceId) {
      searchData();
      return;
    }
    if (route.query.id && !props.sourceId) {
      activeSourceId.value = route.query.id as string;
      showDetailDrawer.value = true;
    }
  });
</script>

<style scoped></style>
