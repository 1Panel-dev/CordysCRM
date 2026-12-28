<template>
  <CrmDrawer
    v-model:show="visible"
    width="100%"
    :title="t('module.customer.openSea')"
    :footer="false"
    no-padding
    :show-back="true"
  >
    <div class="h-full w-full bg-[var(--text-n9)] p-[16px]">
      <div class="h-full bg-[var(--text-n10)] p-[16px] pb-0">
        <CrmTable
          ref="crmTableRef"
          v-bind="propsRes"
          class="crm-open-sea-table"
          @page-change="propsEvent.pageChange"
          @page-size-change="propsEvent.pageSizeChange"
          @sorter-change="propsEvent.sorterChange"
          @filter-change="propsEvent.filterChange"
          @refresh="refreshTable"
        >
          <template #tableTop>
            <n-button class="mb-[16px]" type="primary" @click="handleAdd">
              {{ t('module.customer.addOpenSea') }}
            </n-button>
          </template>
        </CrmTable>
      </div>
      <AddOrEditPoolDrawer
        v-model:visible="showAddOrEditDrawer"
        :row="currentRow"
        :type="ModuleConfigEnum.CUSTOMER_MANAGEMENT"
        @refresh="refreshTable"
        @saved="refreshTable(currentRow?.id)"
      />
    </div>
  </CrmDrawer>
</template>

<script setup lang="ts">
  import { ref } from 'vue';
  import { useRouter } from 'vue-router';
  import { NButton, NSwitch, useMessage } from 'naive-ui';

  import { ModuleConfigEnum } from '@lib/shared/enums/moduleEnum';
  import { TableKeyEnum } from '@lib/shared/enums/tableEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import useLocale from '@lib/shared/locale/useLocale';
  import { characterLimit } from '@lib/shared/method';
  import type { LeadPoolItem } from '@lib/shared/models/system/module';

  import CrmDrawer from '@/components/pure/crm-drawer/index.vue';
  import CrmTable from '@/components/pure/crm-table/index.vue';
  import { CrmDataTableColumn } from '@/components/pure/crm-table/type';
  import useTable from '@/components/pure/crm-table/useTable';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import AddOrEditPoolDrawer from '../addOrEditPoolDrawer.vue';

  import { deleteCustomerPool, getCustomerPoolPage, noPickCustomerPool, switchCustomerPoolStatus } from '@/api/modules';
  import useModal from '@/hooks/useModal';
  import { hasAnyPermission } from '@/utils/permission';

  import { AppRouteEnum } from '@/enums/routeEnum';

  const { openModal } = useModal();
  const Message = useMessage();
  const { currentLocale } = useLocale(Message.loading);
  const { t } = useI18n();
  const router = useRouter();

  const visible = defineModel<boolean>('visible', {
    required: true,
  });
  const showAddOrEditDrawer = ref<boolean>(false);
  const currentRow = ref<LeadPoolItem>();

  // 增加
  function handleAdd() {
    currentRow.value = undefined;
    showAddOrEditDrawer.value = true;
  }

  // 编辑
  async function handleEdit(row: LeadPoolItem) {
    currentRow.value = row;
    showAddOrEditDrawer.value = true;
  }

  const tableRefreshId = ref(0);

  async function noPick(id: string) {
    try {
      return await noPickCustomerPool(id);
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  // 删除
  async function handleDelete(row: LeadPoolItem) {
    // 判断是否存在未分配的
    const hasData = await noPick(row.id);
    const title = hasData
      ? t('module.customer.deleteRulesTitle')
      : t('common.deleteConfirmTitle', { name: characterLimit(row.name) });
    const content = hasData ? '' : t('module.deleteTip', { name: t('module.openSea') });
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
            await deleteCustomerPool(row.id);
            Message.success(t('common.deleteSuccess'));
            tableRefreshId.value += 1;
          } catch (error) {
            // eslint-disable-next-line no-console
            console.log(error);
          }
        }
      },
      onNegativeClick: () => {
        if (hasData) {
          visible.value = false;
          router.push({
            name: AppRouteEnum.CUSTOMER_OPEN_SEA,
          });
        }
      },
    });
  }

  function handleActionSelect(row: LeadPoolItem, actionKey: string) {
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

  // 切换状态
  async function handleToggleStatus(row: LeadPoolItem) {
    const isEnabling = !row.enable;

    openModal({
      type: isEnabling ? 'default' : 'error',
      title: t(isEnabling ? 'common.confirmEnableTitle' : 'common.confirmDisabledTitle', {
        name: characterLimit(row.name),
      }),
      content: t(isEnabling ? 'module.customer.enabledTipContent' : 'module.customer.disabledTipContent'),
      positiveText: t(isEnabling ? 'common.confirmEnable' : 'common.confirmDisable'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await switchCustomerPoolStatus(row.id);
          Message.success(t(isEnabling ? 'common.opened' : 'common.disabled'));
          tableRefreshId.value += 1;
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  const columns: CrmDataTableColumn[] = [
    {
      title: t('module.customer.openSeaName'),
      key: 'name',
      width: 250,
      sortOrder: false,
      sorter: true,
      ellipsis: {
        tooltip: true,
      },
      fixed: 'left',
      columnSelectorDisabled: true,
    },
    {
      title: t('common.status'),
      key: 'enable',
      width: 150,
      sortOrder: false,
      sorter: true,
      filterOptions: [
        {
          label: t('common.enable'),
          value: true,
        },
        {
          label: t('common.disable'),
          value: false,
        },
      ],
      filter: true,
      render: (row: LeadPoolItem) => {
        return h(NSwitch, {
          value: row.enable,
          onClick: () => {
            if (!hasAnyPermission(['MODULE_SETTING:UPDATE'])) return;
            handleToggleStatus(row);
          },
        });
      },
    },
    {
      title: t('opportunity.admin'),
      key: 'owners',
      width: 200,
      isTag: true,
      tagGroupProps: {
        labelKey: 'name',
      },
    },
    {
      title: t('role.member'),
      key: 'members',
      width: 200,
      isTag: true,
      tagGroupProps: {
        labelKey: 'name',
      },
    },
    {
      title: t('module.lead.autoRecycle'),
      key: 'auto',
      width: 150,
      sortOrder: false,
      sorter: true,
      filterOptions: [
        {
          label: t('common.yes'),
          value: true,
        },
        {
          label: t('common.no'),
          value: false,
        },
      ],
      filter: true,
      render: (row: LeadPoolItem) => {
        return row.auto ? t('common.yes') : t('common.no');
      },
    },
    {
      title: t('common.createTime'),
      key: 'createTime',
      width: 200,
      ellipsis: {
        tooltip: true,
      },
      sortOrder: false,
      sorter: true,
    },
    {
      title: t('common.creator'),
      key: 'createUserName',
      width: 200,
      ellipsis: {
        tooltip: true,
      },
    },
    {
      title: t('common.updateTime'),
      key: 'updateTime',
      width: 200,
      ellipsis: {
        tooltip: true,
      },
      sortOrder: false,
      sorter: true,
    },
    {
      title: t('common.updateUserName'),
      key: 'updateUserName',
      width: 200,
      ellipsis: {
        tooltip: true,
      },
    },
    {
      key: 'operation',
      width: currentLocale.value === 'en-US' ? 120 : 105,
      fixed: 'right',
      render: (row: LeadPoolItem) =>
        h(CrmOperationButton, {
          groupList: [
            {
              label: t('common.edit'),
              key: 'edit',
            },
            {
              label: t('common.delete'),
              key: 'delete',
            },
          ],
          onSelect: (key: string) => handleActionSelect(row, key),
        }),
    },
  ];

  const { propsRes, propsEvent, loadList, setLoadListParams } = useTable(getCustomerPoolPage, {
    tableKey: TableKeyEnum.MODULE_OPEN_SEA,
    showSetting: true,
    columns,
    containerClass: '.crm-open-sea-table',
  });

  const crmTableRef = ref<InstanceType<typeof CrmTable>>();
  function refreshTable(refreshId?: string) {
    setLoadListParams({});
    loadList(false, refreshId);
    if (!refreshId) {
      crmTableRef.value?.scrollTo({ top: 0 });
    }
  }

  watch(
    () => tableRefreshId.value,
    () => {
      refreshTable();
    }
  );

  watch(
    () => visible.value,
    (val) => {
      if (val) {
        refreshTable();
      }
    }
  );
</script>
