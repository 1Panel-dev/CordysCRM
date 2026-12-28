<template>
  <CrmTable
    ref="crmTableRef"
    v-model:checked-row-keys="checkedRowKeys"
    v-bind="propsRes"
    :aggregate-fields="visibleAggregateFields"
    :aggregate-values="canAggregate ? aggregateValues : undefined"
    :class="`crm-lead-pool-table-${props.formKey}`"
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
      <div class="flex items-center gap-[12px]">
        <n-select
          v-if="!props.hiddenPoolSelect"
          v-model:value="poolId"
          :disabled="propsRes.loading"
          :options="leadPoolOptions"
          value-field="id"
          :render-option="renderOption"
          :show-checkmark="false"
          label-field="name"
          class="w-[200px]"
          @update-value="handlePoolChange"
        />
        <CrmImportButton
          v-if="hasAnyPermission(['CLUE_MANAGEMENT_POOL:IMPORT']) && !props.readonly"
          :api-type="FormDesignKeyEnum.LEAD_POOL"
          :title="t('module.leadPool')"
          :pool-id="poolId"
          :readonly="!poolId"
          :disabled-tooltip="!poolId ? t('common.emptyPoolImportTip', { name: t('module.leadPool') }) : ''"
          @import-success="() => searchData()"
        />
        <n-button
          v-if="hasAnyPermission(['CLUE_MANAGEMENT_POOL:EXPORT']) && !props.readonly"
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
      <div class="flex gap-[12px]">
        <CrmAdvanceFilter
          v-if="!props.hiddenAdvanceFilter"
          ref="tableAdvanceFilterRef"
          v-model:keyword="keyword"
          :custom-fields-config-list="customFieldsFilterConfig"
          :filter-config-list="filterConfigList"
          @adv-search="handleAdvSearch"
          @keyword-search="searchData"
        />
      </div>
    </template>
    <template #view>
      <CrmViewSelect
        v-if="!props.hiddenAdvanceFilter"
        v-model:active-tab="activeTab"
        :type="FormDesignKeyEnum.LEAD_POOL"
        :custom-fields-config-list="customFieldsFilterConfig"
        :filter-config-list="filterConfigList"
        :pool-id="poolId"
        :route-name="LeadRouteEnum.LEAD_MANAGEMENT_POOL"
        @refresh-table-data="searchData"
      />
    </template>
  </CrmTable>
  <TransferModal
    v-model:show="showDistributeModal"
    :source-ids="checkedRowKeys"
    :title="t('common.batchDistribute')"
    :positive-text="t('common.distribute')"
    @confirm="handleBatchAssign"
  />
  <LeadPoolOverviewDrawer
    v-model:show="showOverviewDrawer"
    :pool-id="poolId"
    :detail="activeLead"
    :hidden-columns="hiddenColumns"
    @remove="handleOverviewRemove"
    @approval-success="initApprovalPermission"
    @refresh="searchData(undefined, undefined, activeLead?.id || '')"
    @freeze="openFreezeModal('freeze')"
    @unfreeze="openFreezeModal('unfreeze')"
  />
  <addOrEditPoolDrawer
    v-model:visible="drawerVisible"
    :type="ModuleConfigEnum.LEAD_MANAGEMENT"
    :row="leadPoolRow"
    quick
    @refresh="init"
    @saved="handleFormCreateSaved(leadPoolRow?.id)"
  />
  <CrmTableExportModal
    v-model:show="showExportModal"
    :params="exportParams"
    :export-columns="exportColumns"
    :is-export-all="isExportAll"
    :type="FormDesignKeyEnum.LEAD_POOL"
    @create-success="handleExportCreateSuccess"
  />
  <CrmBatchEditModal
    v-model:visible="showEditModal"
    v-model:field-list="fieldList"
    :ids="checkedRowKeys"
    :form-key="FormDesignKeyEnum.LEAD_POOL"
    :show-approval-tip="batchEditApprovalTip"
    @refresh="handleRefresh"
  />
  <CrmFreezeModal
    v-if="activeLead && poolId"
    v-model:show="freezeModalShow"
    :type="freezeType"
    :resource-name="activeLead.name!"
    :resource-id="activeLead.id!"
    :pool-id="poolId"
    resource-type="lead"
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
  import { ExportTableColumnItem, type SortParams } from '@lib/shared/models/common';
  import type { TransferParams } from '@lib/shared/models/customer/index';
  import type { LeadPoolListItem } from '@lib/shared/models/lead';
  import type { LeadPoolItem } from '@lib/shared/models/system/module';

  import CrmAdvanceFilter from '@/components/pure/crm-advance-filter/index.vue';
  import { FilterFormItem, FilterResult } from '@/components/pure/crm-advance-filter/type';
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
  import LeadPoolOverviewDrawer from './leadPoolOverviewDrawer.vue';
  import addOrEditPoolDrawer from '@/views/system/module/components/addOrEditPoolDrawer.vue';

  import {
    assignLead,
    batchAssignLead,
    batchDeleteLeadPool,
    batchPickLead,
    deleteLeadPool,
    getLeadPoolStatistic,
    getPoolOptions,
    pickLead,
  } from '@/api/modules';
  import { baseFilterConfigList } from '@/config/lead';
  import { defaultTransferForm } from '@/config/opportunity';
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

  import { LeadRouteEnum } from '@/enums/routeEnum';

  import { SelectOption } from 'naive-ui/es/select/src/interface';

  const { t } = useI18n();
  const { openModal } = useModal();
  const Message = useMessage();
  const { currentLocale } = useLocale(Message.loading);
  const route = useRoute();
  const { openNewPage } = useOpenNewPage();

  const props = defineProps<{
    formKey: FormDesignKeyEnum.LEAD_POOL | FormDesignKeyEnum.SEARCH_ADVANCED_LEAD_POOL;
    hiddenAdvanceFilter?: boolean;
    hiddenPoolSelect?: boolean;
    readonly?: boolean;
    isLimitShowDetail?: boolean; // 是否根据权限限查看详情
    hiddenTotal?: boolean;
  }>();

  const emit = defineEmits<{
    (e: 'init', val: { filterConfigList: FilterFormItem[]; customFieldsFilterConfig: FilterFormItem[] }): void;
  }>();

  const poolId = ref('');
  const leadPoolOptions = ref<LeadPoolItem[]>([]);
  const leadPoolRow = ref<any>({});
  const drawerVisible = ref(false);

  function renderOption({ node, option }: { node: VNode; option: SelectOption }): VNodeChild {
    if (option.editable) {
      (node.children as Array<VNode>)?.push(
        h(CrmIcon, {
          type: 'iconicon_set_up',
          class: 'openSea-setting-icon',
          onClick: (e: Event) => {
            e.stopPropagation();
            leadPoolRow.value = { ...option };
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

  const keyword = ref('');
  const checkedRowKeys = ref<DataTableRowKey[]>([]);
  const showOverviewDrawer = ref(false);

  const tableRefreshId = ref(0);
  const tableRemoveRefreshSignal = ref({ id: '', key: 0, reload: false });
  const activeTab = ref();
  const handleAdvanceFilter = ref<null | ((...args: any[]) => void)>(null);
  const handleSearchData = ref<null | ((...args: any[]) => void)>(null);

  const leadPoolDeleteRolePermissions = ['CLUE_MANAGEMENT_POOL:DELETE'];
  const leadApprovalDeletePermissions = ['CLUE_MANAGEMENT:DELETE'];
  const leadApprovalReadPermissions = ['CLUE_MANAGEMENT:READ'];

  const {
    initApprovalPermission,
    resolveRowActions,
    getBatchReviewActions,
    enableApproval,
    showApprovalStatus,
    deleteExecute,
    hasApprovalScopedPermission,
    getApprovalActionTip,
  } = useApprovalOperation<LeadPoolListItem>({
    formType: FormDesignKeyEnum.LEAD_POOL,
    poolId: computed(() => (props.hiddenPoolSelect ? undefined : poolId.value)),
    dataActionMap: {
      delete: {
        label: t('common.delete'),
        key: 'delete',
        permission: leadApprovalDeletePermissions,
      },
    },
    ignoreRolePermissionCheck: true,
  });

  const batchEditApprovalTip = computed(() =>
    hasAnyPermission(['CLUE_MANAGEMENT_POOL:UPDATE'])
      ? getApprovalActionTip(['CLUE_MANAGEMENT:UPDATE'], 'common.batchEditApprovalTip')
      : ''
  );
  const batchDeleteApprovalTip = computed(() =>
    hasAnyPermission(leadPoolDeleteRolePermissions)
      ? getApprovalActionTip(leadApprovalDeletePermissions, 'common.batchDeleteApprovalTip')
      : ''
  );

  const { reviewByResourceId, revokeByResourceId, batchReviewByResourceIds } = useApprovalResourceAction({
    formKey: FormDesignKeyEnum.LEAD,
    onBatchReviewSuccess: () => {
      tableRefreshId.value += 1;
    },
  });

  const actionConfig = computed<BatchActionConfig>(() => ({
    baseAction: [
      {
        label: t('common.exportChecked'),
        key: 'exportChecked',
        permission: ['CLUE_MANAGEMENT_POOL:EXPORT'],
      },
      {
        label: t('common.batchClaim'),
        key: 'batchClaim',
        permission: ['CLUE_MANAGEMENT_POOL:PICK'],
      },
      {
        label: t('common.batchDistribute'),
        key: 'batchDistribute',
        permission: ['CLUE_MANAGEMENT_POOL:ASSIGN'],
      },
      {
        label: t('common.batchEdit'),
        key: 'batchEdit',
        permission: ['CLUE_MANAGEMENT_POOL:UPDATE'],
      },
      ...getBatchReviewActions(batchReviewByResourceIds),
      {
        label: t('common.batchDelete'),
        key: 'batchDelete',
        permission: ['CLUE_MANAGEMENT_POOL:DELETE'],
      },
    ],
  }));

  function hasPoolApprovalPermission(row: LeadPoolListItem, rolePermissions: string[], approvalPermissions: string[]) {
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

  function handleRefresh() {
    checkedRowKeys.value = [];
    tableRefreshId.value += 1;
  }

  // 批量领取
  function handleBatchClaim() {
    openModal({
      type: 'default',
      title: t('lead.batchClaimTip', { count: checkedRowKeys.value.length }),
      positiveText: t('common.confirmClaim'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await batchPickLead({
            batchIds: checkedRowKeys.value,
            poolId: poolId.value,
          });
          handleRefresh();
          Message.success(t('common.claimSuccess'));
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
          checkedRowKeys.value = [];
        }
      },
    });
  }

  // 批量分配
  const showDistributeModal = ref<boolean>(false);
  async function handleBatchAssign(owner: string | null) {
    try {
      await batchAssignLead({
        batchIds: checkedRowKeys.value,
        assignUserId: owner || '',
      });
      Message.success(t('common.distributeSuccess'));
      handleRefresh();
      showDistributeModal.value = false;
    } catch (error) {
      // eslint-disable-next-line no-console
      console.error(error);
    }
  }

  // 批量删除
  function handleBatchDelete() {
    openModal({
      type: 'error',
      size: 'medium',
      title: t('lead.batchDeleteTitleTip', { number: checkedRowKeys.value.length }),
      content: renderApprovalConfirmContent(t('lead.batchDeleteContentTip'), batchDeleteApprovalTip.value),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await batchDeleteLeadPool(checkedRowKeys.value as string[]);
          if (!deleteExecute.value) {
            await initApprovalPermission(true);
          }
          handleRefresh();
          Message.success(deleteExecute.value ? t('common.reviewSuccess') : t('common.deleteSuccess'));
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  const claimLoading = ref(false);
  const distributeLoading = ref(false);

  // 删除
  function handleDelete(row: LeadPoolListItem) {
    openModal({
      type: 'error',
      title: t('common.deleteConfirmTitle', { name: characterLimit(row.name) }),
      content: t('lead.batchDeleteContentTip'),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await deleteLeadPool(row.id);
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

  // 领取
  async function handleClaim(row: LeadPoolListItem) {
    try {
      claimLoading.value = true;
      await pickLead({
        clueId: row.id,
        poolId: poolId.value,
      });
      await initApprovalPermission(true);
      Message.success(t('common.claimSuccess'));
      tableRemoveRefreshSignal.value = {
        id: row.id,
        key: tableRemoveRefreshSignal.value.key + 1,
        reload: false,
      };
      openNewPage(LeadRouteEnum.LEAD_MANAGEMENT, {
        id: row.id,
        transitionType: row.transitionType,
        name: row.name,
      });
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    } finally {
      claimLoading.value = false;
    }
  }

  // 分配
  const distributeFormRef = ref<InstanceType<typeof TransferForm>>();
  const distributeForm = ref<TransferParams>({
    ...defaultTransferForm,
  });
  function handleDistribute(id: string) {
    distributeFormRef.value?.formRef?.validate(async (error) => {
      if (!error) {
        try {
          distributeLoading.value = true;
          await assignLead({
            assignUserId: distributeForm.value.owner || '',
            clueId: id,
          });
          await initApprovalPermission(true);
          Message.success(t('common.distributeSuccess'));
          distributeForm.value = { ...defaultTransferForm };
          tableRemoveRefreshSignal.value = {
            id,
            key: tableRemoveRefreshSignal.value.key + 1,
            reload: false,
          };
        } catch (e) {
          // eslint-disable-next-line no-console
          console.log(e);
        } finally {
          distributeLoading.value = false;
        }
      }
    });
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
    formKey: ref(FormDesignKeyEnum.LEAD_POOL),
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
  const activeLead = ref<Partial<LeadPoolListItem>>();

  function openFreezeModal(type: 'freeze' | 'unfreeze') {
    freezeType.value = type;
    freezeModalShow.value = true;
  }

  function handleActionSelect(row: LeadPoolListItem, actionKey: string) {
    activeLead.value = row;
    switch (actionKey) {
      case 'review':
        reviewByResourceId(row.id, {
          onSuccess: handleRefresh,
        });
        break;
      case 'revoke':
        revokeByResourceId(row.id, {
          onSuccess: async () => {
            await initApprovalPermission();
            handleRefresh();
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
        openFreezeModal('freeze');
        break;
      case 'unfreeze':
        openFreezeModal('unfreeze');
        break;
      default:
        break;
    }
  }

  function getRowOperation(row: LeadPoolListItem) {
    const approvalActions = resolveRowActions(row);
    const reviewActions = approvalActions.filter((item) => ['review', 'revoke'].includes(item.key || ''));
    const deleteAction = approvalActions.find((item) => item.key === 'delete');
    const poolActions = (
      [
        {
          label: t('common.claim'),
          key: 'claim',
          permission: ['CLUE_MANAGEMENT_POOL:PICK'],
          popConfirmProps: {
            loading: claimLoading.value,
            title: t('lead.claimTip', { name: characterLimit(row.name) }),
            positiveText: t('common.claim'),
            iconType: 'primary',
          },
        },
        {
          label: t('common.distribute'),
          key: 'distribute',
          permission: ['CLUE_MANAGEMENT_POOL:ASSIGN'],
          popConfirmProps: {
            loading: distributeLoading.value,
            title: t('common.distribute'),
            positiveText: t('common.confirm'),
            iconType: 'primary',
          },
          popSlotContent: 'distributePopContent',
        },
        {
          label: t(row.frozen ? 'common.unfreeze' : 'common.freeze'),
          key: row.frozen ? 'unfreeze' : 'freeze',
          permission: ['CLUE_MANAGEMENT_POOL:FREEZE'],
        },
      ] as ActionsItem[]
    ).filter((item) => item.key && !(row.frozen ? ['freeze', 'claim', 'distribute'] : ['unfreeze']).includes(item.key));
    const actions = [
      ...reviewActions,
      ...poolActions,
      ...(deleteAction && hasAnyPermission(leadPoolDeleteRolePermissions)
        ? [{ ...deleteAction, permission: leadPoolDeleteRolePermissions }]
        : []),
    ];

    return splitOperationActions(actions);
  }

  defineExpose({
    handleAdvanceFilter,
    handleSearchData,
  });

  await initApprovalPermission();

  const { useTableRes, customFieldsFilterConfig, reasonOptions, fieldList } = await useFormCreateTable({
    formKey: props.formKey,
    containerClass: `.crm-lead-pool-table-${props.formKey}`,
    operationColumn: props.readonly
      ? undefined
      : {
          key: 'operation',
          width: currentLocale.value === 'en-US' ? 220 : 170,
          fixed: 'right',
          render: (row: LeadPoolListItem) => {
            const operation = getRowOperation(row);

            return operation.groupList.length
              ? h(
                  CrmOperationButton,
                  {
                    groupList: operation.groupList,
                    moreList: operation.moreList,
                    onSelect: (key: string) => handleActionSelect(row, key),
                    onCancel: () => {
                      distributeForm.value = { ...defaultTransferForm };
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
      name: (row: LeadPoolListItem) => {
        const canOpenDetail = hasPoolApprovalPermission(
          row,
          ['CLUE_MANAGEMENT_POOL:READ'],
          leadApprovalReadPermissions
        );
        const nameNode =
          (props.isLimitShowDetail && row.hasPermission === false) || !canOpenDetail
            ? h(CrmNameTooltip, { text: row.name })
            : h(
                CrmTableButton,
                {
                  onClick: () => {
                    activeLead.value = row;
                    poolId.value = row.poolId ?? poolId.value;
                    showOverviewDrawer.value = true;
                  },
                },
                { default: () => row.name, trigger: () => row.name }
              );

        return h('div', { class: 'flex max-w-full items-center gap-[12px]' }, [
          h('div', { class: 'min-w-0 flex-1 overflow-hidden' }, [nameNode]),
          row.frozen
            ? h(
                'div',
                { class: 'flex-shrink-0' },
                h(CrmFreezeTag, {
                  resourceType: 'lead',
                  freezeType: row.unfreezeTime ? 'custom' : 'freezeForever',
                  unfreezeTime: row.unfreezeTime,
                  freezeReason: row.freezeReason,
                })
              )
            : null,
        ]);
      },
      approvalStatus: (row: LeadPoolListItem) =>
        h(CrmApprovalPopover, {
          status: row.approvalStatus ?? ProcessStatusEnum.NONE,
          formKey: FormDesignKeyEnum.LEAD,
          sourceId: row.id,
          showMore: hasPoolApprovalPermission(row, ['CLUE_MANAGEMENT_POOL:READ'], leadApprovalReadPermissions),
          disabled: row.approvalStatus !== ProcessStatusEnum.UNAPPROVED,
          onMore: () => {
            activeLead.value = row;
            poolId.value = row.poolId ?? poolId.value;
            showOverviewDrawer.value = true;
          },
        }),
    },
    permission: ['CLUE_MANAGEMENT_POOL:PICK', 'CLUE_MANAGEMENT_POOL:ASSIGN', 'CLUE_MANAGEMENT_POOL:DELETE'],
    hiddenTotal: ref(!!props.hiddenTotal),
    readonly: props.readonly,
    enableApproval,
    showApprovalStatus,
  });

  const { propsRes, propsEvent, tableQueryParams, loadList, setLoadListParams, setAdvanceFilter, listConditions } =
    useTableRes;

  const hasPageInit = ref(false);
  function handleSorterChange(sorter: SortParams) {
    if (poolId.value) {
      hasPageInit.value = true;
      setLoadListParams({ keyword: keyword.value, poolId: poolId.value, viewId: activeTab.value });
      nextTick(() => {
        propsEvent.value.sorterChange(sorter);
      });
    } else {
      hasPageInit.value = false;
    }
  }

  const currentPool = computed(() => leadPoolOptions.value.find((item) => item.id === poolId.value));
  const hiddenColumns = computed<string[]>(
    () => currentPool.value?.fieldConfigs.filter((item) => !item.enable).map((item) => item.fieldId) || []
  );
  const filterColumns = computed(() => {
    return propsRes.value.columns.filter((item) => !hiddenColumns.value.includes(item.fieldId as string));
  });

  const visibleAggregateFields = computed(() =>
    fieldList.value.filter((field) => !hiddenColumns.value.includes(field.id))
  );
  const canAggregate = computed(() => props.formKey === FormDesignKeyEnum.LEAD_POOL && !!currentPool.value);
  const { aggregateValues, getStatistic, setAggregateFields } = useTableAggregate('', async (aggregateFields) => {
    if (!canAggregate.value || tableQueryParams.value.poolId !== poolId.value) return undefined;
    return getLeadPoolStatistic({ ...listConditions.value, poolId: poolId.value, aggregateFields });
  });
  watch(tableQueryParams, ({ current }) => {
    if (current === 1) getStatistic();
  });

  const exportParams = computed(() => {
    return {
      ...tableQueryParams.value,
      ids: checkedRowKeys.value,
      poolId: poolId.value,
    };
  });

  const crmTableRef = ref<InstanceType<typeof CrmTable>>();
  const isAdvancedSearchMode = ref(false);
  function handleAdvSearch(filter: FilterResult, isAdvancedMode: boolean) {
    keyword.value = '';
    isAdvancedSearchMode.value = isAdvancedMode;
    setAdvanceFilter(filter);
    loadList();
    crmTableRef.value?.scrollTo({ top: 0 });
  }

  handleAdvanceFilter.value = handleAdvSearch;

  const tableAdvanceFilterRef = ref<InstanceType<typeof CrmAdvanceFilter>>();

  function searchData(_keyword?: string, id?: string, refreshId?: string) {
    setLoadListParams({ keyword: _keyword ?? keyword.value, poolId: id || poolId.value, viewId: activeTab.value });
    loadList(false, refreshId);
    if (!refreshId) {
      crmTableRef.value?.scrollTo({ top: 0 });
    }
  }

  function handleItemRefresh(id: string) {
    searchData(undefined, undefined, id);
  }

  function handlePoolChange(e: string) {
    checkedRowKeys.value = [];
    searchData(undefined, e);
  }

  async function getLeadPoolOptions() {
    try {
      leadPoolOptions.value = await getPoolOptions();
      poolId.value = currentPool.value?.id ?? leadPoolOptions.value[0]?.id ?? '';
      if (!hasPageInit.value) {
        setLoadListParams({
          keyword: keyword.value,
          viewId: activeTab.value,
          poolId: poolId.value,
        });
        nextTick(() => loadList());
      }
    } catch (error) {
      // eslint-disable-next-line no-console
      console.error(error);
    }
  }

  handleSearchData.value = searchData;

  const filterConfigList = computed(
    () =>
      [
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
          title: t('customer.recycleReason'),
          dataIndex: 'reasonId',
          type: FieldTypeEnum.SELECT_MULTIPLE,
          selectProps: {
            options: reasonOptions.value,
          },
        },
        ...baseFilterConfigList,
      ] as FilterFormItem[]
  );

  const exportColumns = computed<ExportTableColumnItem[]>(() =>
    getExportColumns(propsRes.value.columns, customFieldsFilterConfig.value as FilterFormItem[], fieldList.value, true)
  );

  function handleFormCreateSaved(res: any) {
    if (leadPoolRow.value.id) {
      searchData(undefined, res.id);
    } else {
      searchData();
    }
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

  function handleOverviewRemove() {
    refreshOrRemoveItem(activeLead.value?.id || '', deleteExecute.value);
  }

  watch(
    () => tableRemoveRefreshSignal.value,
    (val) => {
      refreshOrRemoveItem(val.id, val.reload);
    }
  );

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
          poolId: poolId.value,
        });
        initTableViewChartParams(viewChartCallBack);
        crmTableRef.value?.setColumnSort(val);
      }
    }
  );

  async function init() {
    getLeadPoolOptions();
  }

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
      activeLead.value = {
        id: route.query.id as string,
        name: route.query.name as string,
      };
      poolId.value = route.query.poolId as string;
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
