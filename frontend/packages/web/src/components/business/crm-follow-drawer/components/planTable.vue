<template>
  <CrmCard hide-footer no-content-bottom-padding>
    <CrmTable
      ref="crmTableRef"
      v-model:checked-row-keys="checkedRowKeys"
      v-bind="propsRes"
      class="crm-plan-table"
      :not-show-table="activeShowType === 'timeline'"
      :hiddenBackToTop="activeShowType === 'timeline'"
      :action-config="actionConfig"
      :aggregate-values="aggregateValues"
      @aggregate-fields-change="setAggregateFields"
      @page-change="propsEvent.pageChange"
      @page-size-change="propsEvent.pageSizeChange"
      @sorter-change="handleSorterChange"
      @filter-change="handleFilterChange"
      @batch-action="handleBatchAction"
      @refresh="handleCurrentViewRefresh"
    >
      <template #actionLeft>
        <div class="flex items-center gap-[12px]">
          <n-button v-if="canCreate" type="primary" @click="handleAdd">
            {{ t('crmFollowRecord.writePlan') }}
          </n-button>
          <CrmImportButton
            v-if="
              !props.detailTabResourceId &&
              !props.readonly &&
              !props.hideCreate &&
              hasAnyPermission(['FOLLOW_PLAN:IMPORT'])
            "
            :api-type="FormDesignKeyEnum.FOLLOW_PLAN"
            :title="t('eventDrawer.plan')"
            @import-success="searchData"
          />
          <n-button
            v-if="!props.detailTabResourceId && hasAnyPermission(['FOLLOW_PLAN:EXPORT'])"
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
          :search-placeholder="t('common.searchByName')"
          :custom-fields-config-list="filterConfigList"
          :filter-config-list="customFieldsFilterConfig"
          @adv-search="handleAdvSearch"
          @keyword-search="searchByKeyword"
        />
        <n-tabs v-model:value="activeShowType" type="segment" size="large" class="show-type-tabs">
          <n-tab-pane name="table" class="hidden">
            <template #tab><CrmIcon type="iconicon_list" /></template>
          </n-tab-pane>
          <n-tab-pane name="timeline" class="hidden">
            <template #tab><CrmIcon type="iconicon_timeline" /></template>
          </n-tab-pane>
        </n-tabs>
      </template>
      <template #view>
        <CrmViewSelect
          v-if="!props.detailTabResourceId"
          v-model:active-tab="activeTab"
          :type="FormDesignKeyEnum.FOLLOW_PLAN"
          :custom-fields-config-list="filterConfigList"
          :filter-config-list="customFieldsFilterConfig"
          :advanced-original-form="advancedOriginalForm"
          @refresh-table-data="searchData"
          @generated-chart="handleGeneratedChart"
        />
      </template>
      <template v-if="activeShowType === 'timeline'" #other>
        <div class="flex-1">
          <n-spin v-if="timelineLoading && !timelineData.length" class="flex justify-center py-[32px]" />
          <FollowRecord
            v-else
            v-model:data="timelineData"
            :virtual-scroll-height="isFullScreen ? 'calc(100vh - 143px)' : 'calc(100vh - 289px)'"
            :get-description-fun="getDescriptionFun"
            key-field="id"
            :disabled-open-detail="false"
            :readonly="props.readonly"
            type="followPlan"
            :get-disabled-fun="() => !props.readonly"
            :empty-text="t('crmFollowRecord.noFollowPlan')"
            @reach-bottom="handleTimelineReachBottom"
            @change="changePlanStatus"
          >
            <template #titleLeft="{ item }">
              <CrmTag type="primary" theme="light"> {{ item.type }} </CrmTag>
            </template>
            <template #headerAction="{ item }">
              <div class="flex items-center gap-[4px]">
                <n-button type="primary" class="text-btn-primary" quaternary @click="handleDetail(item)">
                  {{ t('common.detail') }}
                </n-button>
                <n-button
                  v-if="canEdit && [CustomerFollowPlanStatusEnum.COMPLETED].includes(item.status) && !item.converted"
                  type="primary"
                  class="text-btn-primary"
                  quaternary
                  @click="handleConvert(item)"
                >
                  {{ t('common.convertPlanToRecord') }}
                </n-button>
                <n-button v-if="canEdit" type="primary" class="text-btn-primary" quaternary @click="handleEdit(item)">
                  {{ t('common.edit') }}
                </n-button>
                <n-button
                  v-if="canDelete"
                  type="error"
                  class="text-btn-error"
                  quaternary
                  @click="handleDelete(item.id)"
                >
                  {{ t('common.delete') }}
                </n-button>
              </div>
            </template>
            <template #createTime="{ descItem }">
              <div class="flex items-center gap-[8px]">
                {{ dayjs(descItem.value).format('YYYY-MM-DD HH:mm:ss') }}
              </div>
            </template>
            <template #updateTime="{ descItem }">
              <div class="flex items-center gap-[8px]">
                {{ dayjs(descItem.value).format('YYYY-MM-DD HH:mm:ss') }}
              </div>
            </template>
          </FollowRecord>
        </div>
      </template>
    </CrmTable>

    <CrmFormCreateDrawer
      v-model:visible="formDrawerVisible"
      :form-key="realFormKey"
      :source-id="realFollowSourceId"
      :need-init-detail="needInitDetail"
      :link-form-info="linkFormFieldMap"
      :link-form-key="linkFormKey"
      :link-scenario="linkScenario"
      :other-save-params="otherSaveParams"
      @saved="handleAfterSave"
    />
    <DetailDrawer
      v-model:show="showDetailDrawer"
      :form-key="FormDesignKeyEnum.FOLLOW_PLAN"
      :source-id="sourceId"
      :source-name="sourceName"
      :refresh-key="refreshKey"
      :detail="activeItem"
      :readonly="props.independentDetail ? false : props.readonly"
      @delete="handleDelete(sourceId)"
      @edit="handleEdit(activeItem)"
      @convert="(detail) => handleConvert(detail)"
      @detail-init="handleDetailInit"
      @count-change="handleCommentCountChange"
      @status-change="handleDetailStatusChange"
    />
    <CustomerOverviewDrawer
      v-model:show="showCustomerDrawer"
      :source-id="customerId"
      @refresh="handleRefresh"
      @saved="handleRefresh"
      @deleted="handleRefresh"
    />
    <OptOverviewDrawer
      v-model:show="showOpportunityDrawer"
      :detail="activeOpportunity"
      @refresh="handleRefresh"
      @remove="handleRefresh"
      @open-customer-drawer="handleShowCustomerDrawer"
    />
    <LeadOverviewDrawer
      v-model:show="showLeadDrawer"
      :detail="activeLead"
      @refresh="handleRefresh"
      @saved="handleRefresh"
      @remove="handleRefresh"
      @open-customer-drawer="handleShowCustomerDrawer"
    />
    <OpenSeaOverviewDrawer
      v-model:show="showOpenSeaDrawer"
      :source-id="customerId"
      :pool-id="poolId"
      :hidden-columns="[]"
      @change="handleRefresh"
    />
    <LeadPoolOverviewDrawer
      v-model:show="showLeadPoolDrawer"
      :detail="activeLeadPool"
      :pool-id="poolId"
      :hidden-columns="[]"
      @refresh="handleRefresh"
      @remove="handleRefresh"
    />
  </CrmCard>
  <CrmTableExportModal
    v-model:show="showExportModal"
    :params="exportParams"
    :export-columns="exportColumns"
    :is-export-all="isExportAll"
    type="followPlan"
    @create-success="handleExportCreateSuccess"
  />
</template>

<script setup lang="ts">
  import { useRoute } from 'vue-router';
  import { DataTableRowKey, NButton, NSpin, NTabPane, NTabs, useMessage } from 'naive-ui';
  import dayjs from 'dayjs';

  import { CustomerFollowPlanStatusEnum } from '@lib/shared/enums/customerEnum';
  import { FieldTypeEnum, FormDesignKeyEnum, FormLinkScenarioEnum } from '@lib/shared/enums/formDesignEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import useLocale from '@lib/shared/locale/useLocale';
  import { transformData } from '@lib/shared/method/formCreate';
  import type { ExportTableColumnItem, FilterConditionItem, SortParams } from '@lib/shared/models/common';
  import type { StatusTagKey } from '@lib/shared/models/customer';
  import { FormDetailTabQuery } from '@lib/shared/models/system/module';

  import { EQUAL, NOT_EQUAL } from '@/components/pure/crm-advance-filter/index';
  import CrmAdvanceFilter from '@/components/pure/crm-advance-filter/index.vue';
  import { FilterForm, FilterFormItem, FilterResult } from '@/components/pure/crm-advance-filter/type';
  import CrmCard from '@/components/pure/crm-card/index.vue';
  import type { Description } from '@/components/pure/crm-detail-card/index.vue';
  import type { ActionsItem } from '@/components/pure/crm-more-action/type';
  import CrmNameTooltip from '@/components/pure/crm-name-tooltip/index.vue';
  import CrmTable from '@/components/pure/crm-table/index.vue';
  import { BatchActionConfig } from '@/components/pure/crm-table/type';
  import CrmTableButton from '@/components/pure/crm-table-button/index.vue';
  import CrmTag from '@/components/pure/crm-tag/index.vue';
  import { useAiListContext } from '@/components/business/ai-chat/composables/useAiPageContext';
  import { descriptionList } from '@/components/business/crm-follow-detail/config';
  import FollowRecord from '@/components/business/crm-follow-detail/followRecord.vue';
  import StatusTagSelect from '@/components/business/crm-follow-detail/statusTagSelect.vue';
  import { getFormListApiMap } from '@/components/business/crm-form-create/config';
  import CrmFormCreateDrawer from '@/components/business/crm-form-create-drawer/index.vue';
  import CrmImportButton from '@/components/business/crm-import-button/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import CrmTableExportModal from '@/components/business/crm-table-export-modal/index.vue';
  import CrmViewSelect from '@/components/business/crm-view-select/index.vue';
  import DetailDrawer from './detailDrawer.vue';
  import CustomerOverviewDrawer from '@/views/customer/components/customerOverviewDrawer.vue';
  import OpenSeaOverviewDrawer from '@/views/customer/components/openSeaOverviewDrawer.vue';
  import LeadOverviewDrawer from '@/views/leadManagement/lead/components/leadOverviewDrawer.vue';
  import LeadPoolOverviewDrawer from '@/views/leadManagement/leadPool/components/leadPoolOverviewDrawer.vue';
  import OptOverviewDrawer from '@/views/opportunity/components/optOverviewDrawer.vue';

  import { deleteFollowPlan, getFollowPlanDetail, getFollowPlanStatistic, updateFollowPlanStatus } from '@/api/modules';
  import { followPlanStatus } from '@/config/follow';
  import { baseFilterConfigList } from '@/config/lead';
  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import useFormCreateTable from '@/hooks/useFormCreateTable';
  import useLocalForage from '@/hooks/useLocalForage';
  import useModal from '@/hooks/useModal';
  import { useRelatedDataListener, useRelatedTableChanges } from '@/hooks/useRelatedDataRefresh';
  import { getExportColumns, splitFollowResourceNameColumns } from '@/utils/export';
  import { hasAnyPermission } from '@/utils/permission';

  const props = defineProps<{
    readonly?: boolean;
    hideCreate?: boolean;
    independentDetail?: boolean;
    detailTabResourceId?: string;
    detailTabQuery?: FormDetailTabQuery;
    detailTabPageFormId?: string;
    tableKey?: string;
    hideOperationColumn?: boolean;
  }>();

  const { t } = useI18n();
  const route = useRoute();
  const Message = useMessage();
  const { currentLocale } = useLocale(Message.loading);
  const { setItem, getItem } = useLocalForage();
  const { openModal } = useModal();

  const checkedRowKeys = ref<DataTableRowKey[]>([]);
  const isExportAll = ref(false);
  const actionConfig: BatchActionConfig = {
    baseAction: [
      {
        label: t('common.exportChecked'),
        key: 'exportChecked',
        permission: ['FOLLOW_PLAN:EXPORT'],
      },
    ],
  };

  const activeTab = ref('');

  const keyword = ref('');

  const filterConfigList = computed<FilterFormItem[]>(() => {
    return [
      {
        title: t('opportunity.department'),
        dataIndex: 'departmentId',
        type: FieldTypeEnum.TREE_SELECT,
        treeSelectProps: {
          labelField: 'name',
          keyField: 'id',
          multiple: true,
          clearFilterAfterSelect: false,
          checkable: true,
          showContainChildModule: true,
          type: 'department',
        },
      },
      {
        dataIndex: 'phone',
        title: t('common.phoneNumber'),
        type: FieldTypeEnum.PHONE,
      },
      {
        title: t('common.status'),
        dataIndex: 'status',
        type: FieldTypeEnum.SELECT_MULTIPLE,
        selectProps: {
          options: followPlanStatus.value,
        },
      },
      {
        title: t('eventDrawer.record.converted'),
        type: FieldTypeEnum.SELECT,
        dataIndex: 'converted',
        operatorOption: [EQUAL, NOT_EQUAL],
        selectProps: {
          options: [
            { value: true, label: t('common.yes') },
            { value: 'false', label: t('common.no') },
          ],
        },
      },
      ...baseFilterConfigList,
    ] as FilterFormItem[];
  });

  const tableRefreshId = ref(0);
  function handleRefresh() {
    checkedRowKeys.value = [];
    tableRefreshId.value += 1;
  }

  async function changePlanStatus(item: any, status: StatusTagKey) {
    try {
      await updateFollowPlanStatus({
        id: item.id,
        status,
      });
      item.status = status;
      Message.success(t('common.operationSuccess'));
      tableRefreshId.value += 1;
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  const refreshKey = ref(0);
  const sourceId = ref('');
  const sourceName = ref('');
  const showDetailDrawer = ref(false);
  const activeItem = ref<any>();
  const canRead = computed(() => hasAnyPermission(['FOLLOW_PLAN:READ']));
  const canManage = (permission: string) => !props.readonly && canRead.value && hasAnyPermission([permission]);
  const canCreate = computed(() => !props.hideCreate && canManage('FOLLOW_PLAN:ADD'));
  const canEdit = computed(() => canManage('FOLLOW_PLAN:UPDATE'));
  const canDelete = computed(() => canManage('FOLLOW_PLAN:DELETE'));

  function handleDetailStatusChange(status: StatusTagKey) {
    if (activeItem.value) {
      changePlanStatus(activeItem.value, status);
    }
  }

  const showCustomerDrawer = ref(false);
  const showOpportunityDrawer = ref(false);
  const showLeadDrawer = ref(false);
  const showOpenSeaDrawer = ref(false);
  const showLeadPoolDrawer = ref(false);
  const customerId = ref('');
  const poolId = ref('');
  const activeOpportunity = ref();
  const activeLead = ref();
  const activeLeadPool = ref();
  function handleShowCustomerDrawer(params: { customerId: string; inCustomerPool: boolean; poolId: string }) {
    customerId.value = params.customerId;
    if (params.inCustomerPool) {
      poolId.value = params.poolId;
      showOpenSeaDrawer.value = true;
    } else {
      showCustomerDrawer.value = true;
    }
  }
  function openCustomerDrawer(row: any) {
    customerId.value = row.customerId;
    if (row.poolId) {
      poolId.value = row.poolId;
      showOpenSeaDrawer.value = true;
    } else {
      showCustomerDrawer.value = true;
    }
  }
  function openSourceDrawer(row: any) {
    if (row.resourceType === 'CLUE') {
      if (row.poolId) {
        poolId.value = row.poolId;
        activeLeadPool.value = { id: row.clueId, name: row.clueName };
        showLeadPoolDrawer.value = true;
      } else {
        activeLead.value = { id: row.clueId, name: row.clueName };
        showLeadDrawer.value = true;
      }
    } else {
      openCustomerDrawer(row);
    }
  }
  function openOpportunityDrawer(row: any) {
    activeOpportunity.value = { id: row.opportunityId, name: row.opportunityName };
    showOpportunityDrawer.value = true;
  }

  function handleDetail(row: any) {
    sourceId.value = row.id;
    activeItem.value = row;
    sourceName.value = row.resourceType === 'CLUE' ? row.clueName : row.customerName;
    showDetailDrawer.value = true;
  }

  // 删除
  async function handleDelete(id: string) {
    openModal({
      type: 'error',
      title: t('common.deleteConfirm'),
      positiveText: t('common.confirmDelete'),
      content: t('common.deleteConfirmContent'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await deleteFollowPlan(id);
          checkedRowKeys.value = checkedRowKeys.value.filter((key) => key !== id);
          Message.success(t('common.deleteSuccess'));
          tableRefreshId.value += 1;
          if (showDetailDrawer.value) {
            showDetailDrawer.value = false;
          }
        } catch (error) {
          // eslint-disable-next-line no-console
          console.log(error);
        }
      },
    });
  }

  const formDrawerVisible = ref(false);
  const otherSaveParams = ref<{ converted?: boolean; sourcePlanId?: string }>({});
  const realFollowSourceId = ref<string | undefined>('');

  const followFormKeyMap = {
    [FormDesignKeyEnum.CUSTOMER]: {
      followRecord: FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER,
      followPlan: FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER,
    },
    [FormDesignKeyEnum.BUSINESS]: {
      followRecord: FormDesignKeyEnum.FOLLOW_RECORD_BUSINESS,
      followPlan: FormDesignKeyEnum.FOLLOW_PLAN_BUSINESS,
    },
    [FormDesignKeyEnum.LEAD]: {
      followRecord: FormDesignKeyEnum.FOLLOW_RECORD_LEAD,
      followPlan: FormDesignKeyEnum.FOLLOW_PLAN_LEAD,
    },
  } as const;

  const realFormKey = ref<FormDesignKeyEnum>(FormDesignKeyEnum.FOLLOW_PLAN_BUSINESS);
  function getApiKey(item: any) {
    if (item.clueId?.length || item.resourceType === 'CLUE') {
      return FormDesignKeyEnum.LEAD;
    }
    if (item.opportunityId?.length && item.customerId?.length) {
      return FormDesignKeyEnum.BUSINESS;
    }
    return FormDesignKeyEnum.CUSTOMER;
  }

  const linkScenario = FormLinkScenarioEnum.PLAN_TO_RECORD;

  const needInitDetail = ref(false);
  const linkFormKey = ref(FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER);

  function handleAdd() {
    otherSaveParams.value = { converted: false };
    realFollowSourceId.value = '';
    realFormKey.value = FormDesignKeyEnum.FOLLOW_PLAN;
    needInitDetail.value = false;
    formDrawerVisible.value = true;
  }

  const { initFormDetail, initFormConfig, linkFormFieldMap } = useFormCreateApi({
    formKey: linkFormKey,
    sourceId: computed(() => otherSaveParams.value.sourcePlanId),
  });

  function handleEdit(item: any) {
    otherSaveParams.value = { converted: item.converted };
    realFormKey.value =
      followFormKeyMap[getApiKey(item) as keyof typeof followFormKeyMap]?.followPlan ?? realFormKey.value;
    realFollowSourceId.value = item.id;
    needInitDetail.value = true;
    formDrawerVisible.value = true;
  }

  async function handleConvert(item: any) {
    if (![CustomerFollowPlanStatusEnum.COMPLETED].includes(item.status) || item.converted) {
      return;
    }
    otherSaveParams.value = { sourcePlanId: item.id };
    realFollowSourceId.value = '';
    realFormKey.value =
      followFormKeyMap[getApiKey(item) as keyof typeof followFormKeyMap]?.followRecord ?? realFormKey.value;
    needInitDetail.value = false;
    await initFormConfig();
    await initFormDetail(false, true);
    formDrawerVisible.value = true;
  }

  function handleActionSelect(row: any, actionKey: string) {
    switch (actionKey) {
      case 'detail':
        handleDetail(row);
        break;
      case 'delete':
        handleDelete(row.id);
        break;
      case 'edit':
        handleEdit(row);
        break;
      case 'convert':
        handleConvert(row);
        break;
      default:
        break;
    }
  }

  function getOperationActions(row: any) {
    const showConvert =
      canEdit.value && [CustomerFollowPlanStatusEnum.COMPLETED].includes(row.status) && !row.converted;
    const actions: ActionsItem[] = [
      ...(canRead.value ? [{ label: t('common.detail'), key: 'detail' }] : []),
      ...(canEdit.value ? [{ label: t('common.edit'), key: 'edit' }] : []),
      ...(canDelete.value ? [{ label: t('common.delete'), key: 'delete' }] : []),
      ...(showConvert ? [{ label: t('common.convertPlanToRecord'), key: 'convert' }] : []),
    ];
    const maxVisibleActions = 3;
    const visibleActionCount = maxVisibleActions - 1;
    const moreList = actions.slice(visibleActionCount);
    const groupList = actions.slice(0, visibleActionCount);
    if (moreList.length === 1) {
      groupList.push(...moreList);
    } else if (moreList.length > 1) {
      groupList.push({ label: 'more', key: 'more', slotName: 'more' });
    }

    return {
      groupList,
      moreList: moreList.length > 1 ? moreList : [],
    };
  }

  // 可编辑但不可删除时，已完成的计划会直接展示较长的 Transfer record。
  const showTransferRecord = canEdit.value && !canDelete.value;
  const operationWidth = showTransferRecord ? { en: 215, zh: 165 } : { en: 160, zh: 150 };

  const {
    useTableRes,
    useListAggregate,
    customFieldsFilterConfig,
    fieldList: tableFieldList,
  } = await useFormCreateTable({
    formKey: FormDesignKeyEnum.FOLLOW_PLAN,
    containerClass: '.crm-plan-table',
    readonly: props.readonly,
    detailTabResourceId: props.detailTabResourceId,
    detailTabPageFormId: props.detailTabPageFormId,
    detailTabQuery: props.detailTabQuery,
    tableKey: props.tableKey,
    hideOperationColumn: props.hideOperationColumn,
    permission: ['FOLLOW_PLAN:EXPORT'],
    operationColumn: {
      key: 'operation',
      width: currentLocale.value === 'en-US' ? operationWidth.en : operationWidth.zh,
      fixed: 'right',
      render: (row: any) => {
        const operation = getOperationActions(row);
        return h(CrmOperationButton, {
          groupList: operation.groupList,
          moreList: operation.moreList,
          onSelect: (key: string) => handleActionSelect(row, key),
        });
      },
    },
    specialRender: {
      name: (row: any) => {
        return h(
          CrmTableButton,
          {
            onClick: () => openSourceDrawer(row),
          },
          {
            default: () => (row.resourceType === 'CLUE' ? row.clueName : row.customerName),
            trigger: () => (row.resourceType === 'CLUE' ? row.clueName : row.customerName),
          }
        );
      },
      customerName: (row: any) =>
        h(CrmTableButton, { onClick: () => openCustomerDrawer(row) }, { default: () => row.customerName }),
      opportunityId: (row: any) =>
        hasAnyPermission(['OPPORTUNITY_MANAGEMENT:READ']) && row.opportunityName
          ? h(
              CrmTableButton,
              { onClick: () => openOpportunityDrawer(row) },
              { default: () => row.opportunityName, trigger: () => row.opportunityName }
            )
          : h(CrmNameTooltip, { text: row.opportunityName }),
      status: (row: any) => {
        return h(StatusTagSelect, {
          'status': row.status,
          'disabled': !!row.converted || !canEdit.value,
          'onUpdate:status': (status) => {
            changePlanStatus(row, status as StatusTagKey);
          },
        });
      },
    },
  });
  const { propsRes, propsEvent, tableQueryParams, loadList, setLoadListParams, setAdvanceFilter } = useTableRes;

  const { aggregateValues, setAggregateFields } = useListAggregate(getFollowPlanStatistic);

  const showExportModal = ref(false);

  function handleBatchAction(item: ActionsItem) {
    if (item.key === 'exportChecked') {
      isExportAll.value = false;
      showExportModal.value = true;
    }
  }

  const exportParams = computed(() => ({
    ...tableQueryParams.value,
    ids: checkedRowKeys.value,
  }));
  const exportColumns = computed<ExportTableColumnItem[]>(() =>
    // 列表合并展示客户名称、公司名称, 导出仍按两个字段处理
    splitFollowResourceNameColumns(
      getExportColumns(
        propsRes.value.columns,
        customFieldsFilterConfig.value as FilterFormItem[],
        tableFieldList.value,
        true
      ),
      tableFieldList.value
    )
  );

  function handleExportAllClick() {
    isExportAll.value = true;
    showExportModal.value = true;
  }

  function handleExportCreateSuccess() {
    checkedRowKeys.value = [];
  }

  const timelineData = ref<any[]>([]);
  const timelineLoading = ref(false);
  const timelinePagination = reactive({ current: 0, total: 0, pageSize: 0 });
  let timelineRequestId = 0;
  let useTableResultAsTimelineFirstPage = false;
  let hasTableLoadedOnce = false;
  const activeShowType = ref<'table' | 'timeline'>();
  const advancedOriginalForm = ref<FilterForm | undefined>();
  useAiListContext(
    'followPlan',
    () => !props.detailTabResourceId,
    () => (activeShowType.value === 'timeline' ? [] : checkedRowKeys.value),
    useTableRes,
    advancedOriginalForm
  );

  function syncTimelineWithTableResult() {
    timelineRequestId += 1;
    timelineData.value = propsRes.value.data.map((item) => ({ ...item }));
    timelinePagination.current = propsRes.value.crmPagination?.page ?? 1;
    timelinePagination.total = propsRes.value.crmPagination?.itemCount ?? 0;
    timelinePagination.pageSize = propsRes.value.crmPagination?.pageSize ?? 0;
    timelineLoading.value = false;
    useTableResultAsTimelineFirstPage = false;
  }

  async function loadTimelineData(reset = false) {
    if (!reset && timelineLoading.value) {
      return;
    }

    const requestId = ++timelineRequestId;
    const current = reset ? 1 : timelinePagination.current + 1;
    if (reset) {
      timelineData.value = [];
      timelinePagination.current = 0;
      timelinePagination.total = 0;
      timelinePagination.pageSize = 0;
    }

    timelineLoading.value = true;
    try {
      const response = await getFormListApiMap[FormDesignKeyEnum.FOLLOW_PLAN]!({
        ...tableQueryParams.value,
        current,
        pageSize: tableQueryParams.value.pageSize ?? propsRes.value.crmPagination?.pageSize,
      });
      if (requestId !== timelineRequestId) {
        return;
      }

      const data = response.list.map((item: any) => {
        if (item.updateTime) item.updateTime = dayjs(item.updateTime).format('YYYY-MM-DD HH:mm:ss');
        if (item.createTime) item.createTime = dayjs(item.createTime).format('YYYY-MM-DD HH:mm:ss');
        return transformData({ item, originalData: response, fields: tableFieldList.value });
      });
      timelineData.value = reset
        ? data
        : [
            ...timelineData.value,
            ...data.filter((item) => !timelineData.value.some((dataItem) => dataItem.id === item.id)),
          ];
      timelinePagination.current = response.current;
      timelinePagination.total = response.total;
      timelinePagination.pageSize = response.pageSize;
    } finally {
      if (requestId === timelineRequestId) {
        timelineLoading.value = false;
      }
    }
  }

  function refreshTimeline() {
    if (activeShowType.value === 'timeline') {
      useTableResultAsTimelineFirstPage = true;
      timelineLoading.value = true;
      if (!propsRes.value.loading) {
        syncTimelineWithTableResult();
      }
    }
  }

  function handleTimelineReachBottom() {
    if (
      !timelineLoading.value &&
      timelinePagination.pageSize > 0 &&
      timelinePagination.total > timelinePagination.current * timelinePagination.pageSize
    ) {
      loadTimelineData();
    }
  }
  const crmTableRef = ref<InstanceType<typeof CrmTable>>();
  const isFullScreen = computed(() => crmTableRef.value?.isFullScreen);
  const isAdvancedSearchMode = ref(false);
  async function handleAdvSearch(filter: FilterResult, isAdvancedMode: boolean, originalForm?: FilterForm) {
    keyword.value = '';
    advancedOriginalForm.value = originalForm;
    isAdvancedSearchMode.value = isAdvancedMode;
    setAdvanceFilter(filter);
    await loadList();
    refreshTimeline();
    crmTableRef.value?.scrollTo({ top: 0 });
  }

  async function searchData(_keyword?: string) {
    setLoadListParams({
      keyword: _keyword ?? keyword.value,
      ...(props.detailTabResourceId ? {} : { viewId: activeTab.value }),
    });
    await loadList();
    refreshTimeline();
    crmTableRef.value?.scrollTo({ top: 0 });
  }

  async function handleCurrentViewRefresh() {
    if (activeShowType.value === 'timeline') {
      await loadTimelineData(true);
      return;
    }
    await searchData();
  }

  function handleDetailInit(detail?: Record<string, any>) {
    if (activeItem.value && typeof detail?.converted === 'boolean' && detail.id === activeItem.value.id) {
      activeItem.value.status = detail.status;
      activeItem.value.converted = detail.converted;
    }
    const commentCount = detail?.commentCount;
    if (!activeItem.value || typeof commentCount !== 'number') {
      return;
    }

    activeItem.value.commentCount = commentCount;
  }

  function handleCommentCountChange(commentCount: number) {
    if (activeItem.value) {
      activeItem.value.commentCount = commentCount;
    }
  }

  const tableAdvanceFilterRef = ref<InstanceType<typeof CrmAdvanceFilter>>();
  async function handleGeneratedChart(res: FilterResult, form: FilterForm) {
    advancedOriginalForm.value = form;
    setAdvanceFilter(res);
    tableAdvanceFilterRef.value?.initFormModal(form, true);
    await searchData();
  }

  function searchByKeyword(val: string) {
    keyword.value = val;
    nextTick(() => {
      searchData();
    });
  }

  watch(
    () => activeTab.value,
    async (viewId) => {
      if (viewId) {
        setLoadListParams({
          keyword: keyword.value,
          viewId,
        });
        crmTableRef.value?.setColumnSort(viewId);
      } else {
        await searchData();
      }
    }
  );

  watch(
    () => tableRefreshId.value,
    async () => {
      await searchData();
    }
  );

  watch(
    () => propsRes.value.loading,
    (loading, previousLoading) => {
      if (!loading && previousLoading) {
        hasTableLoadedOnce = true;
        if (useTableResultAsTimelineFirstPage && activeShowType.value === 'timeline') {
          syncTimelineWithTableResult();
        }
      }
    }
  );

  watch(
    () => activeShowType.value,
    async (val) => {
      if (val) {
        await setItem(`plan-active-show-type`, activeShowType.value as 'table' | 'timeline');
      }
      if (val === 'timeline') {
        if (useTableResultAsTimelineFirstPage) {
          timelineLoading.value = true;
          if (hasTableLoadedOnce && !propsRes.value.loading) {
            syncTimelineWithTableResult();
          }
          return;
        }
        await loadTimelineData(true);
      }
    }
  );
  onMounted(async () => {
    if (props.detailTabResourceId) {
      activeShowType.value = 'table';
      searchData();
      return;
    }
    const routeId = typeof route.query.id === 'string' ? route.query.id : '';
    if (routeId) {
      activeShowType.value = 'table';
      searchData();
      try {
        const detail = await getFollowPlanDetail(routeId);
        if (detail) handleDetail(detail);
      } catch (error) {
        // eslint-disable-next-line no-console
        console.error(error);
      }
      return;
    }
    const showType = (await getItem<'timeline' | 'table'>(`plan-active-show-type`)) ?? 'table';
    useTableResultAsTimelineFirstPage = showType === 'timeline';
    activeShowType.value = showType;
  });

  function getDescriptionFun(item: any) {
    const isLead = item.resourceType === 'CLUE' && item.clueId?.length;
    const customerNameKey = isLead ? 'clueName' : 'customerName';
    let lastDescriptionList = [
      ...[
        {
          key: customerNameKey,
          label: isLead ? t('crmFollowRecord.companyName') : t('opportunity.customerName'),
          value: customerNameKey,
        },
      ],
      ...descriptionList,
    ];

    if (isLead) {
      lastDescriptionList = lastDescriptionList.filter((e) => !['contactName', 'phone'].includes(e.key));
    }

    return (lastDescriptionList.map((desc: Description) => ({
      ...desc,
      value: item[desc.key as keyof any],
    })) || []) as Description[];
  }

  async function handleSorterChange(sortObj: SortParams) {
    await propsEvent.value.sorterChange(sortObj);
    await refreshTimeline();
  }

  async function handleFilterChange(filters: FilterConditionItem[]) {
    await propsEvent.value.filterChange(filters);
    await refreshTimeline();
  }

  function handleAfterSave() {
    if (otherSaveParams.value.sourcePlanId) {
      otherSaveParams.value = {};
      formDrawerVisible.value = false;
      showDetailDrawer.value = false;
    }
    if (showDetailDrawer.value) {
      refreshKey.value += 1;
    }
    tableRefreshId.value += 1;
  }
  useRelatedTableChanges(props, [() => tableRefreshId.value]);
  useRelatedDataListener((formId) => {
    if (formId !== FormDesignKeyEnum.FOLLOW_PLAN) return;
    if (showDetailDrawer.value) refreshKey.value += 1;
    // 表格由 useFormCreateTable 重载，时间轴复用同一次请求。
    nextTick(refreshTimeline);
  });
</script>

<style lang="less" scoped>
  .show-type-tabs {
    :deep(.n-tabs-tab) {
      padding: 6px;
    }
  }
</style>
