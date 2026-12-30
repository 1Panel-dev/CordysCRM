<template>
  <CrmCard hide-footer no-content-padding :special-height="licenseStore.expiredDuring ? 128 : 64">
    <div class="h-full px-[24px] pt-[24px]">
      <CrmTable
        ref="crmTableRef"
        v-bind="propsRes"
        class="model-settings-table"
        @page-change="propsEvent.pageChange"
        @page-size-change="propsEvent.pageSizeChange"
        @sorter-change="propsEvent.sorterChange"
        @filter-change="propsEvent.filterChange"
        @refresh="searchData"
      >
        <template #tableTop>
          <div class="flex gap-[12px]">
            <n-button v-permission="['SYSTEM_SETTING:ADD']" type="primary" @click="openAddDrawer">
              {{ t('system.business.modelSettings.addModel') }}
            </n-button>
            <n-tooltip trigger="hover" :disabled="!isRouteStrategyDisabled">
              <template #trigger>
                <span>
                  <n-button
                    class="n-btn-outline-primary"
                    type="primary"
                    ghost
                    :disabled="isRouteStrategyDisabled"
                    @click="openRouteModal"
                  >
                    <template #icon>
                      <CrmIcon type="iconicon_set_up" :size="16" />
                    </template>
                    {{ t('system.business.modelSettings.routeStrategy') }}
                  </n-button>
                </span>
              </template>
              {{ t('system.business.modelSettings.addModelBeforeRoute') }}
            </n-tooltip>
          </div>
        </template>
        <template #actionRight>
          <CrmSearchInput v-model:value="keyword" :placeholder="t('common.searchByName')" @search="searchData" />
        </template>
      </CrmTable>
    </div>
  </CrmCard>

  <ModelSettingsDrawer v-model:show="drawerVisible" :model="editingModel" @saved="handleModelSaved" />

  <RouteStrategyModal v-model:show="routeModalVisible" :readonly="!canUpdateModelSettings" />
</template>

<script setup lang="ts">
  import { computed, h, onMounted, ref, watch } from 'vue';
  import { NButton, NSwitch, NTooltip, useMessage } from 'naive-ui';

  import { SpecialColumnEnum, TableKeyEnum } from '@lib/shared/enums/tableEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import useLocale from '@lib/shared/locale/useLocale';
  import { characterLimit, formatThousands } from '@lib/shared/method';
  import type { AiModelItem } from '@lib/shared/models/system/aiModel';

  import CrmCard from '@/components/pure/crm-card/index.vue';
  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import CrmNameTooltip from '@/components/pure/crm-name-tooltip/index.vue';
  import CrmSearchInput from '@/components/pure/crm-search-input/index.vue';
  import CrmTable from '@/components/pure/crm-table/index.vue';
  import type { CrmDataTableColumn } from '@/components/pure/crm-table/type';
  import useTable from '@/components/pure/crm-table/useTable';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import ModelSettingsDrawer from './modelSettingsDrawer.vue';
  import RouteStrategyModal from './routeStrategyModal.vue';

  import { deleteAiModel, getAiModelDetail, getAiModelList, updateAiModelStatus } from '@/api/modules';
  import useModal from '@/hooks/useModal';
  import useLicenseStore from '@/store/modules/setting/license';
  import { hasAnyPermission } from '@/utils/permission';

  const { t } = useI18n();
  const Message = useMessage();
  const { currentLocale } = useLocale(Message.loading);
  const { openModal } = useModal();
  const licenseStore = useLicenseStore();

  const keyword = ref('');
  const crmTableRef = ref<InstanceType<typeof CrmTable>>();
  const tableRefreshId = ref(0);
  const canUpdateModelSettings = computed(() => hasAnyPermission(['SYSTEM_SETTING:UPDATE']));

  function formatGlobalDailyLimit(value: number | null | undefined): string {
    return value === null || value === undefined ? t('common.unlimited') : formatThousands(value);
  }

  async function toggleModelStatus(row: AiModelItem, enable: boolean) {
    try {
      await updateAiModelStatus({ id: row.id, enable });
      Message.success(enable ? t('common.enableSuccess') : t('common.disableSuccess'));
      tableRefreshId.value += 1;
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  const routeModalVisible = ref(false);
  function openRouteModal() {
    routeModalVisible.value = true;
  }

  const tableRemoveRefreshId = ref('');
  function handleDelete(row: AiModelItem) {
    openModal({
      type: 'error',
      title: t('system.business.modelSettings.deleteConfirmTitle', { name: characterLimit(row.displayName) }),
      content: t('system.business.modelSettings.deleteConfirmContent'),
      positiveText: t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await deleteAiModel(row.id);
          Message.success(t('common.deleteSuccess'));
          tableRemoveRefreshId.value = row.id;
        } catch (error) {
          // eslint-disable-next-line no-console
          console.log(error);
        }
      },
    });
  }

  const drawerVisible = ref(false);
  const editingModel = ref<AiModelItem | null>(null);

  function openAddDrawer() {
    editingModel.value = null;
    drawerVisible.value = true;
  }

  async function handleEdit(row: AiModelItem) {
    try {
      editingModel.value = await getAiModelDetail(row.id);
      drawerVisible.value = true;
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  function handleActionSelect(row: AiModelItem, actionKey: string) {
    switch (actionKey) {
      case 'edit':
        handleEdit(row);
        break;
      case 'delete':
        handleDelete(row);
        break;
      default:
        break;
    }
  }

  const columns: CrmDataTableColumn<AiModelItem>[] = [
    {
      fixed: 'left',
      title: t('crmTable.order'),
      width: 50,
      key: SpecialColumnEnum.ORDER,
      resizable: false,
      columnSelectorDisabled: true,
      render: (_row, index) => index + 1,
    },
    {
      fixed: 'left',
      columnSelectorDisabled: true,
      title: t('system.business.modelSettings.modelName'),
      ellipsis: {
        tooltip: true,
      },
      key: 'displayName',
      width: 120,
    },
    {
      title: t('system.business.modelSettings.modelIdColumn'),
      key: 'modelName',
      ellipsis: {
        tooltip: true,
      },
      width: 120,
      render: (row) => row.modelName || '-',
    },
    {
      title: t('system.business.modelSettings.provider'),
      ellipsis: {
        tooltip: true,
      },
      key: 'provider',
      width: 120,
    },

    {
      title: t('common.status'),
      key: 'enable',
      filter: true,
      filterOptions: [
        {
          value: true,
          label: t('common.enable'),
        },
        {
          value: false,
          label: t('common.disable'),
        },
      ],
      width: 100,
      render: (row) =>
        h(NSwitch, {
          'value': row.enable,
          'disabled': !hasAnyPermission(['SYSTEM_SETTING:UPDATE']),
          'rubberBand': false,
          'onUpdate:value': (enable: boolean) => {
            if (!hasAnyPermission(['SYSTEM_SETTING:UPDATE'])) return;
            toggleModelStatus(row, enable);
          },
        }),
    },
    {
      title: t('system.business.modelSettings.globalDailyLimitColumn'),
      key: 'globalDailyLimit',
      width: 100,
      ellipsis: {
        tooltip: true,
      },
      render: (row) => formatGlobalDailyLimit(row.globalDailyLimit),
    },
    {
      title: t('system.business.modelSettings.todayUsage'),
      key: 'dailyTotal',
      width: 100,
      render: (row) => formatThousands(row.dailyTotal ?? 0),
    },
    {
      title: t('common.createTime'),
      key: 'createTime',
      width: 150,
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
      width: 120,
      render: (row: AiModelItem) => {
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
      width: 120,
      sortOrder: false,
      sorter: true,
      render: (row: AiModelItem) => {
        return h(CrmNameTooltip, { text: row.updateUserName });
      },
    },
    {
      key: 'operation',
      width: currentLocale.value === 'en-US' ? 115 : 100,
      fixed: 'right',
      render: (row) =>
        h(CrmOperationButton, {
          groupList: [
            { label: t('common.edit'), key: 'edit', permission: ['SYSTEM_SETTING:UPDATE'] },
            { label: t('common.delete'), key: 'delete', permission: ['SYSTEM_SETTING:DELETE'] },
          ],
          onSelect: (key: string) => handleActionSelect(row, key),
        }),
    },
  ];

  const { propsRes, propsEvent, loadList, setLoadListParams } = useTable<AiModelItem>(getAiModelList, {
    columns,
    tableKey: TableKeyEnum.SYSTEM_MODEL_SETTINGS,
    permission: ['SYSTEM_SETTING:UPDATE', 'SYSTEM_SETTING:DELETE'],
    showSetting: true,
    containerClass: '.model-settings-table',
  });
  const isRouteStrategyDisabled = computed(() => (propsRes.value.crmPagination?.itemCount ?? 0) === 0);

  function searchData(val?: string, refreshId?: string) {
    setLoadListParams({ keyword: val ?? keyword.value });
    loadList(false, refreshId);
    if (!refreshId) {
      crmTableRef.value?.scrollTo({ top: 0 });
    }
  }

  function handleModelSaved(refreshId?: string) {
    searchData(keyword.value, refreshId);
  }

  function removeItemFromList(id: string) {
    propsRes.value.data = propsRes.value.data.filter((item) => item.id !== id) as typeof propsRes.value.data;
    propsRes.value.crmPagination = {
      ...propsRes.value.crmPagination,
      itemCount: (propsRes.value.crmPagination?.itemCount ?? 1) - 1,
    };
  }

  watch(
    () => tableRefreshId.value,
    () => {
      crmTableRef.value?.clearCheckedRowKeys();
      searchData(keyword.value);
    }
  );

  watch(
    () => tableRemoveRefreshId.value,
    (val) => {
      if (val) {
        removeItemFromList(val);
      }
    }
  );

  onMounted(() => {
    loadList();
  });
</script>
