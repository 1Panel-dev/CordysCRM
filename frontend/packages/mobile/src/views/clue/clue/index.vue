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
        :placeholder="t('clue.searchPlaceholder')"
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
      :load-list-api="getClueList"
      :close-init-load="!activeFilter"
      :transform="transformFormData"
    >
      <template #item="{ item }">
        <CrmListCommonItem
          :hidden-stage="true"
          :item="item"
          :show-approval-status="showApprovalStatus"
          :actions="actions(item)"
          @click="(value) => goDetail(value as ClueListItem)"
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
  import type { ClueListItem } from '@lib/shared/models/clue';

  import CrmList from '@/components/pure/crm-list/index.vue';
  import CrmListCommonItem from '@/components/pure/crm-list-common-item/index.vue';
  import { useAiMobileList } from '@/components/business/ai-chat/utils/initialPayload';

  import { deleteClue, getClueList } from '@/api/modules';
  import { clearApprovalConfigCache } from '@/hooks/useApprovalConfigCache';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormCreateTransform from '@/hooks/useFormCreateTransform';
  import useHiddenTab from '@/hooks/useHiddenTab';

  import { ClueRouteEnum, CommonRouteEnum, CustomerRouteEnum } from '@/enums/routeEnum';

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
      tab: t('clue.department'),
    },
    {
      name: CustomerSearchTypeEnum.CLUE_TRANSITION,
      tab: t('clue.convertedClues'),
    },
  ];
  const { tabList, activeFilter } = useHiddenTab(filterButtons, FormDesignKeyEnum.CLUE);
  useAiMobileList('clue', crmListRef, tabList);

  const { transformFormData } = await useFormCreateTransform(FormDesignKeyEnum.CLUE);
  const { reviewByResourceId, revokeByResourceId } = useApprovalResourceAction({
    formKey: FormDesignKeyEnum.CLUE,
  });

  const refreshList = () => crmListRef.value?.loadList(true);
  const { resolveRowActions, hasApprovalScopedPermission, initApprovalPermission, deleteExecute, showApprovalStatus } =
    useApprovalOperation<ClueListItem>({
      formType: FormDesignKeyEnum.CLUE,
      approvalStatusIndependentActionKeys: ['writeRecord'],
      onReview: (row) => reviewByResourceId(row.id, { onSuccess: refreshList }),
      onRevoke: (row) => revokeByResourceId(row.id, { onSuccess: refreshList }),
    });

  function handleEdit(id: string) {
    router.push({
      name: CommonRouteEnum.FORM_CREATE,
      query: {
        id,
        formKey: FormDesignKeyEnum.CLUE,
        needInitDetail: 'Y',
      },
    });
  }

  function handleTransfer(item: ClueListItem) {
    router.push({
      name: CustomerRouteEnum.CUSTOMER_TRANSFER,
      query: {
        id: item.id,
        apiKey: FormDesignKeyEnum.CLUE,
        approved: item.approved ? 'Y' : 'N',
      },
    });
  }

  function convertTo(item: ClueListItem) {
    router.push({
      name: ClueRouteEnum.CONVERT,
      query: {
        clueId: item.id,
        clueName: item.name,
      },
    });
  }

  function handleMoveToPool(item: ClueListItem) {
    router.push({
      name: ClueRouteEnum.MOVE_TO_POOL,
      query: {
        id: item.id,
        name: item.name,
        reasonKey: ReasonTypeEnum.CLUE_POOL_RS,
      },
    });
  }

  function handleDelete(id: string) {
    showConfirmDialog({
      title: t('clue.deleteTitle'),
      message: t('clue.batchDeleteContentTip'),
      confirmButtonText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      confirmButtonColor: 'var(--error-red)',
      beforeClose: async (action) => {
        if (action === 'confirm') {
          try {
            await deleteClue(id);
            if (!deleteExecute.value) {
              clearApprovalConfigCache(FormDesignKeyEnum.CLUE);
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
    return (row: ClueListItem) => {
      if (row.transitionType && ['CUSTOMER', 'OPPORTUNITY'].includes(row.transitionType)) return [];

      return resolveRowActions(row, [
        {
          key: 'edit',
          label: t('common.edit'),
          icon: 'iconicon_handwritten_signature',
          permission: ['CLUE_MANAGEMENT:UPDATE'],
          action: (item: ClueListItem) => {
            handleEdit(item.id);
          },
        },
        {
          key: 'transfer',
          label: t('common.transfer'),
          icon: 'iconicon_jump',
          permission: ['CLUE_MANAGEMENT:TRANSFER'],
          action: (item: ClueListItem) => {
            handleTransfer(item);
          },
        },
        {
          key: 'moveToPool',
          label: t('clue.moveIntoCluePool'),
          icon: 'iconicon_swap',
          permission: ['CLUE_MANAGEMENT:RECYCLE'],
          action: (item: ClueListItem) => {
            handleMoveToPool(item);
          },
        },
        {
          key: 'writeRecord',
          label: t('common.writeRecord'),
          icon: 'iconicon_edit1',
          permission: ['FOLLOW_RECORD:ADD'],
          action: (item: ClueListItem) => {
            router.push({
              name: CommonRouteEnum.FORM_CREATE,
              query: {
                id: item.id,
                formKey: FormDesignKeyEnum.FOLLOW_RECORD_CLUE,
                initialSourceName: item.name,
              },
            });
          },
        },
        {
          key: 'convert',
          label: t('clue.convert'),
          icon: 'iconicon_edit1',
          permission: ['CLUE_MANAGEMENT:UPDATE'],
          action: (item: ClueListItem) => {
            convertTo(item);
          },
        },
        {
          key: 'delete',
          label: t('common.delete'),
          icon: 'iconicon_delete',
          permission: ['CLUE_MANAGEMENT:DELETE'],
          action: (item: ClueListItem) => {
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
        formKey: FormDesignKeyEnum.CLUE,
      },
    });
  }

  function goDetail(item: ClueListItem) {
    if (!hasApprovalScopedPermission(item, ['CLUE_MANAGEMENT:READ'])) {
      return;
    }

    router.push({
      name: ClueRouteEnum.CLUE_DETAIL,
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
