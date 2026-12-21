<template>
  <div ref="listRoot" class="flex h-[calc(100vh-204px)] flex-col">
    <div class="filter-buttons follow-view p-[8px]">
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
      :list-params="listParams"
      class="-mr-[20px] py-[16px] pr-[20px]"
      :item-gap="16"
      :close-init-load="!activeFilter"
      :load-list-api="getFollowPLanPage"
      :transform="transformField"
    >
      <template #item="{ item }">
        <listItem
          v-model:value="item.status"
          :item="item"
          type="plan"
          class="workbench-follow-item"
          :form-key="FormDesignKeyEnum.FOLLOW_PLAN"
          :readonly="props.readonly"
          @click="goDetail(item)"
          @delete="handleDelete(item)"
          @edit="handleEdit(item)"
          @change="handleChangeStatus(item)"
        />
      </template>
    </CrmList>
  </div>
</template>

<script setup lang="ts">
  import { ref } from 'vue';
  import { useElementVisibility } from '@vueuse/core';
  import { showSuccessToast } from 'vant';

  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { OpportunitySearchTypeEnum } from '@lib/shared/enums/opportunityEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { CustomerFollowPlanListItem, FollowDetailItem } from '@lib/shared/models/customer';

  import CrmList from '@/components/pure/crm-list/index.vue';
  import { useAiMobileList } from '@/components/business/ai-chat/utils/initialPayload';
  import listItem from '@/components/business/crm-follow-list/components/listItem.vue';
  import useFollowApi from '@/components/business/crm-follow-list/useFollowApi';

  import { deleteFollowPlan, getFollowPLanPage, updateFollowPlanStatus } from '@/api/modules';
  import useHiddenTab from '@/hooks/useHiddenTab';

  const { t } = useI18n();

  const props = defineProps<{
    readonly?: boolean;
  }>();
  const keyword = ref('');
  const crmListRef = ref<InstanceType<typeof CrmList>>();

  const { transformField, handleEdit, goDetail } = useFollowApi({
    type: 'followPlan',
    formKey: FormDesignKeyEnum.FOLLOW_PLAN,
    readonly: props.readonly,
  });

  const filterRecordButtons = [
    {
      name: OpportunitySearchTypeEnum.ALL,
      tab: t('workbench.plan.all'),
    },
    {
      name: OpportunitySearchTypeEnum.SELF,
      tab: t('workbench.plan.personal'),
    },
    {
      name: OpportunitySearchTypeEnum.DEPARTMENT,
      tab: t('workbench.plan.depart'),
    },
  ];

  const { tabList, activeFilter } = useHiddenTab(filterRecordButtons, FormDesignKeyEnum.FOLLOW_PLAN);
  const listRoot = ref<HTMLElement>();
  useAiMobileList('followPlan', crmListRef, tabList, useElementVisibility(listRoot));

  const listParams = computed(() => {
    return {
      viewId: activeFilter.value,
      keyword: keyword.value,
      status: 'ALL',
    };
  });

  async function handleDelete(item: FollowDetailItem) {
    try {
      await deleteFollowPlan(item.id);
      showSuccessToast(t('common.deleteSuccess'));
      crmListRef.value?.loadList(true);
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  async function handleChangeStatus(item: FollowDetailItem) {
    try {
      await updateFollowPlanStatus({
        id: item.id,
        status: (item as CustomerFollowPlanListItem).status,
      });
      showSuccessToast(t('common.operationSuccess'));
      crmListRef.value?.loadList(true);
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
      crmListRef.value?.loadList(true);
    }
  }

  onActivated(() => {
    crmListRef.value?.loadList(true);
  });

  watch(
    () => activeFilter.value,
    () => {
      nextTick(() => {
        crmListRef.value?.loadList(true);
      });
    }
  );
</script>

<style scoped></style>
