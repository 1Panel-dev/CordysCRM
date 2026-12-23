<template>
  <div class="flex h-full flex-col overflow-hidden">
    <van-tabs v-model:active="activeName" border class="customer-tabs">
      <van-tab v-for="tab of tabList" :key="tab.name" :name="tab.name">
        <template #title>
          <div class="text-[16px]" :class="activeName === tab.name ? 'text-[var(--primary-8)]' : ''">
            {{ tab.title }}
          </div>
        </template>
        <Lead v-if="tab.name === 'lead'" />
        <Pool v-else-if="tab.name === 'leadPool'" />
      </van-tab>
    </van-tabs>
  </div>
</template>

<script setup lang="ts">
  import { useI18n } from '@lib/shared/hooks/useI18n';

  import Lead from './lead/index.vue';
  import Pool from './pool/index.vue';

  import { hasAnyPermission } from '@/utils/permission';

  import { LeadRouteEnum } from '@/enums/routeEnum';

  defineOptions({
    name: LeadRouteEnum.LEAD_INDEX,
  });
  const { t } = useI18n();
  const tabList = computed(() =>
    [
      {
        name: 'lead',
        title: t('menu.lead'),
        permission: ['CLUE_MANAGEMENT:READ'],
      },
      {
        name: 'leadPool',
        title: t('menu.leadPool'),
        permission: ['CLUE_MANAGEMENT_POOL:READ'],
      },
    ].filter((item) => hasAnyPermission(item.permission))
  );
  const activeName = ref(tabList.value[0]?.name);
</script>

<style lang="less" scoped>
  .customer-tabs {
    @apply h-full;
    :deep(.van-tabs__content) {
      height: calc(100% - var(--van-tabs-line-height));
      .van-tab__panel {
        @apply h-full;
      }
    }
  }
</style>
