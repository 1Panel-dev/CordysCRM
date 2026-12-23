<template>
  <div class="flex h-full flex-col overflow-hidden">
    <div class="flex items-center gap-[12px] bg-[var(--text-n10)] p-[8px_16px]">
      <van-button
        v-permission="['CLUE_MANAGEMENT:ADD']"
        plain
        icon="plus"
        type="primary"
        size="small"
        @click="goCreate"
      >
      </van-button>
      <van-search
        v-model="searchText"
        shape="round"
        :placeholder="t('lead.searchPlaceholder')"
        class="crm-search"
        @search="search"
        @clear="search"
      />
    </div>
    <div class="filter-buttons">
      <van-button
        v-for="item of tabList"
        :key="item.name"
        round
        size="small"
        class="!border-none !px-[16px] !py-[4px] !text-[14px]"
        :class="
          activeFilter === item.name
            ? '!bg-[var(--primary-7)] !text-[var(--primary-8)]'
            : '!bg-[var(--text-n9)] !text-[var(--text-n1)]'
        "
        @click="activeFilter = item.name"
      >
        {{ item.tab }}
      </van-button>
    </div>
    <CrmList
      ref="crmListRef"
      :keyword="keyword"
      :list-params="{
        viewId: activeFilter,
      }"
      class="p-[16px]"
      :item-gap="16"
      :load-list-api="getLeadList"
      :close-init-load="!activeFilter"
      :transform="transformFormData"
    >
      <template #item="{ item }">
        <CrmListCommonItem
          :hidden-stage="true"
          :item="item"
          :show-approval-status="showApprovalStatus"
          :actions="actions(item)"
          @click="(value) => goDetail(value as LeadListItem)"
        />
      </template>
    </CrmList>
  </div>
</template>

<script setup lang="ts">
  import { useRouter } from 'vue-router';
  import { showConfirmDialog, showSuccessToast } from 'vant';

  import { CustomerSearchTypeEnum } from '@lib/shared/enums/customerEnum';
  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { ReasonTypeEnum } from '@lib/shared/enums/moduleEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { LeadListItem } from '@lib/shared/models/lead';

  import CrmList from '@/components/pure/crm-list/index.vue';
  import CrmListCommonItem from '@/components/pure/crm-list-common-item/index.vue';
  import { useAiMobileList } from '@/components/business/ai-chat/utils/initialPayload';

  import { deleteLead, getLeadList } from '@/api/modules';
  import { clearApprovalConfigCache } from '@/hooks/useApprovalConfigCache';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormCreateTransform from '@/hooks/useFormCreateTransform';
  import useHiddenTab from '@/hooks/useHiddenTab';

  import { CommonRouteEnum, CustomerRouteEnum, LeadRouteEnum } from '@/enums/routeEnum';

  const { t } = useI18n();
  const router = useRouter();

  const crmListRef = ref<InstanceType<typeof CrmList>>();
  const searchText = ref('');
  const keyword = ref('');
  const filterButtons = [
    {
      name: CustomerSearchTypeEnum.ALL,
      tab: t('customer.all'),
    },
    {
      name: CustomerSearchTypeEnum.SELF,
      tab: t('menu.mine'),
    },
    {
      name: CustomerSearchTypeEnum.DEPARTMENT,
      tab: t('lead.department'),
    },
    {
      name: CustomerSearchTypeEnum.LEAD_TRANSITION,
      tab: t('lead.convertedLeads'),
    },
  ];
  const { tabList, activeFilter } = useHiddenTab(filterButtons, FormDesignKeyEnum.LEAD);
  useAiMobileList('lead', crmListRef, tabList);

  const { transformFormData } = await useFormCreateTransform(FormDesignKeyEnum.LEAD);
  const { reviewByResourceId, revokeByResourceId } = useApprovalResourceAction({
    formKey: FormDesignKeyEnum.LEAD,
  });

  const refreshList = () => crmListRef.value?.loadList(true);
  const { resolveRowActions, hasApprovalScopedPermission, initApprovalPermission, deleteExecute, showApprovalStatus } =
    useApprovalOperation<LeadListItem>({
      formType: FormDesignKeyEnum.LEAD,
      approvalStatusIndependentActionKeys: ['writeRecord'],
      onReview: (row) => reviewByResourceId(row.id, { onSuccess: refreshList }),
      onRevoke: (row) => revokeByResourceId(row.id, { onSuccess: refreshList }),
    });

  function handleEdit(id: string) {
    router.push({
      name: CommonRouteEnum.FORM_CREATE,
      query: {
        id,
        formKey: FormDesignKeyEnum.LEAD,
        needInitDetail: 'Y',
      },
    });
  }

  function handleTransfer(item: LeadListItem) {
    router.push({
      name: CustomerRouteEnum.CUSTOMER_TRANSFER,
      query: {
        id: item.id,
        apiKey: FormDesignKeyEnum.LEAD,
        approved: item.approved ? 'Y' : 'N',
      },
    });
  }

  function convertTo(item: LeadListItem) {
    router.push({
      name: LeadRouteEnum.CONVERT,
      query: {
        clueId: item.id,
        clueName: item.name,
      },
    });
  }

  function handleMoveToPool(item: LeadListItem) {
    router.push({
      name: LeadRouteEnum.MOVE_TO_POOL,
      query: {
        id: item.id,
        name: item.name,
        reasonKey: ReasonTypeEnum.LEAD_POOL_RS,
      },
    });
  }

  function handleDelete(id: string) {
    showConfirmDialog({
      title: t('lead.deleteTitle'),
      message: t('lead.batchDeleteContentTip'),
      confirmButtonText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      confirmButtonColor: 'var(--error-red)',
      beforeClose: async (action) => {
        if (action === 'confirm') {
          try {
            await deleteLead(id);
            if (!deleteExecute.value) {
              clearApprovalConfigCache(FormDesignKeyEnum.LEAD);
              await initApprovalPermission();
            }
            showSuccessToast(deleteExecute.value ? t('common.reviewSuccess') : t('common.deleteSuccess'));
            crmListRef.value?.loadList(true);
            return Promise.resolve(true);
          } catch (error) {
            // eslint-disable-next-line no-console
            console.log(error);
            return Promise.resolve(false);
          }
        } else {
          return Promise.resolve(true);
        }
      },
    });
  }

  const actions = computed(() => {
    return (row: LeadListItem) => {
      if (row.transitionType && ['CUSTOMER', 'OPPORTUNITY'].includes(row.transitionType)) return [];

      return resolveRowActions(row, [
        {
          key: 'edit',
          label: t('common.edit'),
          icon: 'iconicon_handwritten_signature',
          permission: ['CLUE_MANAGEMENT:UPDATE'],
          action: (item: LeadListItem) => {
            handleEdit(item.id);
          },
        },
        {
          key: 'transfer',
          label: t('common.transfer'),
          icon: 'iconicon_jump',
          permission: ['CLUE_MANAGEMENT:TRANSFER'],
          action: (item: LeadListItem) => {
            handleTransfer(item);
          },
        },
        {
          key: 'moveToPool',
          label: t('lead.moveIntoLeadPool'),
          icon: 'iconicon_swap',
          permission: ['CLUE_MANAGEMENT:RECYCLE'],
          action: (item: LeadListItem) => {
            handleMoveToPool(item);
          },
        },
        {
          key: 'writeRecord',
          label: t('common.writeRecord'),
          icon: 'iconicon_edit1',
          permission: ['FOLLOW_RECORD:ADD'],
          action: (item: LeadListItem) => {
            router.push({
              name: CommonRouteEnum.FORM_CREATE,
              query: {
                id: item.id,
                formKey: FormDesignKeyEnum.FOLLOW_RECORD_LEAD,
                initialSourceName: item.name,
              },
            });
          },
        },
        {
          key: 'convert',
          label: t('lead.convert'),
          icon: 'iconicon_edit1',
          permission: ['CLUE_MANAGEMENT:UPDATE'],
          action: (item: LeadListItem) => {
            convertTo(item);
          },
        },
        {
          key: 'delete',
          label: t('common.delete'),
          icon: 'iconicon_delete',
          permission: ['CLUE_MANAGEMENT:DELETE'],
          action: (item: LeadListItem) => {
            handleDelete(item.id);
          },
        },
      ]);
    };
  });

  function search() {
    keyword.value = searchText.value;
    nextTick(refreshList);
  }

  onActivated(() => {
    initApprovalPermission();
    nextTick(refreshList);
  });

  onBeforeMount(() => {
    initApprovalPermission();
  });

  watch(activeFilter, () => nextTick(refreshList));

  function goCreate() {
    router.push({
      name: CommonRouteEnum.FORM_CREATE,
      query: {
        formKey: FormDesignKeyEnum.LEAD,
      },
    });
  }

  function goDetail(item: LeadListItem) {
    if (!hasApprovalScopedPermission(item, ['CLUE_MANAGEMENT:READ'])) {
      return;
    }

    router.push({
      name: LeadRouteEnum.LEAD_DETAIL,
      query: {
        id: item.id,
        name: item.name,
        transitionType: item.transitionType,
        needInitDetail: 'Y',
      },
    });
  }
</script>

<style lang="less" scoped>
  .filter-buttons {
    @apply flex;

    overflow: auto;
    padding: 8px 4px;
    min-height: 48px;
    white-space: nowrap;
    background-color: var(--text-n10);
    gap: 8px;
    &::-webkit-scrollbar {
      display: none;
    }
    .half-px-border-bottom();
  }
  :deep(.van-action-sheet__cancel) {
    color: var(--text-n1);
  }
</style>
