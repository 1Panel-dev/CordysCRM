<template>
  <CrmCard hide-footer no-content-padding :special-height="licenseStore.expiredDuring ? 128 : 64">
    <div class="flex h-full flex-col">
      <div class="ai-settings-header">
        <CrmTab v-model:active-tab="activeTab" type="segment" no-content :tab-list="tabs" />
        <span v-if="activeTab === 'userFeedback'" class="feedback-tip">
          <CrmIcon type="iconicon_info_circle" :size="16" />
          {{ t('aiChat.feedbackPrivacy') }}
        </span>
      </div>
      <div class="relative min-h-0 flex-1">
        <ModelSettings v-if="activeTab === 'modelSettings'" />
        <TermSettings v-else-if="activeTab === 'termSettings'" />
        <UserFeedback
          v-else-if="activeTab === 'userFeedback'"
          @recent-count="recentCount = $event"
          @refresh-recent="refreshRecent"
        />
      </div>
    </div>
  </CrmCard>
</template>

<script setup lang="ts">
  import { aiFeedbackRevision } from '@lib/shared/ai-chat/composables/useAiFeedback';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmCard from '@/components/pure/crm-card/index.vue';
  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import CrmTab from '@/components/pure/crm-tab/index.vue';

  import { getAgentFeedbackStats } from '@/api/modules';
  import useLicenseStore from '@/store/modules/setting/license';

  import { feedbackPeriod, recentDays } from './userFeedback/filters';

  const ModelSettings = defineAsyncComponent(() => import('./modelSettings/index.vue'));
  const TermSettings = defineAsyncComponent(() => import('./termSettings/index.vue'));
  const UserFeedback = defineAsyncComponent(() => import('./userFeedback/index.vue'));
  const licenseStore = useLicenseStore();
  const { t } = useI18n();
  const activeTab = defineModel<string>('activeTab', { required: true });
  const recentCount = ref<number>();
  const tabs = [
    { name: 'modelSettings', tab: t('system.business.tab.modelSettings') },
    { name: 'termSettings', tab: t('system.business.tab.termSettings') },
    {
      name: 'userFeedback',
      tab: () => [
        t('system.business.tab.userFeedback'),
        recentCount.value == null
          ? null
          : h(
              'span',
              { class: 'feedback-count', title: t('system.business.feedback.recent', { days: recentDays }) },
              recentCount.value.toLocaleString()
            ),
      ],
    },
  ];

  // 页签始终显示近七天的点踩数，列表筛选不会改变该数字。
  let countRequest = 0;
  async function refreshRecent() {
    const request = ++countRequest;
    try {
      const stats = await getAgentFeedbackStats(feedbackPeriod(recentDays));
      if (request === countRequest) recentCount.value = stats.total;
    } catch {
      // 统计不可用时保留所有设置入口，进入反馈页会重新加载。
    }
  }

  watch(
    aiFeedbackRevision,
    () => {
      if (activeTab.value !== 'userFeedback') refreshRecent();
    },
    { immediate: true }
  );
</script>

<style scoped lang="less">
  .ai-settings-header {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 12px 24px;
    padding: 16px 24px;
    border-bottom: 1px solid var(--text-n8);
    :deep(.n-tabs) {
      width: auto;
    }
    :deep(.feedback-count) {
      margin-left: 6px;
      font-size: 12px;
      font-variant-numeric: tabular-nums;
    }
  }
  .feedback-tip {
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: 13px;
    color: var(--text-n3);
  }
</style>
