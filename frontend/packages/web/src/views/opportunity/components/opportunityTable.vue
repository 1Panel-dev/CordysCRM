<template>
  <div v-if="homeConditions === null" class="flex h-full items-center justify-center gap-[12px]">
    {{ t('api.responseError') }}
    <n-button :loading="stageLoading" @click="initStageConfig">{{ t('common.retry') }}</n-button>
  </div>
  <CrmTable
    v-else
    ref="crmTableRef"
    v-model:checked-row-keys="checkedRowKeys"
    v-bind="propsRes"
    :aggregate-values="canAggregate ? aggregateValues : undefined"
    :class="`crm-opportunity-table-${props.formKey}`"
    :not-show-table="activeShowType === 'billboard'"
    show-aggregate-summary-without-table
    :not-show-table-filter="isAdvancedSearchMode"
    :action-config="actionConfig"
    :fullscreen-target-ref="props.fullscreenTargetRef"
    :hiddenBackToTop="activeShowType === 'billboard'"
    :customTotal="activeShowType === 'billboard'"
    @aggregate-fields-change="setAggregateFields"
    @page-change="propsEvent.pageChange"
    @page-size-change="propsEvent.pageSizeChange"
    @sorter-change="propsEvent.sorterChange"
    @filter-change="filterChange"
    @batch-action="handleBatchAction"
    @refresh="searchData"
  >
    <template #actionLeft>
      <slot
        v-if="props.readonly && props.formKey === FormDesignKeyEnum.SEARCH_ADVANCED_OPPORTUNITY"
        name="searchTableTotal"
        :total="propsRes.crmPagination?.itemCount || 0"
      />
      <div class="flex items-center gap-[12px]">
        <n-button
          v-if="hasAnyPermission(['OPPORTUNITY_MANAGEMENT:ADD']) && !props.readonly && !props.hideCreate"
          :loading="createLoading"
          type="primary"
          @click="handleCreate"
        >
          {{ t('opportunity.createOpportunity') }}
        </n-button>
        <CrmImportButton
          v-if="
            hasAnyPermission(['OPPORTUNITY_MANAGEMENT:IMPORT']) &&
            !props.isCustomerTab &&
            !props.readonly &&
            !props.hideCreate
          "
          :api-type="FormDesignKeyEnum.BUSINESS"
          :title="t('module.businessManagement')"
          @import-success="() => searchData()"
        />
        <n-button
          v-if="
            !props.detailTabResourceId &&
            !props.isCustomerTab &&
            hasAnyPermission(['OPPORTUNITY_MANAGEMENT:EXPORT']) &&
            !props.readonly
          "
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
        :search-placeholder="t('opportunity.searchPlaceholder')"
        :custom-fields-config-list="customFieldsFilterConfig"
        :filter-config-list="filterConfigList"
        @adv-search="handleAdvSearch"
        @keyword-search="searchByKeyword"
      />
      <n-tabs
        v-if="!props.isCustomerTab && !props.hiddenAdvanceFilter && !props.hideBoard"
        v-model:value="activeShowType"
        type="segment"
        size="large"
        class="show-type-tabs"
      >
        <n-tab-pane name="table" class="hidden">
          <template #tab><CrmIcon type="iconicon_list" /></template>
        </n-tab-pane>
        <n-tab-pane name="billboard" class="hidden">
          <template #tab><CrmIcon type="iconicon_waterfalls" /></template>
        </n-tab-pane>
      </n-tabs>
    </template>
    <template #view>
      <CrmViewSelect
        v-if="isOpportunityList"
        v-model:active-tab="activeTab"
        :type="FormDesignKeyEnum.BUSINESS"
        :custom-fields-config-list="customFieldsFilterConfig"
        :filter-config-list="filterConfigList"
        :advanced-original-form="advancedOriginalForm"
        :route-name="OpportunityRouteEnum.OPPORTUNITY_OPT"
        @refresh-table-data="refreshCurrentView"
        @generated-chart="handleGeneratedChart"
      />
    </template>
    <template v-if="activeShowType === 'billboard' && listConditions.viewId" #other>
      <billboard
        ref="billboardRef"
        :keyword="listConditions.keyword"
        :view-id="activeTab"
        :advance-filter="advanceFilter"
        :enable-approval="enableApproval"
        :has-stage-permission="(item) => hasApprovalScopedPermission(item, ['OPPORTUNITY_MANAGEMENT:RESIGN'])"
        @change="getStatistic()"
        @open-detail="handleOpenDetail"
        @init="handleBillboardInit"
      />
    </template>
    <template v-if="activeShowType === 'billboard'" #totalRight>
      <div class="shrink-0">{{ t('crmPagination.total', { count: billboardTotalCount }) }}</div>
    </template>
  </CrmTable>
  <TransferModal
    v-model:show="showTransferModal"
    :is-batch="true"
    :source-ids="checkedRowKeys"
    :save-api="transferOpt"
    :show-approval-tip="batchTransferApprovalTip"
    @load-list="handleRefresh"
  />
  <OptOverviewDrawer
    v-model:show="showOverviewDrawer"
    :detail="activeOpportunity"
    :readonly="props.readonly"
    @approval-success="() => initApprovalPermission(true)"
    @refresh="() => searchData(undefined, activeOpportunity?.id)"
    @remove="removeItemFromList(activeOpportunity?.id || '')"
    @open-customer-drawer="handleOpenCustomerDrawer"
  />
  <CrmFormCreateDrawer
    v-model:visible="formCreateDrawerVisible"
    :form-key="realFormKey"
    :other-save-params="otherFollowRecordSaveParams"
    :source-id="activeSourceId"
    :initial-source-name="initialSourceName"
    :need-init-detail="needInitDetail"
    :link-form-info="linkFormInfo"
    :link-form-key="linkFormKey"
    :link-scenario="linkScenario"
    @saved="handleFormCreateSaved"
    @review="handleFormReview"
  />
  <CrmTableExportModal
    v-model:show="showExportModal"
    :params="exportParams"
    :export-columns="exportColumns"
    :is-export-all="isExportAll"
    type="opportunity"
    @create-success="handleExportCreateSuccess"
  />
  <openSeaOverviewDrawer
    v-model:show="showOpenSeaOverviewDrawer"
    :pool-id="openSea"
    :source-id="activeSourceId"
    :hidden-columns="props.openseaHiddenColumns || []"
    @change="searchData(undefined, activeSourceId)"
  />

  <CrmBatchEditModal
    v-model:visible="showEditModal"
    v-model:field-list="editFieldList"
    :ids="checkedRowKeys"
    :form-key="FormDesignKeyEnum.BUSINESS"
    :show-approval-tip="batchEditApprovalTip"
    @refresh="handleRefresh"
  />
</template>

<script setup lang="ts">
  import { useRoute } from 'vue-router';
  import { DataTableRowKey, NButton, NTabPane, NTabs, useMessage } from 'naive-ui';

  import { FieldTypeEnum, FormDesignKeyEnum, FormLinkScenarioEnum } from '@lib/shared/enums/formDesignEnum';
  import { OpportunitySearchTypeEnum } from '@lib/shared/enums/opportunityEnum';
  import { ProcessStatusEnum } from '@lib/shared/enums/process';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import useLocale from '@lib/shared/locale/useLocale';
  import { characterLimit } from '@lib/shared/method';
  import { ExportTableColumnItem } from '@lib/shared/models/common';
  import type { TransferParams } from '@lib/shared/models/customer/index';
  import type { OpportunityItem, OpportunityStageConfig } from '@lib/shared/models/opportunity';
  import { FormDetailTabQuery } from '@lib/shared/models/system/module';

  import CrmAdvanceFilter from '@/components/pure/crm-advance-filter/index.vue';
  import { FilterForm, FilterFormItem, FilterResult } from '@/components/pure/crm-advance-filter/type';
  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import type { ActionsItem } from '@/components/pure/crm-more-action/type';
  import CrmNameTooltip from '@/components/pure/crm-name-tooltip/index.vue';
  import CrmTable from '@/components/pure/crm-table/index.vue';
  import { BatchActionConfig } from '@/components/pure/crm-table/type';
  import CrmTableButton from '@/components/pure/crm-table-button/index.vue';
  import { useAiListContext } from '@/components/business/ai-chat/composables/useAiPageContext';
  import CrmApprovalPopover from '@/components/business/crm-approval/components/crm-approval-popover.vue';
  import renderApprovalConfirmContent from '@/components/business/crm-approval/utils/renderApprovalConfirmContent';
  import CrmBatchEditModal from '@/components/business/crm-batch-edit-modal/index.vue';
  import CrmFormCreateDrawer from '@/components/business/crm-form-create-drawer/index.vue';
  import CrmImportButton from '@/components/business/crm-import-button/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import { OpenDetailType } from '@/components/business/crm-stage-board/types';
  import CrmTableExportModal from '@/components/business/crm-table-export-modal/index.vue';
  import TransferModal from '@/components/business/crm-transfer-modal/index.vue';
  import TransferForm from '@/components/business/crm-transfer-modal/transferForm.vue';
  import CrmViewSelect from '@/components/business/crm-view-select/index.vue';
  import billboard from './billboard/index.vue';
  import OptOverviewDrawer from './optOverviewDrawer.vue';
  import openSeaOverviewDrawer from '@/views/customer/components/openSeaOverviewDrawer.vue';

  import {
    batchDeleteOpt,
    deleteOpt,
    getFormDetailTabStatistic,
    getOpportunityStageConfig,
    getOptStatistic,
    transferOpt,
  } from '@/api/modules';
  import { getModuleFilterConfigList } from '@/config/messageFilterConfig';
  import { defaultTransferForm, getOptHomeConditions } from '@/config/opportunity';
  import { processStatusOptions } from '@/config/process';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import useFormCreateTable from '@/hooks/useFormCreateTable';
  import useLocalForage from '@/hooks/useLocalForage';
  import useModal from '@/hooks/useModal';
  import { useRelatedTableChanges } from '@/hooks/useRelatedDataRefresh';
  import useTableAggregate from '@/hooks/useTableAggregate';
  import useUpdateReviewChange from '@/hooks/useUpdateReviewChange';
  import useViewChartParams, { STORAGE_VIEW_CHART_KEY, ViewChartResult } from '@/hooks/useViewChartParams';
  import { useUserStore } from '@/store';
  import { getExportColumns } from '@/utils/export';
  import { hasAllPermission, hasAnyPermission } from '@/utils/permission';

  import { OpportunityRouteEnum } from '@/enums/routeEnum';

  const useStore = useUserStore();
  const { setItem, getItem } = useLocalForage();

  const props = defineProps<{
    isCustomerTab?: boolean;
    sourceId?: string; // 客户详情下时传入客户 ID
    customerName?: string; // 客户名称
    fullscreenTargetRef?: HTMLElement | null;
    readonly?: boolean;
    hideCreate?: boolean;
    openseaHiddenColumns?: string[];
    formKey:
      | FormDesignKeyEnum.CUSTOMER_OPPORTUNITY
      | FormDesignKeyEnum.BUSINESS
      | FormDesignKeyEnum.SEARCH_ADVANCED_OPPORTUNITY;
    hiddenAdvanceFilter?: boolean;
    isLimitShowDetail?: boolean; // 是否根据权限限查看详情
    hiddenTotal?: boolean;
    parentFormId?: string;
    parentResourceId?: string;
    detailTabResourceId?: string;
    detailTabQuery?: FormDetailTabQuery;
    detailTabPageFormId?: string;
    tableKey?: string;
    hideOperationColumn?: boolean;
    hideBoard?: boolean;
  }>();
  const emit = defineEmits<{
    (
      e: 'openCustomerDrawer',
      params: { customerId: string; inCustomerPool: boolean; poolId: string },
      readonly: boolean
    ): void;
    (e: 'init', val: { filterConfigList: FilterFormItem[]; customFieldsFilterConfig: FilterFormItem[] }): void;
  }>();

  const Message = useMessage();
  const { openModal } = useModal();
  const { t } = useI18n();
  const route = useRoute();
  const { currentLocale } = useLocale(Message.loading);
  const { getUpdateReviewExtraParams } = useUpdateReviewChange();

  const checkedRowKeys = ref<DataTableRowKey[]>([]);
  const activeShowType = ref<'table' | 'billboard'>();
  const activeTab = ref();
  const keyword = ref('');
  const tableRefreshId = ref(0);
  const billboardTotalCount = ref(0);
  const tableRemoveRefreshId = ref('');

  const stageConfig = ref<OpportunityStageConfig>();
  const stageLoading = ref(false);
  async function initStageConfig() {
    stageLoading.value = true;
    try {
      stageConfig.value = await getOpportunityStageConfig();
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    } finally {
      stageLoading.value = false;
    }
  }
  const successStage = computed(() =>
    stageConfig.value?.stageConfigList.find((item) => item.type === 'END' && item.rate === '100')
  );
  const failureStage = computed(() =>
    stageConfig.value?.stageConfigList.find((item) => item.type === 'END' && item.rate === '0')
  );
  const transferForm = ref<TransferParams>({
    owner: null,
    ids: [],
  });
  const transferFormRef = ref<InstanceType<typeof TransferForm>>();
  const transferLoading = ref(false);
  const handleAdvanceFilter = ref<null | ((...args: any[]) => void)>(null);
  const handleSearchData = ref<null | ((...args: any[]) => void)>(null);

  const opportunityDataActionMap = computed<Record<string, ActionsItem>>(() => ({
    edit: {
      label: t('common.edit'),
      key: 'edit',
      permission: ['OPPORTUNITY_MANAGEMENT:UPDATE'],
    },
    followUp: {
      label: t('opportunity.followUp'),
      key: 'followUp',
      permission: ['FOLLOW_RECORD:ADD'],
    },
    transfer: {
      label: t('common.transfer'),
      key: 'transfer',
      popConfirmProps: {
        loading: transferLoading.value,
        title: t('common.transfer'),
        positiveText: t('common.confirm'),
        iconType: 'primary',
      },
      popSlotContent: 'transferPopContent',
      permission: ['OPPORTUNITY_MANAGEMENT:TRANSFER'],
    },
    delete: {
      label: t('common.delete'),
      key: 'delete',
      permission: ['OPPORTUNITY_MANAGEMENT:DELETE'],
    },
  }));

  const hasBackStagePermission = computed(() =>
    hasAllPermission(['OPPORTUNITY_MANAGEMENT:UPDATE', 'OPPORTUNITY_MANAGEMENT:RESIGN'])
  );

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
  } = useApprovalOperation<OpportunityItem>({
    formType: FormDesignKeyEnum.BUSINESS,
    dataActionMap: () => opportunityDataActionMap.value,
    approvalStatusIndependentActionKeys: ['followUp'],
    specialActionFilter: (row, actionKeys) => {
      if (row.stage === failureStage.value?.id) {
        return actionKeys.filter((key) => ['review', 'revoke', 'transfer', 'delete'].includes(key));
      }

      if (row.stage === successStage.value?.id && !hasBackStagePermission.value) {
        return actionKeys.filter((key) => ['review', 'revoke', 'transfer', 'delete'].includes(key));
      }

      return actionKeys;
    },
  });
  const batchEditApprovalTip = computed(() =>
    getApprovalActionTip(['OPPORTUNITY_MANAGEMENT:UPDATE'], 'common.batchEditApprovalTip')
  );
  const batchDeleteApprovalTip = computed(() =>
    getApprovalActionTip(['OPPORTUNITY_MANAGEMENT:DELETE'], 'common.batchDeleteApprovalTip')
  );
  const batchTransferApprovalTip = computed(() =>
    getApprovalActionTip(['OPPORTUNITY_MANAGEMENT:TRANSFER'], 'common.batchTransferApprovalTip')
  );

  const { reviewByFormResult, reviewByResourceId, revokeByResourceId, batchReviewByResourceIds } =
    useApprovalResourceAction({
      formKey: FormDesignKeyEnum.BUSINESS,
      onBatchReviewSuccess: () => {
        tableRefreshId.value += 1;
      },
    });

  const actionConfig = computed<BatchActionConfig>(() => {
    if (props.readonly) {
      return {
        baseAction: [
          {
            label: t('common.exportChecked'),
            key: 'exportChecked',
            permission: ['OPPORTUNITY_MANAGEMENT:EXPORT'],
          },
        ],
      };
    }
    return {
      baseAction: [
        {
          label: t('common.exportChecked'),
          key: 'exportChecked',
          permission: ['OPPORTUNITY_MANAGEMENT:EXPORT'],
        },
        {
          label: t('common.batchEdit'),
          key: 'batchEdit',
          permission:
            activeTab.value !== OpportunitySearchTypeEnum.OPPORTUNITY_SUCCESS
              ? ['OPPORTUNITY_MANAGEMENT:UPDATE']
              : ['OPPORTUNITY_MANAGEMENT:UPDATE', 'OPPORTUNITY_MANAGEMENT:RESIGN'],
        },
        {
          label: t('common.batchTransfer'),
          key: 'batchTransfer',
          permission: ['OPPORTUNITY_MANAGEMENT:TRANSFER'],
        },
        ...getBatchReviewActions(batchReviewByResourceIds),
        {
          label: t('common.batchDelete'),
          key: 'batchDelete',
          permission: ['OPPORTUNITY_MANAGEMENT:DELETE'],
        },
      ],
    };
  });

  function handleRefresh() {
    checkedRowKeys.value = [];
    tableRefreshId.value += 1;
  }

  // 批量转移
  const showTransferModal = ref<boolean>(false);
  function handleBatchTransfer() {
    showTransferModal.value = true;
  }

  // 批量删除
  function handleBatchDelete() {
    openModal({
      type: 'error',
      size: 'medium',
      title: t('opportunity.batchDeleteTitleTip', { number: checkedRowKeys.value.length }),
      content: renderApprovalConfirmContent(t('opportunity.batchDeleteContentTip'), batchDeleteApprovalTip.value),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await batchDeleteOpt(checkedRowKeys.value);
          if (!deleteExecute.value) {
            await initApprovalPermission(true);
          }
          Message.success(t('common.deleteSuccess'));
          handleRefresh();
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  const showEditModal = ref(false);
  const { initFormConfig: initEditFormConfig, fieldList: editFieldList } = useFormCreateApi({
    formKey: ref(FormDesignKeyEnum.BUSINESS),
  });
  function handleBatchEdit() {
    initEditFormConfig();
    showEditModal.value = true;
  }

  const showExportModal = ref<boolean>(false);
  const isExportAll = ref(false);

  function handleBatchAction(item: ActionsItem) {
    switch (item.key) {
      case 'batchTransfer':
        handleBatchTransfer();
        break;
      case 'batchDelete':
        handleBatchDelete();
        break;
      case 'batchEdit':
        handleBatchEdit();
        break;
      case 'exportChecked':
        isExportAll.value = false;
        showExportModal.value = true;
        break;
      default:
        break;
    }
  }

  const showOverviewDrawer = ref<boolean>(false);
  const activeSourceId = ref('');
  const activeOpportunity = ref<Partial<OpportunityItem>>();
  const formCreateDrawerVisible = ref(false);
  const realFormKey = ref<FormDesignKeyEnum>(FormDesignKeyEnum.BUSINESS);
  const initialSourceName = ref('');
  const needInitDetail = ref(false);

  function handleExportAllClick() {
    showExportModal.value = true;
    isExportAll.value = true;
  }

  function handleExportCreateSuccess() {
    checkedRowKeys.value = [];
  }

  const otherFollowRecordSaveParams = ref({
    type: 'BUSINESS',
    id: '',
    opportunityId: '',
  });

  const createLoading = ref(false);
  const linkFormKey = ref(FormDesignKeyEnum.CUSTOMER);
  const sourceId = ref(props.sourceId || '');
  const linkFormInfo = ref();
  const { initFormDetail, initFormConfig, linkFormFieldMap } = useFormCreateApi({
    formKey: computed(() => linkFormKey.value),
    sourceId,
  });
  const linkScenario = computed(() => {
    if (realFormKey.value === FormDesignKeyEnum.FOLLOW_RECORD_BUSINESS) {
      return FormLinkScenarioEnum.OPPORTUNITY_TO_RECORD;
    }
    if (props.isCustomerTab) {
      return FormLinkScenarioEnum.CUSTOMER_TO_OPPORTUNITY;
    }
    return undefined;
  });

  // 编辑
  function handleEdit(id: string) {
    realFormKey.value = FormDesignKeyEnum.BUSINESS;
    otherFollowRecordSaveParams.value.id = id;
    needInitDetail.value = true;
    linkFormInfo.value = undefined;
    formCreateDrawerVisible.value = true;
  }

  // 跟进
  async function handleFollowUp(row: OpportunityItem) {
    realFormKey.value = FormDesignKeyEnum.FOLLOW_RECORD_BUSINESS;
    linkFormKey.value = FormDesignKeyEnum.BUSINESS;
    sourceId.value = row.id;
    await initFormConfig();
    await initFormDetail(false, true);
    linkFormInfo.value = linkFormFieldMap.value;
    otherFollowRecordSaveParams.value.opportunityId = row.id;
    const { customerName, customerId, name } = row;
    initialSourceName.value = JSON.stringify({
      name,
      customerName,
      customerId,
    });
    needInitDetail.value = false;
    formCreateDrawerVisible.value = true;
  }

  // 删除
  function handleDelete(row: OpportunityItem) {
    openModal({
      type: 'error',
      title: t('common.deleteConfirmTitle', { name: characterLimit(row.name) }),
      content: t('opportunity.batchDeleteContentTip'),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await deleteOpt(row.id);
          if (!deleteExecute.value) {
            await initApprovalPermission(true);
          }
          Message.success(deleteExecute.value ? t('common.reviewSuccess') : t('common.deleteSuccess'));
          tableRemoveRefreshId.value = row.id;
        } catch (error) {
          // eslint-disable-next-line no-console
          console.log(error);
        }
      },
    });
  }

  function resetTransferForm() {
    transferForm.value = { ...defaultTransferForm };
  }

  function handleTransferPopUpdate(key: string, show: boolean) {
    if (key === 'transfer' && show) {
      resetTransferForm();
    }
  }

  // 转移
  function handleTransfer(row: OpportunityItem, done?: () => void) {
    transferFormRef.value?.formRef?.validate(async (error) => {
      if (!error) {
        try {
          const extraParams = await getUpdateReviewExtraParams(Boolean(row.approved && updateExecute.value));
          if (extraParams === false) {
            return;
          }

          transferLoading.value = true;
          await transferOpt({
            ...transferForm.value,
            ids: [row.id],
            ...extraParams,
          });
          Message.success(t('common.transferSuccess'));
          resetTransferForm();
          tableRefreshId.value += 1;
          done?.();
        } catch (e) {
          // eslint-disable-next-line no-console
          console.log(e);
        } finally {
          transferLoading.value = false;
        }
      }
    });
  }

  function handleActionSelect(row: OpportunityItem, actionKey: string, done?: () => void) {
    activeSourceId.value = row.id;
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
        handleEdit(row.id);
        break;
      case 'followUp':
        handleFollowUp(row);
        break;
      case 'pop-transfer':
        handleTransfer(row, done);
        break;
      case 'delete':
        handleDelete(row);
        break;
      default:
        break;
    }
  }

  const showOpenSeaOverviewDrawer = ref<boolean>(false);
  const openSea = ref<string | number>('');

  defineExpose({
    handleAdvanceFilter,
    handleSearchData,
  });

  function showCustomerDrawer(row: any) {
    activeSourceId.value = row.customerId;
    if (row.inCustomerPool) {
      openSea.value = row.poolId ?? '';
      showOpenSeaOverviewDrawer.value = true;
    } else {
      emit(
        'openCustomerDrawer',
        {
          customerId: row.customerId,
          inCustomerPool: row.inCustomerPool,
          poolId: row.poolId || '',
        },
        false
      );
    }
  }

  const isOpportunityList =
    !props.isCustomerTab && !props.hiddenAdvanceFilter && !props.detailTabResourceId && !props.hideBoard;
  if (isOpportunityList) {
    // 先确定展示方式，避免挂载后恢复偏好时重复触发搜索。
    const [showType] = await Promise.all([
      getItem<'billboard' | 'table'>('opportunity-active-show-type'),
      initStageConfig(),
      initApprovalPermission(),
    ]);
    activeShowType.value = showType ?? 'table';
    // 从工作台按阶段跳入时，首次加载失败仍可重试一次。
    if (!stageConfig.value && route.query.dim && route.query.status && route.query.key) await initStageConfig();
  } else {
    await initStageConfig();
    await initApprovalPermission();
  }

  const { useTableRes, customFieldsFilterConfig, reasonOptions, fieldList } = await useFormCreateTable({
    formKey: props.formKey,
    keepLatestQuery: isOpportunityList,
    tableKey: props.tableKey,
    detailTabResourceId: props.detailTabResourceId,
    detailTabPageFormId: props.detailTabPageFormId,
    detailTabQuery: props.detailTabQuery,
    hideOperationColumn: props.hideOperationColumn,
    excludeFieldIds: ['customerId'],
    containerClass: `.crm-opportunity-table-${props.formKey}`,
    operationColumn: props.readonly
      ? undefined
      : {
          key: 'operation',
          width: currentLocale.value === 'en-US' ? 250 : 200,
          fixed: 'right',
          render: (row: OpportunityItem) => {
            const operation = resolveRowOperation(row);
            return operation.groupList.length
              ? h(
                  CrmOperationButton,
                  {
                    groupList: operation.groupList,
                    moreList: operation.moreList,
                    onSelect: (key: string, done?: () => void) => handleActionSelect(row, key, done),
                    onCancel: resetTransferForm,
                    onPopUpdate: handleTransferPopUpdate,
                  },
                  {
                    transferPopContent: () =>
                      h(TransferForm, {
                        class: 'w-[320px] mt-[16px]',
                        form: transferForm.value,
                        ref: transferFormRef,
                      }),
                  }
                )
              : '-';
          },
        },
    specialRender: {
      name: (row: OpportunityItem) => {
        const createNameButton = () =>
          h(
            CrmTableButton,
            {
              onClick: () => {
                activeSourceId.value = row.id;
                activeOpportunity.value = row;
                realFormKey.value = FormDesignKeyEnum.BUSINESS;
                showOverviewDrawer.value = true;
              },
            },
            { default: () => row.name, trigger: () => row.name }
          );

        if (props.isLimitShowDetail) {
          return row.hasPermission && hasApprovalScopedPermission(row, ['OPPORTUNITY_MANAGEMENT:READ'])
            ? createNameButton()
            : h(CrmNameTooltip, { text: row.name });
        }
        return hasApprovalScopedPermission(row, ['OPPORTUNITY_MANAGEMENT:READ'])
          ? createNameButton()
          : h(CrmNameTooltip, { text: row.name });
      },
      customerId: (row: OpportunityItem) => {
        if (
          props.isCustomerTab ||
          props.formKey === FormDesignKeyEnum.SEARCH_ADVANCED_OPPORTUNITY ||
          (!row.inCustomerPool && !hasAnyPermission(['CUSTOMER_MANAGEMENT:READ'])) ||
          (row.inCustomerPool && !hasAnyPermission(['CUSTOMER_MANAGEMENT_POOL:READ']))
        ) {
          return h(
            CrmNameTooltip,
            { text: row.customerName },
            {
              default: () => row.customerName,
            }
          );
        }
        return row.customerName
          ? h(
              CrmTableButton,
              {
                onClick: () => {
                  showCustomerDrawer(row);
                },
              },
              { default: () => row.customerName, trigger: () => row.customerName }
            )
          : '-';
      },
      stage: (row: OpportunityItem) => {
        return row.stageName || '-';
      },
      approvalStatus: (row: OpportunityItem) =>
        h(CrmApprovalPopover, {
          status: row.approvalStatus ?? ProcessStatusEnum.NONE,
          formKey: FormDesignKeyEnum.BUSINESS,
          sourceId: row.id,
          showMore: hasApprovalScopedPermission(row, ['OPPORTUNITY_MANAGEMENT:READ']),
          disabled: row.approvalStatus !== ProcessStatusEnum.UNAPPROVED,
          onMore: () => {
            activeSourceId.value = row.id;
            activeOpportunity.value = row;
            realFormKey.value = FormDesignKeyEnum.BUSINESS;
            showOverviewDrawer.value = true;
          },
        }),
    },
    permission: [
      'OPPORTUNITY_MANAGEMENT:UPDATE',
      'OPPORTUNITY_MANAGEMENT:DELETE',
      'OPPORTUNITY_MANAGEMENT:TRANSFER',
      ...(props.isCustomerTab ? ['OPPORTUNITY_MANAGEMENT:EXPORT'] : []),
    ],
    hiddenTotal: computed(() => !!props.hiddenTotal),
    readonly: props.readonly,
    opportunityStage: stageConfig.value?.stageConfigList || [],
    enableApproval,
    showApprovalStatus,
  });
  const {
    propsRes,
    propsEvent,
    tableQueryParams,
    loadList,
    setLoadListParams,
    setAdvanceFilter,
    listConditions,
    advanceFilter,
  } = useTableRes;
  const advancedOriginalForm = ref<FilterForm | undefined>();
  useAiListContext(
    'opportunity',
    () => !props.detailTabResourceId && props.formKey === FormDesignKeyEnum.BUSINESS && !props.isCustomerTab,
    () => (activeShowType.value === 'billboard' ? [] : checkedRowKeys.value),
    useTableRes,
    advancedOriginalForm,
    {
      ready: approvalPermissionReady,
      canRead: (row) => hasApprovalScopedPermission(row, ['OPPORTUNITY_MANAGEMENT:READ']),
    }
  );
  const exportAllDisabled = computed(() => {
    const empty = activeShowType.value === 'billboard' ? !billboardTotalCount.value : !propsRes.value.data.length;
    return (
      empty || (isOpportunityList && (propsRes.value.loading || tableQueryParams.value.viewId !== activeTab.value))
    );
  });
  const exportParams = computed(() => {
    return {
      ...tableQueryParams.value,
      // 看板搜索不会重新请求表格，导出时使用看板已提交的关键词。
      ...(activeShowType.value === 'billboard' ? { keyword: listConditions.value.keyword } : {}),
      ids: checkedRowKeys.value,
      customerId: props.sourceId,
    };
  });

  const canAggregate = computed(() => props.formKey !== FormDesignKeyEnum.SEARCH_ADVANCED_OPPORTUNITY);
  const { aggregateValues, getStatistic, setAggregateFields } = useTableAggregate('amount', async (aggregateFields) => {
    if (!canAggregate.value || (isOpportunityList && !listConditions.value.viewId)) return undefined;
    const query = { ...listConditions.value, aggregateFields };
    if (props.detailTabResourceId) {
      if (!props.detailTabPageFormId || !props.detailTabQuery) return undefined;
      return getFormDetailTabStatistic(props.detailTabPageFormId, props.detailTabResourceId, {
        ...query,
        ...props.detailTabQuery,
      });
    }
    return getOptStatistic({ ...query, customerId: props.sourceId });
  });

  const crmTableRef = ref<InstanceType<typeof CrmTable>>();
  const billboardRef = ref<InstanceType<typeof billboard>>();

  function refreshBillboard() {
    billboardTotalCount.value = 0;
    billboardRef.value?.refresh();
    getStatistic();
  }

  const isAdvancedSearchMode = ref(false);
  function handleAdvSearch(filter: FilterResult, isAdvancedMode: boolean, originalForm?: FilterForm) {
    keyword.value = '';
    isAdvancedSearchMode.value = isAdvancedMode;
    advancedOriginalForm.value = originalForm;
    setAdvanceFilter(filter);
    if (activeShowType.value === 'billboard') {
      refreshBillboard();
    } else {
      loadList();
      getStatistic();
      crmTableRef.value?.scrollTo({ top: 0 });
    }
  }

  handleAdvanceFilter.value = handleAdvSearch;

  const tableAdvanceFilterRef = ref<InstanceType<typeof CrmAdvanceFilter>>();

  const filterConfigList = computed<FilterFormItem[]>(() =>
    getModuleFilterConfigList('opportunity', {
      approvalStatusOptions: showApprovalStatus.value ? processStatusOptions : undefined,
      stageOptions: stageConfig.value?.stageConfigList.map((stage) => ({ label: stage.name, value: stage.id })) || [],
      failureReasonOptions: reasonOptions.value as NonNullable<FilterFormItem['selectProps']>['options'],
    })
  );

  const exportColumns = computed<ExportTableColumnItem[]>(() =>
    getExportColumns(propsRes.value.columns, customFieldsFilterConfig.value as FilterFormItem[], fieldList.value, true)
  );

  function searchData(_keyword?: string, refreshId?: string) {
    if (
      !activeTab.value &&
      !props.isCustomerTab &&
      props.formKey !== FormDesignKeyEnum.SEARCH_ADVANCED_OPPORTUNITY &&
      !props.detailTabResourceId
    )
      return;
    setLoadListParams({
      keyword: _keyword ?? keyword.value,
      ...(props.detailTabResourceId ? {} : { viewId: activeTab.value }),
      customerId: props.sourceId,
    });
    if (activeShowType.value === 'billboard') {
      refreshBillboard();
    } else {
      loadList(false, refreshId);
      getStatistic();
      if (!refreshId) {
        crmTableRef.value?.scrollTo({ top: 0 });
      }
    }
  }

  watch(
    () => activeShowType.value,
    async (val) => {
      if (val) {
        if (!props.isCustomerTab && !props.hiddenAdvanceFilter) {
          await setItem(`opportunity-active-show-type`, activeShowType.value as 'table' | 'billboard');
        }
        searchData();
      }
    }
  );

  function refreshCurrentView() {
    // 编辑视图和生成图表可能同时切换视图，此时交给 activeTab 监听器查询。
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

  function filterChange(val: any) {
    propsEvent.value.filterChange(val);
    getStatistic();
  }
  handleSearchData.value = searchData;

  function searchByKeyword(val: string) {
    keyword.value = val;
    nextTick(() => {
      searchData();
    });
  }

  const homeQuery = route.query;
  const homeConditions = computed(() => {
    const { dim, status, timeField, key } = homeQuery;
    if (!isOpportunityList || !dim || !timeField || !key) return undefined;
    return getOptHomeConditions(
      dim as string,
      status as string,
      timeField as string,
      key as string,
      stageConfig.value?.stageConfigList
    );
  });

  function setHomePageParams() {
    if (!homeConditions.value) return;
    isAdvancedSearchMode.value = true;
    setAdvanceFilter(homeConditions.value);
    activeTab.value = homeQuery.type === 'SELF' ? homeQuery.type : useStore.getScopedValue;
    tableAdvanceFilterRef.value?.setAdvancedFilter(homeConditions.value, true);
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

  let isInitQuery = true;
  watch(activeTab, (val, _, onCleanup) => {
    if (!val) return;
    checkedRowKeys.value = [];
    billboardTotalCount.value = 0;
    if (isInitQuery) {
      isInitQuery = false;
      setHomePageParams();
      initTableViewChartParams(viewChartCallBack);
      // 工作台或图表可能指定另一个视图，只为最终视图恢复排序和汇总。
      if (val !== activeTab.value) return;
    }
    setLoadListParams({ keyword: keyword.value, viewId: val, customerId: props.sourceId });
    getStatistic();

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

  async function handleCreate() {
    try {
      createLoading.value = true;
      realFormKey.value = FormDesignKeyEnum.BUSINESS;
      activeSourceId.value = props.isCustomerTab ? props.sourceId || '' : '';
      initialSourceName.value = props.isCustomerTab ? props.customerName || '' : '';
      needInitDetail.value = false;
      if (props.isCustomerTab) {
        linkFormKey.value = FormDesignKeyEnum.CUSTOMER;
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

  onBeforeMount(async () => {
    if (props.isCustomerTab || props.detailTabResourceId) {
      searchData();
    }
  });

  onMounted(() => {
    emit('init', {
      filterConfigList: filterConfigList.value,
      customFieldsFilterConfig: customFieldsFilterConfig.value as FilterFormItem[],
    });

    if (!isOpportunityList) activeShowType.value = 'table';

    if (route.query.id && !props.isCustomerTab) {
      activeOpportunity.value = {
        id: route.query.id as string,
        opportunityName: route.query.opportunityName as string,
      };
      activeSourceId.value = route.query.id as string;
      realFormKey.value = FormDesignKeyEnum.BUSINESS;
      showOverviewDrawer.value = true;
    } else if (route.query.customerId) {
      showCustomerDrawer({
        customerId: route.query.customerId as string,
        inCustomerPool: route.query.inCustomerPool === 'true',
        poolId: route.query.poolId as string,
      });
    }
    if (props.isCustomerTab) {
      realFormKey.value = FormDesignKeyEnum.CUSTOMER_OPPORTUNITY;
    }
  });

  function handleOpenCustomerDrawer(params: { customerId: string; inCustomerPool: boolean; poolId: string }) {
    if (props.isCustomerTab && props.sourceId && params.customerId === props.sourceId) {
      showOverviewDrawer.value = false;
      return;
    }
    emit('openCustomerDrawer', params, true);
  }

  function handleOpenDetail(type: OpenDetailType, item: any) {
    if (type === 'customer') {
      showCustomerDrawer(item);
    } else if (type === 'opportunity') {
      activeSourceId.value = item.id;
      activeOpportunity.value = item;
      realFormKey.value = FormDesignKeyEnum.BUSINESS;
      showOverviewDrawer.value = true;
    }
  }

  function handleBillboardInit(total: number) {
    billboardTotalCount.value = total;
  }

  const notifyRelatedDataChange = useRelatedTableChanges(props, [
    () => tableRefreshId.value,
    () => tableRemoveRefreshId.value,
  ]);

  function handleFormCreateSaved(res: any) {
    if (needInitDetail.value || realFormKey.value === FormDesignKeyEnum.FOLLOW_RECORD_BUSINESS) {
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
      getStatistic();
      return;
    }

    checkedRowKeys.value = checkedRowKeys.value.filter((key) => key !== id);
    if (activeShowType.value === 'billboard') {
      refreshBillboard();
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
    () => tableRemoveRefreshId.value,
    (val) => {
      if (val) {
        removeItemFromList(val);
      }
    }
  );

  onBeforeUnmount(() => {
    sessionStorage.removeItem('homeData');
    sessionStorage.removeItem(STORAGE_VIEW_CHART_KEY);
  });
</script>

<style lang="less" scoped>
  .show-type-tabs {
    :deep(.n-tabs-tab) {
      padding: 6px;
    }
  }
</style>
