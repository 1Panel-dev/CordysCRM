<template>
  <CrmCard hide-footer no-content-bottom-padding :special-height="props.specialHeight">
    <CrmTable
      ref="crmTableRef"
      v-model:checked-row-keys="checkedRowKeys"
      v-bind="propsRes"
      :aggregate-values="canAggregate ? aggregateValues : undefined"
      class="crm-contact-table"
      :not-show-table-filter="isAdvancedSearchMode"
      :action-config="props.readonly ? undefined : actionConfig"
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
        <CrmSearchInput
          v-if="props.sourceId"
          v-model:value="keyword"
          class="!w-[240px]"
          :placeholder="t('common.searchByNamePhone')"
          @search="searchData"
        />
      </template>
      <template #actionLeft>
        <div v-if="!props.readonly" class="flex items-center gap-[12px]">
          <n-button
            v-if="!props.hideCreate"
            v-permission="['CUSTOMER_MANAGEMENT_CONTACT:ADD']"
            type="primary"
            @click="handleCreate"
          >
            {{ t('overviewDrawer.addContract') }}
          </n-button>
          <CrmImportButton
            v-if="hasAnyPermission(['CUSTOMER_MANAGEMENT_CONTACT:IMPORT']) && !props.sourceId && !props.hideCreate"
            :api-type="FormDesignKeyEnum.CONTACT"
            :title="t('customer.contact')"
            @import-success="() => searchData()"
          />
          <n-button
            v-if="!props.detailTabResourceId && !props.sourceId"
            v-permission="['CUSTOMER_MANAGEMENT_CONTACT:EXPORT']"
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
        <CrmSearchInput
          v-if="props.sourceId"
          v-model:value="keyword"
          class="!w-[240px]"
          :placeholder="t('common.searchByNamePhone')"
          @search="searchData"
        />
        <CrmAdvanceFilter
          v-if="!props.hiddenAdvanceFilter && !props.sourceId"
          ref="tableAdvanceFilterRef"
          v-model:keyword="keyword"
          :custom-fields-config-list="customFieldsFilterConfig"
          :filter-config-list="filterConfigList"
          :search-placeholder="t('common.searchByNamePhone')"
          @adv-search="handleAdvSearch"
          @keyword-search="searchData"
        />
      </template>
      <template #view>
        <CrmViewSelect
          v-if="props.formKey === FormDesignKeyEnum.CONTACT && !props.detailTabResourceId"
          v-model:active-tab="activeTab"
          :type="FormDesignKeyEnum.CONTACT"
          :custom-fields-config-list="customFieldsFilterConfig"
          :filter-config-list="filterConfigList"
          :advanced-original-form="advancedOriginalForm"
          :route-name="CustomerRouteEnum.CUSTOMER_CONTACT"
          @refresh-table-data="searchData"
          @generated-chart="handleGeneratedChart"
        />
      </template>
    </CrmTable>
    <CrmFormCreateDrawer
      v-model:visible="formCreateDrawerVisible"
      :form-key="FormDesignKeyEnum.CONTACT"
      :source-id="activeContactId"
      :need-init-detail="needInitDetail"
      :initial-source-name="props.initialSourceName"
      @saved="handleFormCreateSaved"
    />
    <ContactDetailDrawer
      v-if="detailDrawerVisible"
      v-model:visible="detailDrawerVisible"
      :source-id="activeContactId"
      :readonly="props.readonly && !props.independentDetail"
      @edit="handleDetailEdit"
    />
    <!-- 停用 -->
    <CrmModal
      v-model:show="deactivateModalVisible"
      size="small"
      :ok-loading="deactivateLoading"
      :positive-text="t('common.deactivate')"
      @confirm="handleDeactivate"
    >
      <template #title>
        <div class="flex gap-[4px] overflow-hidden">
          <div class="text-[var(--text-n1)]">{{ t('common.deactivationReason') }}</div>
          <div class="flex text-[var(--text-n4)]">
            (
            <div class="one-line-text max-w-[300px]">{{ activeContactName }}</div>
            )
          </div>
        </div>
      </template>
      <n-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-placement="left"
        label-width="auto"
        require-mark-placement="right"
      >
        <n-form-item path="reason" :label="t('common.deactivationReason')">
          <n-input
            v-model:value="form.reason"
            type="textarea"
            :placeholder="t('common.pleaseInput')"
            allow-clear
            maxlength="200"
            show-count
          />
        </n-form-item>
      </n-form>
    </CrmModal>

    <CrmTableExportModal
      v-model:show="showExportModal"
      :params="exportParams"
      :export-columns="exportColumns"
      :is-export-all="isExportAll"
      type="contact"
      @create-success="handleExportCreateSuccess"
    />

    <CrmBatchEditModal
      v-model:visible="showEditModal"
      v-model:field-list="editFieldList"
      :ids="checkedRowKeys"
      :form-key="FormDesignKeyEnum.CUSTOMER_CONTACT"
      @refresh="handleRefresh"
    />
    <BatchOperationResultModal
      v-model:visible="showDeleteResult"
      :result="deleteResult"
      :name="t('common.batchDelete')"
    />
  </CrmCard>
</template>

<script setup lang="ts">
  import { useRouter } from 'vue-router';
  import {
    DataTableRowKey,
    FormInst,
    FormRules,
    NButton,
    NForm,
    NFormItem,
    NInput,
    NSwitch,
    useMessage,
  } from 'naive-ui';
  import { cloneDeep } from 'lodash-es';

  import { FieldTypeEnum, FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import useLocale from '@lib/shared/locale/useLocale';
  import { characterLimit } from '@lib/shared/method';
  import { ExportTableColumnItem } from '@lib/shared/models/common';
  import type { CustomerContractListItem } from '@lib/shared/models/customer';
  import type { BatchOperationResult } from '@lib/shared/models/opportunity';
  import { FormDetailTabQuery } from '@lib/shared/models/system/module';

  import CrmAdvanceFilter from '@/components/pure/crm-advance-filter/index.vue';
  import { FilterForm, FilterFormItem, FilterResult } from '@/components/pure/crm-advance-filter/type';
  import CrmCard from '@/components/pure/crm-card/index.vue';
  import CrmModal from '@/components/pure/crm-modal/index.vue';
  import type { ActionsItem } from '@/components/pure/crm-more-action/type';
  import CrmNameTooltip from '@/components/pure/crm-name-tooltip/index.vue';
  import CrmSearchInput from '@/components/pure/crm-search-input/index.vue';
  import CrmTable from '@/components/pure/crm-table/index.vue';
  import { BatchActionConfig } from '@/components/pure/crm-table/type';
  import CrmTableButton from '@/components/pure/crm-table-button/index.vue';
  import { useAiListContext } from '@/components/business/ai-chat/composables/useAiPageContext';
  import BatchOperationResultModal from '@/components/business/crm-batch-edit-modal/components/batchOperationResultModal.vue';
  import CrmBatchEditModal from '@/components/business/crm-batch-edit-modal/index.vue';
  import CrmFormCreateDrawer from '@/components/business/crm-form-create-drawer/index.vue';
  import CrmImportButton from '@/components/business/crm-import-button/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import CrmTableExportModal from '@/components/business/crm-table-export-modal/index.vue';
  import CrmViewSelect from '@/components/business/crm-view-select/index.vue';
  import ContactDetailDrawer from '@/views/customer/components/contactDetailDrawer.vue';

  import {
    batchDeleteCustomerContact,
    checkOpportunity,
    deleteCustomerContact,
    disableCustomerContact,
    enableCustomerContact,
    getCustomerContactStatistic,
  } from '@/api/modules';
  import { getModuleFilterConfigList } from '@/config/messageFilterConfig';
  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import useFormCreateTable from '@/hooks/useFormCreateTable';
  import useModal from '@/hooks/useModal';
  import { useRelatedTableChanges } from '@/hooks/useRelatedDataRefresh';
  import useTableAggregate from '@/hooks/useTableAggregate';
  import useViewChartParams, { STORAGE_VIEW_CHART_KEY, ViewChartResult } from '@/hooks/useViewChartParams';
  import { getExportColumns } from '@/utils/export';
  import { hasAnyPermission } from '@/utils/permission';

  import { AppRouteEnum, CustomerRouteEnum } from '@/enums/routeEnum';

  const props = defineProps<{
    sourceId?: string;
    refreshKey?: number;
    initialSourceName?: string;
    readonly?: boolean;
    hideCreate?: boolean;
    independentDetail?: boolean;
    formKey:
      | FormDesignKeyEnum.CONTACT
      | FormDesignKeyEnum.CUSTOMER_CONTACT
      | FormDesignKeyEnum.BUSINESS_CONTACT
      | FormDesignKeyEnum.SEARCH_ADVANCED_CONTACT;
    specialHeight?: number;
    hiddenAdvanceFilter?: boolean;
    hiddenTotal?: boolean;
    parentFormId?: string;
    parentResourceId?: string;
    detailTabResourceId?: string;
    detailTabQuery?: FormDetailTabQuery;
    detailTabPageFormId?: string;
    tableKey?: string;
    hideOperationColumn?: boolean;
  }>();

  const emit = defineEmits<{
    (e: 'init', val: { filterConfigList: FilterFormItem[]; customFieldsFilterConfig: FilterFormItem[] }): void;
  }>();

  const Message = useMessage();
  const { currentLocale } = useLocale(Message.loading);
  const { openModal } = useModal();
  const { t } = useI18n();
  const router = useRouter();

  const keyword = ref('');
  const formCreateDrawerVisible = ref(false);
  const detailDrawerVisible = ref(false);
  const activeContactId = ref('');
  const activeContactName = ref('');
  const needInitDetail = ref(false);
  const tableRefreshId = ref(0);
  const tableRemoveRefreshId = ref('');
  const tableItemRefreshId = ref('');

  const activeTab = ref();

  const operationGroupList: ActionsItem[] = [
    {
      label: t('common.edit'),
      key: 'edit',
      permission: ['CUSTOMER_MANAGEMENT_CONTACT:UPDATE'],
    },
    {
      label: t('common.delete'),
      key: 'delete',
      permission: ['CUSTOMER_MANAGEMENT_CONTACT:DELETE'],
    },
  ];

  const actionConfig = computed<BatchActionConfig>(() => ({
    baseAction: !props.sourceId
      ? [
          {
            label: t('common.exportChecked'),
            key: 'exportChecked',
            permission: ['CUSTOMER_MANAGEMENT_CONTACT:EXPORT'],
          },
          {
            label: t('common.batchEdit'),
            key: 'batchEdit',
            permission: ['CUSTOMER_MANAGEMENT_CONTACT:UPDATE'],
          },
          ...(props.formKey === FormDesignKeyEnum.CONTACT
            ? [
                {
                  label: t('common.batchDelete'),
                  key: 'batchDelete',
                  danger: true,
                  permission: ['CUSTOMER_MANAGEMENT_CONTACT:DELETE'],
                },
              ]
            : []),
        ]
      : [],
  }));

  function handleCreate() {
    if (props.sourceId) {
      activeContactId.value = props.sourceId;
    } else {
      activeContactId.value = '';
    }
    needInitDetail.value = false;
    formCreateDrawerVisible.value = true;
  }

  async function bindOpportunity(id: string) {
    try {
      return await checkOpportunity(id);
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  // 删除
  async function handleDelete(row: CustomerContractListItem) {
    const hasData = await bindOpportunity(row.id);
    const title = hasData
      ? t('customer.contact.deleteTitle')
      : t('common.deleteConfirmTitle', { name: characterLimit(row.name) });
    const content = hasData ? '' : t('customer.contact.deleteContentTip');
    const positiveText = t(hasData ? 'opportunity.gotIt' : 'common.confirm');
    const negativeText = t(hasData ? 'opportunity.goMove' : 'common.cancel');

    openModal({
      type: 'error',
      title,
      content,
      positiveText,
      negativeText,
      positiveButtonProps: {
        type: hasData ? 'primary' : 'error',
        size: 'medium',
      },
      onPositiveClick: async () => {
        if (!hasData) {
          try {
            await deleteCustomerContact(row.id);
            Message.success(t('common.deleteSuccess'));
            tableRemoveRefreshId.value = row.id;
          } catch (error) {
            // eslint-disable-next-line no-console
            console.log(error);
          }
        }
      },
      onNegativeClick: () => {
        if (hasData) {
          router.push({
            name: AppRouteEnum.OPPORTUNITY,
          });
        }
      },
    });
  }

  // 切换状态
  const deactivateModalVisible = ref(false);
  const deactivateLoading = ref(false);
  const formRef = ref<FormInst | null>(null);
  const form = ref<{ reason: string }>({ reason: '' });
  const rules: FormRules = {
    reason: [
      {
        trigger: ['input', 'blur'],
        required: true,
        message: t('common.notNull', { value: t('common.deactivationReason') }),
      },
    ],
  };

  async function handleToggleStatus(row: CustomerContractListItem) {
    if (row.enable) {
      deactivateModalVisible.value = true;
      form.value.reason = '';
      activeContactName.value = row.name;
      activeContactId.value = row.id;
    } else {
      openModal({
        type: 'default',
        title: t('common.confirmEnableTitle', { name: characterLimit(row.name) }),
        positiveText: t('common.enable'),
        negativeText: t('common.cancel'),
        onPositiveClick: async () => {
          try {
            await enableCustomerContact(row.id);
            Message.success(t('common.activated'));
            tableItemRefreshId.value = row.id;
          } catch (error) {
            // eslint-disable-next-line no-console
            console.log(error);
          }
        },
      });
    }
  }

  function handleActionSelect(row: CustomerContractListItem, actionKey: string) {
    switch (actionKey) {
      case 'edit':
        activeContactId.value = row.id;
        activeContactName.value = row.name;
        needInitDetail.value = true;
        formCreateDrawerVisible.value = true;
        break;
      case 'delete':
        handleDelete(row);
        break;
      default:
        break;
    }
  }

  function showDetail(id: string) {
    if (!hasAnyPermission(['CUSTOMER_MANAGEMENT_CONTACT:READ'])) {
      return;
    }
    activeContactId.value = id;
    detailDrawerVisible.value = true;
  }

  function handleDetailEdit(id: string) {
    activeContactId.value = id;
    needInitDetail.value = true;
    detailDrawerVisible.value = false;
    formCreateDrawerVisible.value = true;
  }
  const handleAdvanceFilter = ref<null | ((...args: any[]) => void)>(null);
  const handleSearchData = ref<null | ((...args: any[]) => void)>(null);

  defineExpose({
    handleAdvanceFilter,
    handleSearchData,
    showDetail,
  });
  const { useTableRes, customFieldsFilterConfig, fieldList } = await useFormCreateTable({
    formKey: props.formKey,
    tableKey: props.tableKey,
    detailTabResourceId: props.detailTabResourceId,
    detailTabPageFormId: props.detailTabPageFormId,
    detailTabQuery: props.detailTabQuery,
    hideOperationColumn: props.hideOperationColumn,
    showPagination: !props.sourceId,
    readonly: props.readonly,
    containerClass: '.crm-contact-table',
    hiddenTotal: ref(!!props.hiddenTotal),
    operationColumn: props.readonly
      ? undefined
      : {
          key: 'operation',
          width: currentLocale.value === 'en-US' ? 115 : 100,
          fixed: 'right',
          render: (row: CustomerContractListItem) =>
            h(CrmOperationButton, {
              groupList: operationGroupList,
              onSelect: (key: string) => handleActionSelect(row, key),
            }),
        },
    specialRender: {
      status: (row: CustomerContractListItem) => {
        return h(NSwitch, {
          value: row.enable,
          disabled: !hasAnyPermission(['CUSTOMER_MANAGEMENT_CONTACT:UPDATE']) || props.readonly,
          onClick: () => {
            if (!hasAnyPermission(['CUSTOMER_MANAGEMENT_CONTACT:UPDATE']) || props.readonly) return;
            handleToggleStatus(row);
          },
        });
      },
      customerId: (row: CustomerContractListItem) => {
        return h(CrmNameTooltip, { text: row.customerName });
      },
      name: (row: CustomerContractListItem) => {
        return h(
          CrmTableButton,
          {
            onClick: () => showDetail(row.id),
          },
          { default: () => row.name, trigger: () => row.name }
        );
      },
      owner: (row: CustomerContractListItem) => row.ownerName ?? '-',
    },
  });

  const { propsRes, propsEvent, loadList, setLoadListParams, setAdvanceFilter, tableQueryParams, listConditions } =
    useTableRes;

  const canAggregate = computed(
    () => props.formKey === FormDesignKeyEnum.CONTACT && !props.sourceId && !props.detailTabResourceId
  );
  const { aggregateValues, getStatistic, setAggregateFields } = useTableAggregate('', async (aggregateFields) => {
    if (!canAggregate.value || !tableQueryParams.value.current) return undefined;
    return getCustomerContactStatistic({ ...listConditions.value, aggregateFields });
  });
  watch(tableQueryParams, ({ current }) => {
    if (current === 1) getStatistic();
  });

  const backupData = ref<CustomerContractListItem[]>([]);

  const filterConfigList = computed(() => getModuleFilterConfigList('contact'));

  const checkedRowKeys = ref<DataTableRowKey[]>([]);
  const advancedOriginalForm = ref<FilterForm | undefined>();
  useAiListContext(
    'contact',
    () => !props.detailTabResourceId && props.formKey === FormDesignKeyEnum.CONTACT,
    checkedRowKeys,
    useTableRes,
    advancedOriginalForm
  );

  const exportColumns = computed<ExportTableColumnItem[]>(() =>
    getExportColumns(propsRes.value.columns, customFieldsFilterConfig.value as FilterFormItem[], fieldList.value, true)
  );

  const exportParams = computed(() => {
    return {
      ...tableQueryParams.value,
      ids: checkedRowKeys.value,
    };
  });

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
    formKey: ref(FormDesignKeyEnum.CONTACT),
  });
  function handleBatchEdit() {
    initEditFormConfig();
    showEditModal.value = true;
  }

  const showDeleteResult = ref(false);
  const deleteResult = ref<BatchOperationResult>({ success: 0, fail: 0 });
  function handleBatchDelete() {
    openModal({
      type: 'error',
      title: t('customer.contact.batchDeleteTitleTip', { number: checkedRowKeys.value.length }),
      content: t('customer.contact.deleteContentTip'),
      positiveText: t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          deleteResult.value = await batchDeleteCustomerContact(checkedRowKeys.value.map(String));
          checkedRowKeys.value = [];
          tableRefreshId.value += 1;
          showDeleteResult.value = true;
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
      case 'batchEdit':
        handleBatchEdit();
        break;
      case 'batchDelete':
        handleBatchDelete();
        break;
      default:
        break;
    }
  }

  const crmTableRef = ref<InstanceType<typeof CrmTable>>();
  async function searchData(val?: string, refreshId?: string) {
    if (props.sourceId) {
      if (val) {
        const lowerCaseVal = val.toLowerCase();
        propsRes.value.data = backupData.value.filter((item: CustomerContractListItem) => {
          return item.name.toLowerCase().includes(lowerCaseVal) || item.phone.toLowerCase().includes(lowerCaseVal);
        });
      } else {
        setLoadListParams({ id: props.sourceId });
        await loadList(false, refreshId);
        backupData.value = cloneDeep(propsRes.value.data);
      }
    } else {
      setLoadListParams({
        keyword: val ?? keyword.value,
        ...(props.detailTabResourceId ? {} : { viewId: activeTab.value }),
      });
      await loadList(false, refreshId);
      backupData.value = cloneDeep(propsRes.value.data);
    }
    if (!refreshId) {
      crmTableRef.value?.scrollTo({ top: 0 });
    }
  }

  function handleRefresh() {
    checkedRowKeys.value = [];
    searchData();
  }

  handleSearchData.value = searchData;

  async function handleDeactivate() {
    formRef.value?.validate(async (error) => {
      if (!error) {
        try {
          deactivateLoading.value = true;
          await disableCustomerContact(activeContactId.value, form.value.reason);
          Message.success(t('common.deactivated'));
          deactivateModalVisible.value = false;
          searchData(undefined, activeContactId.value);
        } catch (e) {
          // eslint-disable-next-line no-console
          console.log(e);
        } finally {
          deactivateLoading.value = false;
        }
      }
    });
  }

  const tableAdvanceFilterRef = ref<InstanceType<typeof CrmAdvanceFilter>>();
  const isAdvancedSearchMode = ref(false);
  function handleAdvSearch(filter: FilterResult, isAdvancedMode: boolean, originalForm?: FilterForm) {
    advancedOriginalForm.value = originalForm;
    keyword.value = '';
    isAdvancedSearchMode.value = isAdvancedMode;
    setAdvanceFilter(filter);
    loadList();
    crmTableRef.value?.scrollTo({ top: 0 });
  }

  function handleGeneratedChart(res: FilterResult, _form: FilterForm) {
    advancedOriginalForm.value = _form;
    setAdvanceFilter(res);
    tableAdvanceFilterRef.value?.initFormModal(_form, true);
    searchData();
  }

  handleAdvanceFilter.value = handleAdvSearch;

  const notifyRelatedDataChange = useRelatedTableChanges(props, [
    () => tableRefreshId.value,
    () => tableRemoveRefreshId.value,
    () => tableItemRefreshId.value,
  ]);

  function handleFormCreateSaved() {
    if (needInitDetail.value) {
      searchData(undefined, activeContactId.value);
    } else {
      searchData();
    }
    notifyRelatedDataChange();
  }

  function removeItemFromList(id: string) {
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
    () => tableItemRefreshId.value,
    (val) => {
      if (val) {
        searchData(undefined, val);
        tableItemRefreshId.value = '';
      }
    }
  );

  watch(
    () => tableRefreshId.value,
    () => {
      crmTableRef.value?.clearCheckedRowKeys();
      searchData();
    }
  );

  watch(
    () => props.refreshKey,
    (val) => {
      if (val) {
        crmTableRef.value?.clearCheckedRowKeys();
        searchData();
      }
    }
  );

  onMounted(() => {
    if (props.hiddenAdvanceFilter) {
      emit('init', {
        filterConfigList: filterConfigList.value,
        customFieldsFilterConfig: customFieldsFilterConfig.value as FilterFormItem[],
      });
    }
    if (props.detailTabResourceId) {
      searchData();
      return;
    }
    if (!props.sourceId) return;
    searchData();
  });

  const { initTableViewChartParams, getChartViewId } = useViewChartParams();
  function viewChartCallBack(params: ViewChartResult) {
    const { viewId, formModel, filterResult } = params;
    advancedOriginalForm.value = formModel;
    tableAdvanceFilterRef.value?.initFormModal(formModel, true);
    setAdvanceFilter(filterResult);
    activeTab.value = viewId;
  }

  watch(
    () => activeTab.value,
    (val) => {
      if (val) {
        setLoadListParams({
          keyword: keyword.value,
          viewId: getChartViewId() ?? activeTab.value,
        });
        initTableViewChartParams(viewChartCallBack);
        crmTableRef.value?.setColumnSort(val);
      }
    },
    { immediate: true }
  );

  onBeforeUnmount(() => {
    sessionStorage.removeItem(STORAGE_VIEW_CHART_KEY);
  });
</script>
