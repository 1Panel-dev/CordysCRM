<template>
  <CrmTable
    ref="crmTableRef"
    v-model:checked-row-keys="checkedRowKeys"
    v-bind="propsRes"
    class="crm-business-title-list-table"
    :not-show-table-filter="isAdvancedSearchMode"
    :action-config="actionConfig"
    @page-change="propsEvent.pageChange"
    @page-size-change="propsEvent.pageSizeChange"
    @sorter-change="propsEvent.sorterChange"
    @filter-change="propsEvent.filterChange"
    @batch-action="handleBatchAction"
    @refresh="searchData"
  >
    <template #actionLeft>
      <div class="flex items-center gap-[12px]">
        <n-button v-permission="['CONTRACT_BUSINESS_TITLE:ADD']" type="primary" @click="handleNewClick">
          {{ t('contract.businessTitle.add') }}
        </n-button>
        <CrmImportButton
          v-if="hasAnyPermission(['CONTRACT_BUSINESS_TITLE:IMPORT'])"
          :api-type="ImportTypeExcludeFormDesignEnum.CONTRACT_BUSINESS_TITLE_IMPORT"
          :title="t('module.businessTitle')"
          @import-success="() => searchData()"
        />
        <n-button
          v-permission="['CONTRACT_BUSINESS_TITLE:EXPORT']"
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
        :filter-config-list="filterConfigList"
        @adv-search="handleAdvSearch"
        @keyword-search="searchData"
      />
    </template>
  </CrmTable>
  <businessTitleDrawer
    v-model:visible="businessNameDrawerVisible"
    :source-id="activeSourceId"
    @load="() => searchData()"
    @cancel="handleCancel"
  />
  <detail
    v-model:visible="showDetailDrawer"
    :source-id="activeSourceId"
    @cancel="handleCancel"
    @load="() => searchData()"
  />
  <CrmTableExportModal
    v-model:show="showExportModal"
    :params="exportParams"
    :export-columns="exportColumns"
    :is-export-all="isExportAll"
    type="businessTitle"
    @create-success="() => (checkedRowKeys = [])"
  />
</template>

<script setup lang="ts">
  import { ref } from 'vue';
  import { useRoute } from 'vue-router';
  import { DataTableRowKey, NButton, useMessage } from 'naive-ui';

  import { ImportTypeExcludeFormDesignEnum } from '@lib/shared/enums/commonEnum';
  import { FieldTypeEnum } from '@lib/shared/enums/formDesignEnum';
  import { SpecialColumnEnum, TableKeyEnum } from '@lib/shared/enums/tableEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import useLocale from '@lib/shared/locale/useLocale';
  import { characterLimit } from '@lib/shared/method';
  import { ExportTableColumnItem } from '@lib/shared/models/common';
  import type { BusinessTitleItem } from '@lib/shared/models/contract';

  import CrmAdvanceFilter from '@/components/pure/crm-advance-filter/index.vue';
  import { FilterForm, FilterFormItem, FilterResult } from '@/components/pure/crm-advance-filter/type';
  import type { ActionsItem } from '@/components/pure/crm-more-action/type';
  import CrmNameTooltip from '@/components/pure/crm-name-tooltip/index.vue';
  import CrmTable from '@/components/pure/crm-table/index.vue';
  import { BatchActionConfig, CrmDataTableColumn } from '@/components/pure/crm-table/type';
  import useTable from '@/components/pure/crm-table/useTable';
  import CrmTableButton from '@/components/pure/crm-table-button/index.vue';
  import CrmBusinessNamePrefix from '@/components/business/crm-business-name-prefix/index.vue';
  import CrmImportButton from '@/components/business/crm-import-button/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import CrmTableExportModal from '@/components/business/crm-table-export-modal/index.vue';
  import businessTitleDrawer from './businessTitleDrawer.vue';
  import detail from './detail.vue';

  import {
    deleteBusinessTitle,
    getBusinessTitleInvoiceCheck,
    getBusinessTitleList,
    revokeBusinessTitle,
  } from '@/api/modules';
  import { baseFilterConfigList } from '@/config/lead';
  import useModal from '@/hooks/useModal';
  import { getExportColumns } from '@/utils/export';
  import { hasAnyPermission } from '@/utils/permission';

  const props = defineProps<{
    sourceId?: string;
    readonly?: boolean;
  }>();

  const { t } = useI18n();
  const route = useRoute();
  const Message = useMessage();
  const { currentLocale } = useLocale(Message.loading);

  const keyword = ref('');
  const checkedRowKeys = ref<DataTableRowKey[]>([]);
  const activeSourceId = ref('');
  const { openModal } = useModal();
  const tableRefreshId = ref(0);

  const businessNameDrawerVisible = ref(false);
  function handleNewClick() {
    activeSourceId.value = '';
    businessNameDrawerVisible.value = true;
  }
  function handleEdit(id: string) {
    activeSourceId.value = id;
    businessNameDrawerVisible.value = true;
  }

  async function deleteHandler(row: BusinessTitleItem) {
    try {
      const isInvoiceChecked = await getBusinessTitleInvoiceCheck(row.id);
      const content = isInvoiceChecked
        ? t('contract.businessTitle.deleteInvoiceContent')
        : t('contract.businessTitle.deleteContent');
      const positiveText = isInvoiceChecked ? t('common.gotIt') : t('common.confirmDelete');
      const type = isInvoiceChecked ? 'default' : 'error';
      openModal({
        type,
        title: t('common.deleteConfirmTitle', { name: characterLimit(row.name) }),
        content,
        positiveText,
        negativeText: t('common.cancel'),
        onPositiveClick: async () => {
          try {
            if (isInvoiceChecked) return;
            await deleteBusinessTitle(row.id);
            Message.success(t('common.deleteSuccess'));
            tableRefreshId.value += 1;
          } catch (error) {
            // eslint-disable-next-line no-console
            console.error(error);
          }
        },
      });
    } catch (error) {
      // eslint-disable-next-line no-console
      console.error(error);
    }
  }

  async function handleRevoke(row: BusinessTitleItem) {
    try {
      await revokeBusinessTitle(row.id);
      Message.success(t('common.revokeSuccess'));
      tableRefreshId.value += 1;
    } catch (error) {
      // eslint-disable-next-line no-console
      console.error(error);
    }
  }

  const showDetailDrawer = ref(false);
  function showDetail(row: BusinessTitleItem) {
    activeSourceId.value = row.id;
    showDetailDrawer.value = true;
  }

  function handleCancel() {
    activeSourceId.value = '';
  }

  function handleActionSelect(row: BusinessTitleItem, actionKey: string) {
    switch (actionKey) {
      case 'approval':
        showDetail(row);
        break;
      case 'revoke':
        handleRevoke(row);
        break;
      case 'edit':
        handleEdit(row.id);
        break;
      case 'delete':
        deleteHandler(row);
        break;
      default:
        break;
    }
  }

  const columns: CrmDataTableColumn[] = [
    {
      type: 'selection',
      fixed: 'left',
      width: 46,
    },
    {
      fixed: 'left',
      title: t('crmTable.order'),
      width: 50,
      key: SpecialColumnEnum.ORDER,
      resizable: false,
      columnSelectorDisabled: true,
      render: (row: BusinessTitleItem, rowIndex: number) => rowIndex + 1,
    },
    {
      title: t('contract.businessTitle.companyCode'),
      key: 'companyNumber',
      sortOrder: false,
      sorter: true,
      fixed: 'left',
      ellipsis: {
        tooltip: true,
      },
      width: 120,
    },
    {
      title: t('contract.businessTitle.companyName'),
      key: 'name',
      sortOrder: false,
      sorter: true,
      width: 200,
      fixed: 'left',
      columnSelectorDisabled: true,
      render: (row: BusinessTitleItem) => {
        const createNameButton = () =>
          h(
            'div',
            { class: 'flex items-center gap-[8px] one-line-text' },
            {
              default: () => {
                return [
                  h(CrmBusinessNamePrefix, { type: row.type }),
                  h(
                    CrmTableButton,
                    {
                      class: '!max-w-[calc(100%-24px)]',
                      onClick: () => showDetail(row),
                    },
                    {
                      default: () => row.name,
                      trigger: () => row.name,
                    }
                  ),
                ];
              },
            }
          );

        return props.readonly
          ? h(
              CrmNameTooltip,
              {
                text: row.name,
              },
              {
                prefix: () => h(CrmBusinessNamePrefix, { type: row.type }),
              }
            )
          : createNameButton();
      },
    },
    {
      title: t('contract.businessTitle.bank'),
      key: 'openingBank',
      sortOrder: false,
      sorter: true,
      ellipsis: {
        tooltip: true,
      },
      width: 200,
    },
    {
      title: t('contract.businessTitle.taxpayerNumber'),
      key: 'identificationNumber',
      sortOrder: false,
      sorter: true,
      ellipsis: {
        tooltip: true,
      },
      width: 200,
    },
    {
      title: t('contract.businessTitle.bankAccount'),
      key: 'bankAccount',
      sortOrder: false,
      sorter: true,
      ellipsis: {
        tooltip: true,
      },
      width: 200,
    },
    {
      title: t('contract.businessTitle.phone'),
      key: 'phoneNumber',
      sortOrder: false,
      sorter: true,
      ellipsis: {
        tooltip: true,
      },
      width: 200,
    },
    {
      title: t('contract.businessTitle.capital'),
      key: 'registeredCapital',
      sortOrder: false,
      sorter: true,
      ellipsis: {
        tooltip: true,
      },
      width: 200,
    },
    {
      title: t('contract.businessTitle.address'),
      key: 'registrationAddress',
      sortOrder: false,
      sorter: true,
      ellipsis: {
        tooltip: true,
      },
      width: 200,
    },
    {
      title: t('contract.businessTitle.companyScale'),
      key: 'companySize',
      sortOrder: false,
      sorter: true,
      ellipsis: {
        tooltip: true,
      },
      width: 200,
    },
    {
      title: t('contract.businessTitle.registrationAccount'),
      key: 'registrationNumber',
      sortOrder: false,
      sorter: true,
      ellipsis: {
        tooltip: true,
      },
      width: 200,
    },
    {
      title: t('contract.businessTitle.province'),
      key: 'province',
      sortOrder: false,
      sorter: true,
      ellipsis: {
        tooltip: true,
      },
      width: 200,
    },
    {
      title: t('contract.businessTitle.city'),
      key: 'city',
      sortOrder: false,
      sorter: true,
      ellipsis: {
        tooltip: true,
      },
      width: 200,
    },
    {
      title: t('contract.businessTitle.scale'),
      key: 'scale',
      sortOrder: false,
      sorter: true,
      ellipsis: {
        tooltip: true,
      },
      width: 200,
    },
    {
      title: t('contract.businessTitle.industry'),
      key: 'industry',
      sortOrder: false,
      sorter: true,
      ellipsis: {
        tooltip: true,
      },
      width: 200,
    },
    {
      title: t('common.remark'),
      key: 'remark',
      sortOrder: false,
      sorter: true,
      ellipsis: {
        tooltip: true,
      },
      width: 200,
    },
    {
      title: t('common.createTime'),
      key: 'createTime',
      width: 200,
      sortOrder: false,
      sorter: true,
      ellipsis: {
        tooltip: true,
      },
    },
    {
      title: t('common.creator'),
      key: 'createUser',
      sortOrder: false,
      sorter: true,
      width: 200,
      render: (row: BusinessTitleItem) => {
        return h(CrmNameTooltip, { text: row.createUserName });
      },
    },
    {
      title: t('common.updateTime'),
      key: 'updateTime',
      width: 150,
      ellipsis: {
        tooltip: true,
      },
      sortOrder: false,
      sorter: true,
    },
    {
      title: t('common.updateUserName'),
      key: 'updateUser',
      width: 200,
      sortOrder: false,
      sorter: true,
      render: (row: BusinessTitleItem) => {
        return h(CrmNameTooltip, { text: row.updateUserName });
      },
    },
    {
      key: 'operation',
      width: currentLocale.value === 'en-US' ? 115 : 100,
      fixed: 'right',
      render: (row: BusinessTitleItem) =>
        h(CrmOperationButton, {
          groupList: [
            { label: t('common.edit'), key: 'edit', permission: ['CONTRACT_BUSINESS_TITLE:UPDATE'] },
            { label: t('common.delete'), key: 'delete', permission: ['CONTRACT_BUSINESS_TITLE:DELETE'] },
          ],
          onSelect: (key: string) => handleActionSelect(row, key),
        }),
    },
  ];

  const actionConfig: BatchActionConfig = {
    baseAction: [
      {
        label: t('common.exportChecked'),
        key: 'exportChecked',
        permission: ['CONTRACT_BUSINESS_TITLE:EXPORT'],
      },
    ],
  };

  const isExportAll = ref(false);
  const showExportModal = ref<boolean>(false);
  function handleBatchAction(item: ActionsItem) {
    switch (item.key) {
      case 'exportChecked':
        isExportAll.value = false;
        showExportModal.value = true;
        break;
      default:
        break;
    }
  }

  const { propsRes, propsEvent, tableQueryParams, loadList, setLoadListParams, setAdvanceFilter } = useTable(
    getBusinessTitleList,
    {
      tableKey: TableKeyEnum.CONTRACT_BUSINESS_NAME,
      showSetting: true,
      columns,
      containerClass: '.crm-business-title-list-table',
      permission: ['CONTRACT_BUSINESS_TITLE:EXPORT'],
    }
  );

  const exportColumns = computed<ExportTableColumnItem[]>(() => getExportColumns(propsRes.value.columns));
  const exportParams = computed(() => {
    return {
      ...tableQueryParams.value,
      ids: checkedRowKeys.value,
    };
  });

  const crmTableRef = ref<InstanceType<typeof CrmTable>>();
  const isAdvancedSearchMode = ref(false);

  function handleAdvSearch(filter: FilterResult, isAdvancedMode: boolean, originalForm?: FilterForm) {
    keyword.value = '';
    isAdvancedSearchMode.value = isAdvancedMode;
    setAdvanceFilter(filter);
    loadList();
    crmTableRef.value?.scrollTo({ top: 0 });
  }

  function searchData(val?: string) {
    setLoadListParams({ keyword: val ?? keyword.value });
    loadList();
    crmTableRef.value?.scrollTo({ top: 0 });
  }

  function handleExportAllClick() {
    isExportAll.value = true;
    showExportModal.value = true;
  }

  const filterConfigList = computed<FilterFormItem[]>(() => [
    {
      title: t('contract.businessTitle.companyName'),
      dataIndex: 'name',
      type: FieldTypeEnum.INPUT,
    },
    {
      title: t('contract.businessTitle.bank'),
      dataIndex: 'openingBank',
      type: FieldTypeEnum.INPUT,
    },
    {
      title: t('contract.businessTitle.taxpayerNumber'),
      dataIndex: 'identificationNumber',
      type: FieldTypeEnum.INPUT,
    },
    {
      title: t('contract.businessTitle.bankAccount'),
      dataIndex: 'bankAccount',
      type: FieldTypeEnum.INPUT,
    },
    {
      title: t('contract.businessTitle.phone'),
      dataIndex: 'phoneNumber',
      type: FieldTypeEnum.INPUT,
    },
    {
      title: t('contract.businessTitle.capital'),
      dataIndex: 'registeredCapital',
      type: FieldTypeEnum.INPUT,
    },
    {
      title: t('contract.businessTitle.address'),
      dataIndex: 'registrationAddress',
      type: FieldTypeEnum.INPUT,
    },
    {
      title: t('contract.businessTitle.companyScale'),
      dataIndex: 'companySize',
      type: FieldTypeEnum.INPUT,
    },
    {
      title: t('contract.businessTitle.registrationAccount'),
      dataIndex: 'registrationNumber',
      type: FieldTypeEnum.INPUT,
    },
    {
      title: t('contract.businessTitle.province'),
      dataIndex: 'province',
      type: FieldTypeEnum.INPUT,
    },
    {
      title: t('contract.businessTitle.city'),
      dataIndex: 'city',
      type: FieldTypeEnum.INPUT,
    },
    {
      title: t('contract.businessTitle.scale'),
      dataIndex: 'scale',
      type: FieldTypeEnum.INPUT,
    },
    {
      title: t('contract.businessTitle.industry'),
      dataIndex: 'industry',
      type: FieldTypeEnum.INPUT,
    },
    {
      title: t('common.remark'),
      dataIndex: 'remark',
      type: FieldTypeEnum.INPUT,
    },
    {
      title: t('contract.businessTitle.companyCode'),
      dataIndex: 'companyNumber',
      type: FieldTypeEnum.INPUT,
    },
    ...baseFilterConfigList,
  ]);

  watch(
    () => tableRefreshId.value,
    () => {
      checkedRowKeys.value = [];
      searchData();
    }
  );

  onBeforeMount(() => {
    if (route.query.id) {
      activeSourceId.value = String(route.query.id);
      showDetailDrawer.value = true;
    } else {
      searchData();
    }
  });
</script>

<style scoped lang="less">
  :deep(.business-title-icon) {
    width: 16px;
    height: 16px;
    font-size: 12px;
    border: 1px solid var(--text-n7);
    border-radius: 50%;
    color: var(--text-n4);
    background: var(--text-n9);
    line-height: 16px;
    @apply flex flex-shrink-0 items-center justify-center;
  }
</style>
