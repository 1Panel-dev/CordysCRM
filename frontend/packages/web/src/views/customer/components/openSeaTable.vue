<template>
  <CrmTable
    ref="crmTableRef"
    v-model:checked-row-keys="checkedRowKeys"
    v-bind="propsRes"
    :aggregate-fields="visibleAggregateFields"
    :aggregate-values="canAggregate ? aggregateValues : undefined"
    :class="`crm-open-sea-table-${props.formKey}`"
    :not-show-table-filter="isAdvancedSearchMode"
    :action-config="props.readonly ? undefined : actionConfig"
    :columns="filterColumns"
    @aggregate-fields-change="setAggregateFields"
    @page-change="propsEvent.pageChange"
    @page-size-change="propsEvent.pageSizeChange"
    @sorter-change="handleSorterChange"
    @filter-change="propsEvent.filterChange"
    @batch-action="handleBatchAction"
    @refresh="searchData"
  >
    <template v-if="props.readonly" #tableTop>
      <slot name="searchTableTotal" :total="propsRes.crmPagination?.itemCount || 0"></slot>
    </template>
    <template #actionLeft>
      <div v-if="!props.hiddenPoolSelect" class="flex items-center gap-[12px]">
        <n-select
          v-model:value="openSea"
          :disabled="propsRes.loading"
          :options="openSeaOptions"
          :render-option="renderOption"
          :show-checkmark="false"
          value-field="id"
          label-field="name"
          class="w-[200px]"
          @update-value="handlePoolChange"
        />
        <CrmImportButton
          v-if="hasAnyPermission(['CUSTOMER_MANAGEMENT_POOL:IMPORT']) && !props.readonly"
          :api-type="FormDesignKeyEnum.CUSTOMER_OPEN_SEA"
          :title="t('module.openSea')"
          :pool-id="openSea"
          :readonly="!openSea"
          :disabled-tooltip="!openSea ? t('common.emptyPoolImportTip', { name: t('module.openSea') }) : ''"
          @import-success="() => searchData()"
        />
        <n-button
          v-if="hasAnyPermission(['CUSTOMER_MANAGEMENT_POOL:EXPORT']) && !props.readonly"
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
        :custom-fields-config-list="customFieldsFilterConfig"
        :filter-config-list="filterConfigList"
        @adv-search="handleAdvSearch"
        @keyword-search="searchData"
      />
    </template>
    <template #view>
      <CrmViewSelect
        v-if="!props.hiddenAdvanceFilter"
        v-model:active-tab="activeTab"
        :type="FormDesignKeyEnum.CUSTOMER_OPEN_SEA"
        :custom-fields-config-list="customFieldsFilterConfig"
        :filter-config-list="filterConfigList"
        :advanced-original-form="advancedOriginalForm"
        :pool-id="openSea"
        :route-name="CustomerRouteEnum.CUSTOMER_OPEN_SEA"
        @refresh-table-data="searchData"
        @generated-chart="handleGeneratedChart"
      />
    </template>
  </CrmTable>
  <addOrEditPoolDrawer
    v-model:visible="drawerVisible"
    :type="ModuleConfigEnum.CUSTOMER_MANAGEMENT"
    :row="openSeaRow"
    quick
    @refresh="init"
    @saved="searchData(undefined, undefined, openSeaRow?.id)"
  />
  <openSeaOverviewDrawer
    v-if="activeRow"
    v-model:show="showOverviewDrawer"
    :source-id="activeRow.id"
    :pool-id="openSea"
    :hidden-columns="hiddenColumns"
    :refreshDetailKey="refreshDetailKey"
    @change="searchData(undefined, undefined, activeRow.id)"
    @delete="handleOverviewDelete"
    @freeze="openFreezeModal($event, 'freeze')"
    @unfreeze="openFreezeModal($event, 'unfreeze')"
  />
  <TransferModal
    v-model:show="showDistributeModal"
    :source-ids="checkedRowKeys"
    :title="t('common.batchDistribute')"
    :positive-text="t('common.distribute')"
    @confirm="handleBatchAssign"
  />
  <CrmTableExportModal
    v-model:show="showExportModal"
    :params="exportParams"
    :export-columns="exportColumns"
    :is-export-all="isExportAll"
    type="openSea"
    @create-success="handleExportCreateSuccess"
  />
  <CrmBatchEditModal
    v-model:visible="showEditModal"
    v-model:field-list="editFieldList"
    :ids="checkedRowKeys"
    :form-key="FormDesignKeyEnum.CUSTOMER_OPEN_SEA"
    :show-approval-tip="batchEditApprovalTip"
    @refresh="handleRefresh"
  />
  <CrmFreezeModal
    v-if="activeRow && openSea"
    v-model:show="freezeModalShow"
    :type="freezeType"
    :resource-name="activeRow.name"
    :resource-id="activeRow.id"
    :pool-id="openSea"
    resource-type="customer"
    @success="handleItemRefresh"
  />
</template>

<script setup lang="ts">
  import { VNodeChild } from 'vue';
  import { useRoute } from 'vue-router';
  import { DataTableRowKey, NButton, NSelect, NTooltip, useMessage } from 'naive-ui';

  import { FieldTypeEnum, FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { ModuleConfigEnum } from '@lib/shared/enums/moduleEnum';
  import { ProcessStatusEnum } from '@lib/shared/enums/process';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import useLocale from '@lib/shared/locale/useLocale';
  import { characterLimit } from '@lib/shared/method';
  import { ExportTableColumnItem, type SortParams, TableQueryParams } from '@lib/shared/models/common';
  import { CluePoolItem } from '@lib/shared/models/system/module';

  import CrmAdvanceFilter from '@/components/pure/crm-advance-filter/index.vue';
  import { FilterForm, FilterFormItem, FilterResult } from '@/components/pure/crm-advance-filter/type';
  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import { ActionsItem } from '@/components/pure/crm-more-action/type';
  import CrmNameTooltip from '@/components/pure/crm-name-tooltip/index.vue';
  import CrmTable from '@/components/pure/crm-table/index.vue';
  import { BatchActionConfig } from '@/components/pure/crm-table/type';
  import CrmTableButton from '@/components/pure/crm-table-button/index.vue';
  import CrmApprovalPopover from '@/components/business/crm-approval/components/crm-approval-popover.vue';
  import renderApprovalConfirmContent from '@/components/business/crm-approval/utils/renderApprovalConfirmContent';
  import CrmBatchEditModal from '@/components/business/crm-batch-edit-modal/index.vue';
  import CrmFreezeTag from '@/components/business/crm-freeze-modal/freezeTag.vue';
  import CrmFreezeModal from '@/components/business/crm-freeze-modal/index.vue';
  import CrmImportButton from '@/components/business/crm-import-button/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import CrmTableExportModal from '@/components/business/crm-table-export-modal/index.vue';
  import TransferModal from '@/components/business/crm-transfer-modal/index.vue';
  import TransferForm from '@/components/business/crm-transfer-modal/transferForm.vue';
  import CrmViewSelect from '@/components/business/crm-view-select/index.vue';
  import openSeaOverviewDrawer from './openSeaOverviewDrawer.vue';
  import addOrEditPoolDrawer from '@/views/system/module/components/addOrEditPoolDrawer.vue';

  import {
    assignOpenSeaCustomer,
    batchAssignOpenSeaCustomer,
    batchDeleteOpenSeaCustomer,
    batchPickOpenSeaCustomer,
    deleteOpenSeaCustomer,
    getOpenSeaCustomerStatistic,
    getOpenSeaOptions,
    pickOpenSeaCustomer,
  } from '@/api/modules';
  import { getModuleFilterConfigList } from '@/config/messageFilterConfig';
  import { processStatusOptions } from '@/config/process';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import useFormCreateTable from '@/hooks/useFormCreateTable';
  import useModal from '@/hooks/useModal';
  import useOpenNewPage from '@/hooks/useOpenNewPage';
  import useTableAggregate from '@/hooks/useTableAggregate';
  import useViewChartParams, { STORAGE_VIEW_CHART_KEY, ViewChartResult } from '@/hooks/useViewChartParams';
  import { getExportColumns } from '@/utils/export';
  import { hasAnyPermission } from '@/utils/permission';

  import { CustomerRouteEnum } from '@/enums/routeEnum';

  import { SelectOption } from 'naive-ui/es/select/src/interface';

  const props = defineProps<{
    formKey: FormDesignKeyEnum.CUSTOMER_OPEN_SEA | FormDesignKeyEnum.SEARCH_ADVANCED_PUBLIC;
    hiddenAdvanceFilter?: boolean;
    hiddenPoolSelect?: boolean;
    readonly?: boolean;
    isLimitShowDetail?: boolean; // 是否根据权限限查看详情
    hiddenTotal?: boolean;
  }>();

  const emit = defineEmits<{
    (e: 'init', val: { filterConfigList: FilterFormItem[]; customFieldsFilterConfig: FilterFormItem[] }): void;
  }>();

  const { t } = useI18n();
  const { openModal } = useModal();
  const Message = useMessage();
  const route = useRoute();
  const { currentLocale } = useLocale(Message.loading);
  const { openNewPage } = useOpenNewPage();

  const openSea = ref<string | number>('');
  const openSeaOptions = ref<CluePoolItem[]>([]);
  const keyword = ref('');
  const drawerVisible = ref(false);
  const openSeaRow = ref<any>({});
  const checkedRowKeys = ref<DataTableRowKey[]>([]);
  const showOverviewDrawer = ref(false);
  const batchTableQueryParams = ref<TableQueryParams>({});
  const activeTab = ref();
  const handleAdvanceFilter = ref<null | ((...args: any[]) => void)>(null);
  const handleSearchData = ref<null | ((...args: any[]) => void)>(null);

  function renderOption({ node, option }: { node: VNode; option: SelectOption }): VNodeChild {
    if (option.editable) {
      (node.children as Array<VNode>)?.push(
        h(CrmIcon, {
          type: 'iconicon_set_up',
          class: 'openSea-setting-icon',
          onClick: (e: Event) => {
            e.stopPropagation();
            openSeaRow.value = { ...option };
            drawerVisible.value = true;
          },
        })
      );
    }
    return h(NTooltip, null, {
      trigger: () => node,
      default: () => option.name,
    });
  }

  const tableRefreshId = ref(0);
  const tableRemoveRefreshSignal = ref({ id: '', key: 0, reload: false });

  const openSeaDeleteRolePermissions = ['CUSTOMER_MANAGEMENT_POOL:DELETE'];
  const customerApprovalDeletePermissions = ['CUSTOMER_MANAGEMENT:DELETE'];
  const customerApprovalReadPermissions = ['CUSTOMER_MANAGEMENT:READ'];

  const {
    initApprovalPermission,
    resolveRowActions,
    getBatchReviewActions,
    enableApproval,
    showApprovalStatus,
    deleteExecute,
    hasApprovalScopedPermission,
    getApprovalActionTip,
  } = useApprovalOperation<Record<string, any>>({
    formType: FormDesignKeyEnum.CUSTOMER_OPEN_SEA,
    poolId: computed(() => (props.hiddenPoolSelect ? undefined : openSea.value)),
    dataActionMap: {
      delete: {
        label: t('common.delete'),
        key: 'delete',
        permission: customerApprovalDeletePermissions,
      },
    },
    ignoreRolePermissionCheck: true,
  });

  const batchEditApprovalTip = computed(() =>
    hasAnyPermission(['CUSTOMER_MANAGEMENT_POOL:UPDATE'])
      ? getApprovalActionTip(['CUSTOMER_MANAGEMENT:UPDATE'], 'common.batchEditApprovalTip')
      : ''
  );
  const batchDeleteApprovalTip = computed(() =>
    hasAnyPermission(openSeaDeleteRolePermissions)
      ? getApprovalActionTip(customerApprovalDeletePermissions, 'common.batchDeleteApprovalTip')
      : ''
  );

  const { reviewByResourceId, revokeByResourceId, batchReviewByResourceIds } = useApprovalResourceAction({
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
        permission: ['CUSTOMER_MANAGEMENT_POOL:EXPORT'],
      },
      {
        label: t('common.batchClaim'),
        key: 'batchClaim',
        permission: ['CUSTOMER_MANAGEMENT_POOL:PICK'],
      },
      {
        label: t('common.batchDistribute'),
        key: 'batchDistribute',
        permission: ['CUSTOMER_MANAGEMENT_POOL:ASSIGN'],
      },
      {
        label: t('common.batchEdit'),
        key: 'batchEdit',
        permission: ['CUSTOMER_MANAGEMENT_POOL:UPDATE'],
      },
      ...getBatchReviewActions(batchReviewByResourceIds),
      {
        label: t('common.batchDelete'),
        key: 'batchDelete',
        permission: ['CUSTOMER_MANAGEMENT_POOL:DELETE'],
      },
    ],
  }));

  function hasOpenSeaApprovalPermission(
    row: Record<string, any>,
    rolePermissions: string[],
    approvalPermissions: string[]
  ) {
    return hasAnyPermission(rolePermissions) && hasApprovalScopedPermission(row, approvalPermissions);
  }

  function splitOperationActions(actions: ActionsItem[]) {
    const realVisibleNumber = 2;

    if (actions.length <= realVisibleNumber) {
      return {
        groupList: actions,
        moreList: [] as ActionsItem[],
      };
    }

    const moreList = actions.slice(realVisibleNumber);

    return {
      groupList: [
        ...actions.slice(0, realVisibleNumber),
        ...(moreList.length === 1
          ? moreList
          : [
              {
                label: 'more',
                key: 'more',
                slotName: 'more',
              },
            ]),
      ],
      moreList: moreList.length === 1 ? [] : moreList,
    };
  }

  // 批量领取
  function handleBatchClaim() {
    openModal({
      type: 'default',
      title: t('customer.batchClaimTip', { count: checkedRowKeys.value.length }),
      content: t('customer.claimTipContent'),
      positiveText: t('common.confirmClaim'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await batchPickOpenSeaCustomer({
            ...batchTableQueryParams.value,
            batchIds: checkedRowKeys.value,
            poolId: openSea.value,
          });
          tableRefreshId.value += 1;
          checkedRowKeys.value = [];
          Message.success(t('common.claimSuccess'));
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  // 批量分配
  const distributeLoading = ref(false);
  const distributeFormRef = ref<InstanceType<typeof TransferForm>>();
  const distributeForm = ref<any>({
    owner: null,
  });
  const showDistributeModal = ref<boolean>(false);
  async function handleBatchAssign(owner: string | null) {
    try {
      distributeLoading.value = true;
      await batchAssignOpenSeaCustomer({
        ...batchTableQueryParams.value,
        batchIds: checkedRowKeys.value,
        assignUserId: owner || '',
      });
      checkedRowKeys.value = [];
      Message.success(t('common.distributeSuccess'));
      showDistributeModal.value = false;
      tableRefreshId.value += 1;
    } catch (error) {
      // eslint-disable-next-line no-console
      console.error(error);
    } finally {
      distributeLoading.value = false;
    }
  }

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
          await batchDeleteOpenSeaCustomer({
            ...batchTableQueryParams.value,
            batchIds: checkedRowKeys.value,
            poolId: openSea.value,
          });
          if (!deleteExecute.value) {
            await initApprovalPermission(true);
          }
          checkedRowKeys.value = [];
          tableRefreshId.value += 1;
          Message.success(deleteExecute.value ? t('common.reviewSuccess') : t('common.deleteSuccess'));
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  const claimLoading = ref(false);

  const operationGroupList = computed<ActionsItem[]>(() => {
    return [
      {
        label: t('common.claim'),
        key: 'claim',
        permission: ['CUSTOMER_MANAGEMENT_POOL:PICK'],
        popConfirmProps: {
          loading: claimLoading.value,
          title: t('customer.claimTip'),
          content: t('customer.claimTipContent'),
          positiveText: t('common.claim'),
          iconType: 'primary',
        },
      },
      {
        label: t('common.distribute'),
        key: 'distribute',
        permission: ['CUSTOMER_MANAGEMENT_POOL:ASSIGN'],
        popConfirmProps: {
          loading: distributeLoading.value,
          title: t('common.distribute'),
          positiveText: t('common.confirm'),
          iconType: 'primary',
        },
        popSlotContent: 'distributePopContent',
      },
      {
        label: t('common.freeze'),
        key: 'freeze',
        permission: ['CUSTOMER_MANAGEMENT_POOL:FREEZE'],
      },
      {
        label: t('common.unfreeze'),
        key: 'unfreeze',
        permission: ['CUSTOMER_MANAGEMENT_POOL:FREEZE'],
      },
    ];
  });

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
          await deleteOpenSeaCustomer(row.id);
          if (!deleteExecute.value) {
            await initApprovalPermission(true);
          }
          Message.success(deleteExecute.value ? t('common.reviewSuccess') : t('common.deleteSuccess'));
          tableRemoveRefreshSignal.value = {
            id: row.id,
            key: tableRemoveRefreshSignal.value.key + 1,
            reload: deleteExecute.value,
          };
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  async function handleClaim(row: any) {
    try {
      claimLoading.value = true;
      await pickOpenSeaCustomer({
        customerId: row.id,
        poolId: openSea.value,
      });
      await initApprovalPermission(true);
      Message.success(t('common.claimSuccess'));
      tableRemoveRefreshSignal.value = {
        id: row.id,
        key: tableRemoveRefreshSignal.value.key + 1,
        reload: false,
      };
      openNewPage(CustomerRouteEnum.CUSTOMER_INDEX, {
        id: row.id,
      });
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    } finally {
      claimLoading.value = false;
    }
  }

  async function handleDistribute(id: string) {
    try {
      distributeLoading.value = true;
      await assignOpenSeaCustomer({
        customerId: id,
        assignUserId: distributeForm.value.owner,
      });
      await initApprovalPermission(true);
      Message.success(t('common.distributeSuccess'));
      tableRemoveRefreshSignal.value = {
        id,
        key: tableRemoveRefreshSignal.value.key + 1,
        reload: false,
      };
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    } finally {
      distributeLoading.value = false;
    }
  }

  const isExportAll = ref(false);
  const showExportModal = ref<boolean>(false);

  function handleExportAllClick() {
    isExportAll.value = true;
    showExportModal.value = true;
  }

  function handleExportCreateSuccess() {
    checkedRowKeys.value = [];
  }

  const showEditModal = ref(false);
  const { initFormConfig: initEditFormConfig, fieldList: editFieldList } = useFormCreateApi({
    formKey: ref(FormDesignKeyEnum.CUSTOMER_OPEN_SEA),
  });
  function handleBatchEdit() {
    initEditFormConfig();
    showEditModal.value = true;
  }

  function handleBatchAction(item: ActionsItem) {
    switch (item.key) {
      case 'batchClaim':
        handleBatchClaim();
        break;
      case 'batchDistribute':
        showDistributeModal.value = true;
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

  const freezeModalShow = ref(false);
  const freezeType = ref<'freeze' | 'unfreeze'>('freeze');
  const activeRow = ref();

  function openFreezeModal(name: string, type: 'freeze' | 'unfreeze') {
    activeRow.value.name = name;
    freezeType.value = type;
    freezeModalShow.value = true;
  }

  function handleActionSelect(row: any, actionKey: string) {
    activeRow.value = row;
    switch (actionKey) {
      case 'review':
        reviewByResourceId(row.id, {
          onSuccess: () => {
            tableRefreshId.value += 1;
          },
        });
        break;
      case 'revoke':
        revokeByResourceId(row.id, {
          onSuccess: async () => {
            await initApprovalPermission();
            tableRefreshId.value += 1;
          },
        });
        break;
      case 'pop-claim':
        handleClaim(row);
        break;
      case 'pop-distribute':
        handleDistribute(row.id);
        break;
      case 'delete':
        handleDelete(row);
        break;
      case 'freeze':
        openFreezeModal(row.name, 'freeze');
        break;
      case 'unfreeze':
        openFreezeModal(row.name, 'unfreeze');
        break;
      default:
        break;
    }
  }

  function getRowOperation(row: any) {
    const approvalActions = resolveRowActions(row);
    const reviewActions = approvalActions.filter((item) => ['review', 'revoke'].includes(item.key || ''));
    const deleteAction = approvalActions.find((item) => item.key === 'delete');
    const poolActions = operationGroupList.value.filter(
      (item) => item.key && !(row.frozen ? ['freeze', 'claim', 'distribute'] : ['unfreeze']).includes(item.key)
    );
    const actions = [
      ...reviewActions,
      ...poolActions,
      ...(deleteAction && hasAnyPermission(openSeaDeleteRolePermissions)
        ? [{ ...deleteAction, permission: openSeaDeleteRolePermissions }]
        : []),
    ];

    return splitOperationActions(actions);
  }

  const currentPool = computed(() => openSeaOptions.value.find((item) => item.id === openSea.value));
  const hiddenColumns = computed<string[]>(
    () => currentPool.value?.fieldConfigs.filter((item) => !item.enable).map((item) => item.fieldId) || []
  );

  defineExpose({
    handleAdvanceFilter,
    handleSearchData,
  });

  await initApprovalPermission();

  const { useTableRes, customFieldsFilterConfig, reasonOptions, fieldList } = await useFormCreateTable({
    formKey: props.formKey,
    containerClass: `.crm-open-sea-table-${props.formKey}`,
    operationColumn: props.readonly
      ? undefined
      : {
          key: 'operation',
          width:
            currentLocale.value === 'en-US'
              ? operationGroupList.value.length * 80
              : operationGroupList.value.length * 50,
          fixed: 'right',
          render: (row: any) => {
            const operation = getRowOperation(row);

            return operation.groupList.length
              ? h(
                  CrmOperationButton,
                  {
                    groupList: operation.groupList,
                    moreList: operation.moreList,
                    onSelect: (key: string) => handleActionSelect(row, key),
                    onCancel: () => {
                      distributeForm.value.owner = null;
                    },
                  },
                  {
                    distributePopContent: () => {
                      return h(TransferForm, {
                        class: 'w-[320px] mt-[16px]',
                        form: distributeForm.value,
                        ref: distributeFormRef,
                      });
                    },
                  }
                )
              : '-';
          },
        },
    specialRender: {
      name: (row: any) => {
        const canOpenDetail = hasOpenSeaApprovalPermission(
          row,
          ['CUSTOMER_MANAGEMENT_POOL:READ'],
          customerApprovalReadPermissions
        );

        return h(
          'div',
          { class: 'flex max-w-full items-center gap-[12px]' },
          {
            default: () => [
              h(
                'div',
                { class: 'min-w-0 flex-1 overflow-hidden' },
                (props.isLimitShowDetail && row.hasPermission === false) || !canOpenDetail
                  ? h(CrmNameTooltip, { text: row.name })
                  : h(
                      CrmTableButton,
                      {
                        onClick: () => {
                          activeRow.value = row;
                          openSea.value = row.poolId ?? openSea.value;
                          showOverviewDrawer.value = true;
                        },
                      },
                      { default: () => row.name, trigger: () => row.name }
                    )
              ),
              row.frozen
                ? h(
                    'div',
                    { class: 'flex-shrink-0' },
                    h(CrmFreezeTag, {
                      resourceType: 'customer',
                      freezeType: row.unfreezeTime ? 'custom' : 'freezeForever',
                      unfreezeTime: row.unfreezeTime,
                      freezeReason: row.freezeReason,
                    })
                  )
                : null,
            ],
          }
        );
      },
      approvalStatus: (row: any) =>
        h(CrmApprovalPopover, {
          status: row.approvalStatus ?? ProcessStatusEnum.NONE,
          formKey: FormDesignKeyEnum.CUSTOMER,
          sourceId: row.id,
          showMore: hasOpenSeaApprovalPermission(
            row,
            ['CUSTOMER_MANAGEMENT_POOL:READ'],
            customerApprovalReadPermissions
          ),
          disabled: row.approvalStatus !== ProcessStatusEnum.UNAPPROVED,
          onMore: () => {
            activeRow.value = row;
            openSea.value = row.poolId ?? openSea.value;
            showOverviewDrawer.value = true;
          },
        }),
    },
    permission: ['CUSTOMER_MANAGEMENT_POOL:PICK', 'CUSTOMER_MANAGEMENT_POOL:ASSIGN', 'CUSTOMER_MANAGEMENT_POOL:DELETE'],
    hiddenTotal: ref(!!props.hiddenTotal),
    readonly: props.readonly,
    enableApproval,
    showApprovalStatus,
  });
  const { propsRes, propsEvent, tableQueryParams, loadList, setLoadListParams, setAdvanceFilter, listConditions } =
    useTableRes;
  batchTableQueryParams.value = tableQueryParams.value;
  const filterColumns = computed(() => {
    return propsRes.value.columns.filter((item) => !hiddenColumns.value.includes(item.key as string));
  });

  const visibleAggregateFields = computed(() =>
    fieldList.value.filter((field) => !hiddenColumns.value.includes(field.id))
  );
  const canAggregate = computed(() => props.formKey === FormDesignKeyEnum.CUSTOMER_OPEN_SEA && !!currentPool.value);
  const { aggregateValues, getStatistic, setAggregateFields } = useTableAggregate('', async (aggregateFields) => {
    if (!canAggregate.value || tableQueryParams.value.poolId !== openSea.value) return undefined;
    return getOpenSeaCustomerStatistic({ ...listConditions.value, poolId: String(openSea.value), aggregateFields });
  });
  watch(tableQueryParams, ({ current }) => {
    if (current === 1) getStatistic();
  });

  function handleSorterChange(sorter: SortParams) {
    if (openSea.value) {
      setLoadListParams({ keyword: keyword.value, poolId: openSea.value, viewId: activeTab.value });
      nextTick(() => {
        propsEvent.value.sorterChange(sorter);
      });
    }
  }

  const exportParams = computed(() => {
    return {
      ...tableQueryParams.value,
      ids: checkedRowKeys.value,
      poolId: openSea.value,
    };
  });

  const crmTableRef = ref<InstanceType<typeof CrmTable>>();
  const isAdvancedSearchMode = ref(false);
  const advancedOriginalForm = ref<FilterForm | undefined>();
  function handleAdvSearch(filter: FilterResult, isAdvancedMode: boolean, originalForm?: FilterForm) {
    keyword.value = '';
    isAdvancedSearchMode.value = isAdvancedMode;
    setAdvanceFilter(filter);
    loadList();
    crmTableRef.value?.scrollTo({ top: 0 });
    advancedOriginalForm.value = originalForm;
  }
  handleAdvanceFilter.value = handleAdvSearch;

  const tableAdvanceFilterRef = ref<InstanceType<typeof CrmAdvanceFilter>>();
  function searchData(_keyword?: string, poolId?: string, refreshId?: string) {
    setLoadListParams({
      keyword: _keyword ?? keyword.value,
      poolId: props.hiddenPoolSelect ? undefined : poolId || openSea.value,
      viewId: activeTab.value,
    });
    loadList(false, refreshId);
    crmTableRef.value?.scrollTo({ top: 0 });
  }

  const refreshDetailKey = ref(0);
  function handleItemRefresh(id: string) {
    refreshDetailKey.value += 1;
    searchData(undefined, undefined, id);
  }

  function handlePoolChange(e: string) {
    checkedRowKeys.value = [];
    searchData(undefined, e);
  }

  function handleGeneratedChart(res: FilterResult, form: FilterForm) {
    advancedOriginalForm.value = form;
    setAdvanceFilter(res);
    tableAdvanceFilterRef.value?.setAdvancedFilter(res, true);
    searchData();
  }

  handleSearchData.value = searchData;

  watch(
    () => tableRefreshId.value,
    () => {
      crmTableRef.value?.clearCheckedRowKeys();
      searchData();
    }
  );

  const { initTableViewChartParams, getChartViewId } = useViewChartParams();
  function viewChartCallBack(params: ViewChartResult) {
    const { viewId, formModel, filterResult } = params;
    tableAdvanceFilterRef.value?.initFormModal(formModel, true);
    setAdvanceFilter(filterResult);
    activeTab.value = viewId;
  }
  watch(
    () => activeTab.value,
    (val) => {
      if (val) {
        checkedRowKeys.value = [];
        setLoadListParams({
          keyword: keyword.value,
          viewId: getChartViewId() ?? activeTab.value,
          poolId: props.hiddenPoolSelect ? undefined : openSea.value,
        });
        initTableViewChartParams(viewChartCallBack);
        crmTableRef.value?.setColumnSort(val);
      }
    }
  );

  async function initOpenSeaOptions() {
    try {
      const res = await getOpenSeaOptions();
      openSeaOptions.value = res;
      openSea.value = currentPool.value?.id ?? openSeaOptions.value[0]?.id ?? '';
      if (openSea.value) {
        searchData(undefined, openSea.value);
      }
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  const filterConfigList = computed(() =>
    getModuleFilterConfigList('customerPool', {
      approvalStatusOptions: showApprovalStatus.value ? processStatusOptions : undefined,
      recycleReasonOptions: reasonOptions.value as NonNullable<FilterFormItem['selectProps']>['options'],
    })
  );

  const exportColumns = computed<ExportTableColumnItem[]>(() =>
    getExportColumns(propsRes.value.columns, customFieldsFilterConfig.value as FilterFormItem[], fieldList.value, true)
  );

  function init() {
    initOpenSeaOptions();
  }

  function handleRefresh() {
    checkedRowKeys.value = [];
    searchData();
  }

  function removeItemFromList(id: string) {
    propsRes.value.data = propsRes.value.data.filter((item) => item.id !== id);
    propsRes.value.crmPagination = {
      ...propsRes.value.crmPagination,
      itemCount: (propsRes.value.crmPagination?.itemCount ?? 1) - 1,
    };
    getStatistic();
  }

  function refreshOrRemoveItem(id: string, reload = false) {
    if (!id) {
      return;
    }
    if (reload) {
      searchData();
      return;
    }
    removeItemFromList(id);
  }

  function handleOverviewDelete() {
    refreshOrRemoveItem(activeRow.value?.id || '', deleteExecute.value);
  }

  watch(
    () => tableRemoveRefreshSignal.value,
    (val) => {
      refreshOrRemoveItem(val.id, val.reload);
    }
  );

  onBeforeMount(() => {
    if (!props.hiddenPoolSelect) {
      init();
    }
  });

  onMounted(() => {
    emit('init', {
      filterConfigList: filterConfigList.value,
      customFieldsFilterConfig: customFieldsFilterConfig.value as FilterFormItem[],
    });

    if (route.query.id) {
      activeRow.value = {
        id: route.query.id as string,
      };
      if (route.query.poolId) {
        openSea.value = route.query.poolId as string;
      }
      showOverviewDrawer.value = true;
    }
  });

  onBeforeUnmount(() => {
    sessionStorage.removeItem(STORAGE_VIEW_CHART_KEY);
  });
</script>

<style lang="less">
  .n-base-select-option {
    @apply justify-between;
  }
  .n-base-select-option:hover {
    .openSea-setting-icon {
      @apply visible;
    }
  }
  .openSea-setting-icon {
    @apply invisible cursor-pointer;

    color: var(--text-n4);
    &:hover {
      color: var(--primary-8);
    }
  }
</style>
