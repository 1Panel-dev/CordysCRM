<template>
  <CrmTable
    ref="crmTableRef"
    v-model:checked-row-keys="checkedRowKeys"
    v-bind="propsRes"
    :aggregate-values="canAggregate ? aggregateValues : undefined"
    class="crm-clue-table"
    :not-show-table-filter="isAdvancedSearchMode"
    :action-config="props.readonly ? undefined : actionConfig"
    :fullscreen-target-ref="leadCardRef"
    @aggregate-fields-change="setAggregateFields"
    @page-change="propsEvent.pageChange"
    @page-size-change="propsEvent.pageSizeChange"
    @sorter-change="propsEvent.sorterChange"
    @filter-change="propsEvent.filterChange"
    @batch-action="handleBatchAction"
    @refresh="handleTableRefresh"
  >
    <template v-if="props.readonly" #tableTop>
      <slot name="searchTableTotal" :total="propsRes.crmPagination?.itemCount || 0"></slot>
    </template>
    <template #actionLeft>
      <div class="flex items-center gap-[12px]">
        <n-button
          v-if="!props.readonly && !props.hideCreate"
          v-permission="['CLUE_MANAGEMENT:ADD']"
          type="primary"
          @click="handleAdd"
        >
          {{ t('clueManagement.newClue') }}
        </n-button>
        <CrmImportButton
          v-if="!props.readonly && !props.hideCreate && hasAnyPermission(['CLUE_MANAGEMENT:IMPORT'])"
          :api-type="FormDesignKeyEnum.CLUE"
          :title="t('module.clueManagement')"
          @import-success="() => searchData()"
        />
        <n-button
          v-if="
            !props.detailTabResourceId &&
            hasAnyPermission(['CLUE_MANAGEMENT:EXPORT']) &&
            activeTab !== CustomerSearchTypeEnum.CUSTOMER_COLLABORATION
          "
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
        v-if="!props.hiddenAdvanceFilter"
        ref="tableAdvanceFilterRef"
        v-model:keyword="keyword"
        :search-placeholder="t('common.searchByNamePhone')"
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
        :type="FormDesignKeyEnum.CLUE"
        :custom-fields-config-list="customFieldsFilterConfig"
        :filter-config-list="filterConfigList"
        :advanced-original-form="advancedOriginalForm"
        :route-name="ClueRouteEnum.CLUE_MANAGEMENT_CLUE"
        @refresh-table-data="searchData"
        @generated-chart="handleGeneratedChart"
      />
    </template>
  </CrmTable>

  <TransferModal
    v-model:show="showTransferModal"
    :source-ids="checkedRowKeys"
    :save-api="batchTransferClue"
    :show-approval-tip="batchTransferApprovalTip"
    @load-list="handleRefresh"
  />
  <ClueOverviewDrawer
    v-if="isInitOverviewDrawer"
    v-model:show="showOverviewDrawer"
    :detail="activeClue"
    @approval-success="() => initApprovalPermission(true)"
    @refresh="handleRefresh"
    @open-customer-drawer="handleOpenCustomerDetail"
    @saved="() => searchData(undefined, activeClue?.id)"
    @remove="removeItemFromList(activeClue?.id || '')"
  />
  <CrmFormCreateDrawer
    v-if="isInitFormCreateDrawer"
    v-model:visible="formCreateDrawerVisible"
    :form-key="formKey"
    :source-id="activeClueId"
    :need-init-detail="needInitDetail"
    :initial-source-name="activeRowName"
    :other-save-params="otherFollowRecordSaveParams"
    :link-form-info="linkFormFieldMap"
    :link-form-key="FormDesignKeyEnum.CLUE"
    :link-scenario="formKey === FormDesignKeyEnum.FOLLOW_RECORD_CLUE ? FormLinkScenarioEnum.CLUE_TO_RECORD : undefined"
    @saved="handleFormCreateSaved"
    @review="handleFormReview"
  />
  <CrmTableExportModal
    v-model:show="showExportModal"
    :params="exportParams"
    :export-columns="exportColumns"
    :is-export-all="isExportAll"
    type="clue"
    @create-success="handleExportCreateSuccess"
  />
  <convertToCustomerDrawer
    v-if="isInitConvertDrawer"
    v-model:show="showConvertToCustomerDrawer"
    :clue-ids="checkedRowKeys"
    :show-approval-tip="linkCustomerApprovalTip"
    @finish="handleRefresh"
  />
  <CrmMoveModal
    v-model:show="showMoveModal"
    :reason-key="ReasonTypeEnum.CLUE_POOL_RS"
    :source-id="moveIds"
    :name="activeRowName"
    type="warning"
    :show-approval-tip="Array.isArray(moveIds) ? batchMoveToPoolApprovalTip : ''"
    @refresh="handleMoveToPoolRefresh"
  />
  <customerOverviewDrawer
    v-if="isInitCustomerDrawer"
    v-model:show="showCustomerDrawer"
    :source-id="customerId"
    readonly
  />
  <convertClueModal
    v-model:show="showConvertClueModal"
    :clue-id="activeClueId"
    @success="removeItemFromList(activeClueId)"
  />

  <CrmBatchEditModal
    v-model:visible="showEditModal"
    v-model:field-list="editFieldList"
    :ids="checkedRowKeys"
    :form-key="FormDesignKeyEnum.CLUE"
    :show-approval-tip="batchEditApprovalTip"
    @refresh="handleRefresh"
  />
</template>

<script setup lang="ts">
  import { ref } from 'vue';
  import { useRoute } from 'vue-router';
  import { DataTableRowKey, NButton, useMessage } from 'naive-ui';

  import { CustomerSearchTypeEnum } from '@lib/shared/enums/customerEnum';
  import { FieldTypeEnum, FormDesignKeyEnum, FormLinkScenarioEnum } from '@lib/shared/enums/formDesignEnum';
  import { ReasonTypeEnum } from '@lib/shared/enums/moduleEnum';
  import { ProcessStatusEnum } from '@lib/shared/enums/process';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import useLocale from '@lib/shared/locale/useLocale';
  import { characterLimit } from '@lib/shared/method';
  import type { ClueListItem } from '@lib/shared/models/clue';
  import { ExportTableColumnItem } from '@lib/shared/models/common';
  import type { TransferParams } from '@lib/shared/models/customer/index';
  import { FormDetailTabQuery } from '@lib/shared/models/system/module';

  import CrmAdvanceFilter from '@/components/pure/crm-advance-filter/index.vue';
  import { FilterForm, FilterFormItem, FilterResult } from '@/components/pure/crm-advance-filter/type';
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
  import CrmMoveModal from '@/components/business/crm-move-modal/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import CrmTableExportModal from '@/components/business/crm-table-export-modal/index.vue';
  import TransferModal from '@/components/business/crm-transfer-modal/index.vue';
  import TransferForm from '@/components/business/crm-transfer-modal/transferForm.vue';
  import CrmViewSelect from '@/components/business/crm-view-select/index.vue';
  import convertClueModal from './convertClueModal.vue';

  import { batchDeleteClue, batchTransferClue, deleteClue, getClueStatistic } from '@/api/modules';
  import { getLeadHomeConditions } from '@/config/clue';
  import { getModuleFilterConfigList } from '@/config/messageFilterConfig';
  import { defaultTransferForm } from '@/config/opportunity';
  import { processStatusOptions } from '@/config/process';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import useFormCreateTable from '@/hooks/useFormCreateTable';
  import useModal from '@/hooks/useModal';
  import { useRelatedTableChanges } from '@/hooks/useRelatedDataRefresh';
  import useTableAggregate from '@/hooks/useTableAggregate';
  import useUpdateReviewChange from '@/hooks/useUpdateReviewChange';
  import useViewChartParams, { STORAGE_VIEW_CHART_KEY, ViewChartResult } from '@/hooks/useViewChartParams';
  import { useUserStore } from '@/store';
  import { getExportColumns } from '@/utils/export';
  import { hasAnyPermission } from '@/utils/permission';

  import { ClueRouteEnum } from '@/enums/routeEnum';

  const useStore = useUserStore();

  const convertToCustomerDrawer = defineAsyncComponent(() => import('./convertToCustomerDrawer.vue'));
  const ClueOverviewDrawer = defineAsyncComponent(() => import('./clueOverviewDrawer.vue'));
  const customerOverviewDrawer = defineAsyncComponent(
    () => import('@/views/customer/components/customerOverviewDrawer.vue')
  );

  const Message = useMessage();
  const { openModal } = useModal();
  const { t } = useI18n();
  const route = useRoute();
  const { currentLocale } = useLocale(Message.loading);
  const { getUpdateReviewExtraParams } = useUpdateReviewChange();

  const props = defineProps<{
    tableFormKey: FormDesignKeyEnum.CLUE | FormDesignKeyEnum.SEARCH_ADVANCED_CLUE;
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
  }>();

  const leadCardRef = ref<HTMLElement | null>(null);

  const activeTab = ref();

  const checkedRowKeys = ref<DataTableRowKey[]>([]);
  const keyword = ref('');
  const activeClueId = ref('');
  const needInitDetail = ref(false);
  const activeClue = ref<Partial<ClueListItem>>();
  const formKey = ref(FormDesignKeyEnum.CLUE);
  const isInitFormCreateDrawer = ref(false);
  const formCreateDrawerVisible = ref(false);

  const tableRefreshId = ref(0);
  const tableRemoveRefreshId = ref('');
  const transferFormRef = ref<InstanceType<typeof TransferForm>>();
  const transferLoading = ref(false);
  const transferForm = ref<TransferParams>({
    ...defaultTransferForm,
  });

  const clueDataActionMap = computed<Record<string, ActionsItem>>(() => ({
    edit: {
      label: t('common.edit'),
      key: 'edit',
      permission: ['CLUE_MANAGEMENT:UPDATE'],
    },
    followUp: {
      label: t('opportunity.followUp'),
      key: 'followUp',
      permission: ['FOLLOW_RECORD:ADD'],
    },
    convert: {
      label: t('clue.convert'),
      key: 'convert',
      permission: ['CLUE_MANAGEMENT:UPDATE'],
    },
    moveIntoCluePool: {
      label: t('clue.moveIntoCluePool'),
      key: 'moveIntoCluePool',
      permission: ['CLUE_MANAGEMENT:RECYCLE'],
    },
    transfer: {
      label: t('common.transfer'),
      key: 'transfer',
      permission: ['CLUE_MANAGEMENT:TRANSFER'],
      popConfirmProps: {
        loading: transferLoading.value,
        title: t('common.transfer'),
        positiveText: t('common.confirm'),
        iconType: 'primary',
      },
      popSlotContent: 'transferPopContent',
    },
    delete: {
      label: t('common.delete'),
      key: 'delete',
      permission: ['CLUE_MANAGEMENT:DELETE'],
    },
  }));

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
  } = useApprovalOperation<ClueListItem>({
    formType: FormDesignKeyEnum.CLUE,
    dataActionMap: () => clueDataActionMap.value,
    approvalStatusIndependentActionKeys: ['followUp'],
    specialActionFilter: (row, actionKeys) => {
      if (
        activeTab.value === CustomerSearchTypeEnum.CLUE_TRANSITION ||
        (row.transitionType && ['CUSTOMER', 'OPPORTUNITY'].includes(row.transitionType))
      ) {
        return [];
      }
      return actionKeys;
    },
  });
  const batchEditApprovalTip = computed(() =>
    getApprovalActionTip(['CLUE_MANAGEMENT:UPDATE'], 'common.batchEditApprovalTip')
  );
  const batchDeleteApprovalTip = computed(() =>
    getApprovalActionTip(['CLUE_MANAGEMENT:DELETE'], 'common.batchDeleteApprovalTip')
  );
  const batchTransferApprovalTip = computed(() =>
    getApprovalActionTip(['CLUE_MANAGEMENT:TRANSFER'], 'common.batchTransferApprovalTip')
  );
  const batchMoveToPoolApprovalTip = computed(() =>
    getApprovalActionTip(['CLUE_MANAGEMENT:RECYCLE'], 'common.batchMoveToPoolApprovalTip')
  );
  const linkCustomerApprovalTip = computed(() =>
    getApprovalActionTip(['CLUE_MANAGEMENT:UPDATE'], 'common.batchEditApprovalTip')
  );

  const { reviewByFormResult, reviewByResourceId, revokeByResourceId, batchReviewByResourceIds } =
    useApprovalResourceAction({
      formKey: FormDesignKeyEnum.CLUE,
      onBatchReviewSuccess: () => {
        tableRefreshId.value += 1;
      },
    });

  const actionConfig = computed<BatchActionConfig>(() => {
    return {
      baseAction: [
        {
          label: t('common.exportChecked'),
          key: 'exportChecked',
          permission: ['CLUE_MANAGEMENT:EXPORT'],
        },
        ...(activeTab.value !== CustomerSearchTypeEnum.CLUE_TRANSITION
          ? [
              {
                label: t('common.batchTransfer'),
                key: 'batchTransfer',
                permission: ['CLUE_MANAGEMENT:TRANSFER'],
              },
              {
                label: t('clue.moveIntoCluePool'),
                key: 'moveIntoCluePool',
                permission: ['CLUE_MANAGEMENT:RECYCLE'],
              },
              {
                label: t('clue.linkAccount'),
                key: 'linkAccount',
                permission: ['CLUE_MANAGEMENT:UPDATE'],
              },
              {
                label: t('common.batchEdit'),
                key: 'batchEdit',
                permission: ['CLUE_MANAGEMENT:UPDATE'],
              },
              ...getBatchReviewActions(batchReviewByResourceIds),
              {
                label: t('common.batchDelete'),
                key: 'batchDelete',
                permission: ['CLUE_MANAGEMENT:DELETE'],
              },
            ]
          : []),
      ],
    };
  });

  // 概览
  const isInitOverviewDrawer = ref(false);
  const showOverviewDrawer = ref(false);

  const handleAdvanceFilter = ref<null | ((...args: any[]) => void)>(null);
  const handleSearchData = ref<null | ((...args: any[]) => void)>(null);
  defineExpose({
    handleAdvanceFilter,
    handleSearchData,
  });

  const showExportModal = ref<boolean>(false);
  const activeRowName = ref('');
  // 移入线索池
  const showMoveModal = ref(false);
  const moveIds = ref<(string | number) | (string | number)[]>('');
  function handleMoveToLeadPool(row?: ClueListItem) {
    activeRowName.value = row?.name ?? '';
    moveIds.value = row?.id ? row.id : checkedRowKeys.value;
    showMoveModal.value = true;
  }

  function handleRefresh() {
    checkedRowKeys.value = [];
    if (typeof moveIds.value === 'string' || typeof moveIds.value === 'number') {
      tableRemoveRefreshId.value = moveIds.value.toString();
    } else {
      tableRefreshId.value += 1;
    }
  }

  async function handleMoveToPoolRefresh() {
    await initApprovalPermission();
    handleRefresh();
  }

  // 批量删除
  function handleBatchDelete() {
    moveIds.value = [];
    openModal({
      type: 'error',
      size: 'medium',
      title: t('clue.batchDeleteTitleTip', { number: checkedRowKeys.value.length }),
      content: renderApprovalConfirmContent(t('clue.batchDeleteContentTip'), batchDeleteApprovalTip.value),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await batchDeleteClue(checkedRowKeys.value as string[]);
          if (!deleteExecute.value) {
            await initApprovalPermission(true);
          }
          handleRefresh();
          Message.success(t('common.deleteSuccess'));
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }
  const isInitConvertDrawer = ref(false);
  const showConvertToCustomerDrawer = ref(false);

  const otherFollowRecordSaveParams = ref({
    type: 'CLUE',
    clueId: '',
    id: '',
  });

  // 关联客户
  function handleLinkAccount() {
    moveIds.value = [];
    isInitConvertDrawer.value = true;
    needInitDetail.value = false;
    showConvertToCustomerDrawer.value = true;
  }

  const showEditModal = ref(false);
  const { initFormConfig: initEditFormConfig, fieldList: editFieldList } = useFormCreateApi({
    formKey: ref(FormDesignKeyEnum.CLUE),
  });
  function handleBatchEdit() {
    moveIds.value = [];
    initEditFormConfig();
    showEditModal.value = true;
  }

  // 批量转移
  const showTransferModal = ref<boolean>(false);
  const isExportAll = ref(false);

  function handleBatchAction(item: ActionsItem) {
    switch (item.key) {
      case 'batchTransfer':
        moveIds.value = [];
        showTransferModal.value = true;
        break;
      case 'moveIntoCluePool':
        handleMoveToLeadPool();
        break;
      case 'linkAccount':
        handleLinkAccount();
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

  function handleExportAllClick() {
    isExportAll.value = true;
    showExportModal.value = true;
  }

  function handleExportCreateSuccess() {
    checkedRowKeys.value = [];
  }

  // 删除
  function handleDelete(row: ClueListItem) {
    openModal({
      type: 'error',
      title: t('common.deleteConfirmTitle', { name: characterLimit(row.name) }),
      content: t('clue.batchDeleteContentTip'),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await deleteClue(row.id);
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
    transferForm.value = { ...defaultTransferForm };
  }

  function handleTransferPopUpdate(key: string, show: boolean) {
    if (key === 'transfer' && show) {
      resetTransferForm();
    }
  }

  function handleTransfer(row: ClueListItem, done?: () => void) {
    transferFormRef.value?.formRef?.validate(async (error) => {
      if (!error) {
        try {
          const extraParams = await getUpdateReviewExtraParams(Boolean(row.approved && updateExecute.value));
          if (extraParams === false) {
            return;
          }

          transferLoading.value = true;
          await batchTransferClue({
            ...transferForm.value,
            ids: [row.id],
            ...extraParams,
          });
          done?.();
          Message.success(t('common.transferSuccess'));
          resetTransferForm();
          tableRefreshId.value += 1;
        } catch (e) {
          // eslint-disable-next-line no-console
          console.log(e);
        } finally {
          transferLoading.value = false;
        }
      }
    });
  }

  // 新增
  function handleAdd() {
    isInitFormCreateDrawer.value = true;
    formKey.value = FormDesignKeyEnum.CLUE;
    activeClueId.value = '';
    activeRowName.value = '';
    needInitDetail.value = false;
    otherFollowRecordSaveParams.value = {
      type: 'CLUE',
      clueId: '',
      id: '',
    };
    formCreateDrawerVisible.value = true;
  }

  // 转换
  const showConvertClueModal = ref(false);
  function handleConvert() {
    showConvertClueModal.value = true;
  }

  const {
    fieldList: clueFormFields,
    linkFormFieldMap,
    initFormConfig,
    initFormDetail,
  } = useFormCreateApi({
    formKey: computed(() => FormDesignKeyEnum.CLUE),
    sourceId: activeClueId,
    needInitDetail: computed(() => true),
  });

  async function handleActionSelect(row: ClueListItem, actionKey: string, done?: () => void) {
    activeClueId.value = row.id;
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
        isInitFormCreateDrawer.value = true;
        otherFollowRecordSaveParams.value.id = row.id;
        needInitDetail.value = true;
        formKey.value = FormDesignKeyEnum.CLUE;
        formCreateDrawerVisible.value = true;
        break;
      case 'followUp':
        if (clueFormFields.value.length === 0) {
          await initFormConfig();
        }
        await initFormDetail(false, true);
        isInitFormCreateDrawer.value = true;
        formKey.value = FormDesignKeyEnum.FOLLOW_RECORD_CLUE;
        otherFollowRecordSaveParams.value.clueId = row.id;
        activeRowName.value = row.name;
        needInitDetail.value = false;
        formCreateDrawerVisible.value = true;
        break;
      case 'pop-transfer':
        handleTransfer(row, done);
        break;
      case 'convert':
        handleConvert();
        break;
      case 'moveIntoCluePool':
        handleMoveToLeadPool(row);
        break;
      case 'delete':
        handleDelete(row);
        break;
      default:
        break;
    }
  }

  await initApprovalPermission(true);

  const { useTableRes, customFieldsFilterConfig, fieldList } = await useFormCreateTable({
    formKey: props.tableFormKey,
    tableKey: props.tableKey,
    detailTabResourceId: props.detailTabResourceId,
    detailTabPageFormId: props.detailTabPageFormId,
    detailTabQuery: props.detailTabQuery,
    hideOperationColumn: props.hideOperationColumn,
    containerClass: '.crm-clue-table',
    operationColumn: props.readonly
      ? undefined
      : {
          key: 'operation',
          width: currentLocale.value === 'en-US' ? 250 : 200,
          fixed: 'right',
          render: (row: ClueListItem) => {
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
      name: (row: ClueListItem) => {
        if (props.isLimitShowDetail && row.hasPermission === false) {
          return h(CrmNameTooltip, { text: row.name });
        }

        return hasApprovalScopedPermission(row, ['CLUE_MANAGEMENT:READ'])
          ? h(
              CrmTableButton,
              {
                onClick: () => {
                  moveIds.value = [];
                  activeClue.value = row;
                  isInitOverviewDrawer.value = true;
                  showOverviewDrawer.value = true;
                },
              },
              { default: () => row.name, trigger: () => row.name }
            )
          : h(CrmNameTooltip, { text: row.name });
      },
      approvalStatus: (row: ClueListItem) =>
        h(CrmApprovalPopover, {
          status: row.approvalStatus ?? ProcessStatusEnum.NONE,
          formKey: FormDesignKeyEnum.CLUE,
          sourceId: row.id,
          showMore: hasApprovalScopedPermission(row, ['CLUE_MANAGEMENT:READ']),
          disabled: row.approvalStatus !== ProcessStatusEnum.UNAPPROVED,
          onMore: () => {
            activeClue.value = row;
            isInitOverviewDrawer.value = true;
            showOverviewDrawer.value = true;
          },
        }),
    },
    permission: [
      'CLUE_MANAGEMENT:RECYCLE',
      'CLUE_MANAGEMENT:DELETE',
      'CLUE_MANAGEMENT:UPDATE',
      'CLUE_MANAGEMENT:TRANSFER',
    ],
    hiddenTotal: ref(!!props.hiddenTotal),
    readonly: props.readonly,
    enableApproval,
    showApprovalStatus,
  });
  const { propsRes, propsEvent, tableQueryParams, loadList, setLoadListParams, setAdvanceFilter, listConditions } =
    useTableRes;
  useAiListContext(
    'clue',
    () => !props.detailTabResourceId && props.tableFormKey === FormDesignKeyEnum.CLUE,
    checkedRowKeys,
    useTableRes,
    {
      ready: approvalPermissionReady,
      canRead: (row) => hasApprovalScopedPermission(row, ['CLUE_MANAGEMENT:READ']),
    }
  );

  const canAggregate = computed(() => props.tableFormKey === FormDesignKeyEnum.CLUE && !props.detailTabResourceId);
  const { aggregateValues, getStatistic, setAggregateFields } = useTableAggregate('', async (aggregateFields) => {
    if (!canAggregate.value || !tableQueryParams.value.current) return undefined;
    return getClueStatistic({ ...listConditions.value, aggregateFields });
  });

  watch(tableQueryParams, ({ current }) => {
    if (current === 1) getStatistic();
  });

  const exportParams = computed(() => {
    return {
      ...tableQueryParams.value,
      ids: checkedRowKeys.value,
    };
  });

  const filterConfigList = computed<FilterFormItem[]>(() =>
    getModuleFilterConfigList('clue', {
      approvalStatusOptions: showApprovalStatus.value ? processStatusOptions : undefined,
    })
  );

  const exportColumns = computed<ExportTableColumnItem[]>(() =>
    getExportColumns(propsRes.value.columns, customFieldsFilterConfig.value as FilterFormItem[], fieldList.value, true)
  );

  const crmTableRef = ref<InstanceType<typeof CrmTable>>();
  const isAdvancedSearchMode = ref(false);
  const advancedOriginalForm = ref<FilterForm | undefined>();
  function handleAdvSearch(filter: FilterResult, isAdvancedMode: boolean, form?: FilterForm) {
    advancedOriginalForm.value = form;
    keyword.value = '';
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

  async function handleTableRefresh() {
    searchData();
    await initApprovalPermission(true);
  }

  handleSearchData.value = searchData;

  const showCustomerDrawer = ref(false);
  const customerId = ref('');
  const isInitCustomerDrawer = ref(false);

  function handleOpenCustomerDetail(params: { customerId: string; inCustomerPool: boolean; poolId: string }) {
    customerId.value = params.customerId;
    isInitCustomerDrawer.value = true;
    showCustomerDrawer.value = true;
  }

  const homeDetailKey = computed(() => route.query.key as string);
  const isInitQuery = ref(true);
  function setHomePageParams() {
    if (route.query.dim && homeDetailKey.value && isInitQuery.value) {
      const conditionParams = getLeadHomeConditions(route.query.dim as string, homeDetailKey.value);
      setAdvanceFilter(conditionParams);
      activeTab.value = route.query.type === 'SELF' ? route.query.type : useStore.getScopedValue;
      tableAdvanceFilterRef.value?.setAdvancedFilter(conditionParams, true);
    }
    isInitQuery.value = false;
  }

  function handleGeneratedChart(res: FilterResult, form: FilterForm) {
    advancedOriginalForm.value = form;
    setAdvanceFilter(res);
    tableAdvanceFilterRef.value?.setAdvancedFilter(res, true);
    searchData();
  }

  const { initTableViewChartParams, getChartViewId } = useViewChartParams();

  function getViewId() {
    if (route.query.dim && homeDetailKey.value && isInitQuery.value) {
      return route.query.type === 'SELF' ? route.query.type : useStore.getScopedValue;
    }
    return getChartViewId() ?? activeTab.value;
  }

  function viewChartCallBack(params: ViewChartResult) {
    const { viewId, formModel, filterResult } = params;
    tableAdvanceFilterRef.value?.initFormModal(formModel, true);
    setAdvanceFilter(filterResult);
    activeTab.value = viewId;
  }

  function handleFormCreateSaved(res: any) {
    if (needInitDetail.value || formKey.value === FormDesignKeyEnum.FOLLOW_RECORD_CLUE) {
      searchData(undefined, res.id);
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

  watch(
    () => tableRemoveRefreshId.value,
    (val) => {
      if (val) {
        removeItemFromList(val);
      }
    }
  );

  watch(
    () => activeTab.value,
    (val) => {
      if (val) {
        checkedRowKeys.value = [];
        setLoadListParams({
          keyword: keyword.value,
          viewId: getViewId(),
        });
        setHomePageParams();
        initTableViewChartParams(viewChartCallBack);
        crmTableRef.value?.setColumnSort(val);
      }
    }
  );

  watch(
    () => tableRefreshId.value,
    () => {
      checkedRowKeys.value = [];
      searchData();
    }
  );

  onMounted(() => {
    emit('init', {
      filterConfigList: filterConfigList.value,
      customFieldsFilterConfig: customFieldsFilterConfig.value as FilterFormItem[],
    });
    if (route.query.id) {
      activeClue.value = {
        transitionType: route.query.transitionType as 'CUSTOMER' | 'OPPORTUNITY',
        id: route.query.id as string,
        name: route.query.name as string,
      };
      isInitOverviewDrawer.value = true;
      showOverviewDrawer.value = true;
    }
    if (props.detailTabResourceId) {
      searchData();
    }
  });

  onBeforeUnmount(() => {
    sessionStorage.removeItem('homeData');
    sessionStorage.removeItem(STORAGE_VIEW_CHART_KEY);
  });
  useRelatedTableChanges(props, [() => tableRefreshId.value, () => tableRemoveRefreshId.value]);
</script>

<style lang="less" scoped>
  :deep(.n-tabs-scroll-padding) {
    width: 16px !important;
  }
</style>
