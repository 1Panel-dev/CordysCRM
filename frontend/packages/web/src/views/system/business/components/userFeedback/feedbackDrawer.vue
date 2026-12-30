<template>
  <CrmDrawer
    v-model:show="show"
    :footer="false"
    :title="row.conversationTitle || t('system.business.feedback.conversation')"
    :width="680"
    style="max-width: 100vw"
    @cancel="emit('cancel')"
  >
    <div class="feedback-detail">
      <div class="flex flex-wrap gap-x-[20px] gap-y-[8px] text-[var(--text-n2)]">
        <span><n-icon :component="PersonOutline" /> {{ row.userName || '—' }}</span>
        <span><n-icon :component="TimeOutline" /> {{ formatTime(row.feedbackTime) }}</span>
        <span v-if="row.modelName"><n-icon :component="HardwareChipOutline" /> {{ row.modelName }}</span>
      </div>
      <section class="feedback-summary">
        <h3>{{ t('aiChat.feedbackReasonTitle') }}</h3>
        <FeedbackTags :reasons="row.reasons" />
        <p v-if="row.description" class="whitespace-pre-wrap">{{ row.description }}</p>
      </section>
      <n-result v-if="failed" status="error" :title="t('system.business.feedback.loadFailed')">
        <template #footer>
          <n-button @click="retry += 1">{{ t('common.retry') }}</n-button>
        </template>
      </n-result>
      <n-skeleton v-else-if="!detail" text :repeat="5" />
      <template v-else>
        <section>
          <h3 class="mb-[10px]">
            <n-icon :component="ChatbubbleEllipsesOutline" /> {{ t('system.business.feedback.question') }}
          </h3>
          <AiLogText :text="detail.question" :limit="600" />
        </section>
        <section>
          <h3 class="mb-[10px]"><n-icon :component="SparklesOutline" /> {{ t('log.aiResult') }}</h3>
          <AiExecutionSteps v-if="steps.length" class="mb-[8px]" :progress="steps" />
          <AiLogAnswer v-if="detail.answer && detail.answer.length <= 16000" :text="detail.answer" />
          <AiLogText v-else-if="detail.answer" :text="detail.answer" :limit="4000" />
          <div v-else class="text-[var(--text-n3)]">{{ t('log.noAnswer') }}</div>
        </section>
      </template>
    </div>
  </CrmDrawer>
</template>

<script setup lang="ts">
  import { NButton, NIcon, NResult, NSkeleton } from 'naive-ui';
  import {
    ChatbubbleEllipsesOutline,
    HardwareChipOutline,
    PersonOutline,
    SparklesOutline,
    TimeOutline,
  } from '@vicons/ionicons5';

  import AiExecutionSteps from '@lib/shared/ai-chat/AiExecutionSteps.vue';
  import { mergeProgress } from '@lib/shared/ai-chat/utils/progress';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AgentFeedbackDetail, AgentFeedbackItem } from '@lib/shared/models/system/agentFeedback';

  import CrmDrawer from '@/components/pure/crm-drawer/index.vue';
  import FeedbackTags from './feedbackTags.vue';
  import AiLogText from '@/views/system/log/components/aiLogText.vue';

  import { getAgentFeedbackDetail } from '@/api/modules';

  import { formatTime } from '@/views/system/log/components/aiLog';

  const AiLogAnswer = defineAsyncComponent(() => import('@/views/system/log/components/aiLogAnswer.vue'));
  const { t } = useI18n();
  const show = defineModel<boolean>('show', { required: true });
  const props = defineProps<{ row: AgentFeedbackItem }>();
  const emit = defineEmits<{ cancel: [] }>();
  const detail = shallowRef<AgentFeedbackDetail>();
  const steps = computed(() =>
    mergeProgress(detail.value?.progress?.map((event) => ({ ...event, title: event.actionTitle })) ?? [])
  );
  const failed = ref(false);
  const retry = ref(0);

  watch(
    [show, () => props.row.id, retry],
    async ([visible, id], _, onCleanup) => {
      if (!visible) return;
      const controller = new AbortController();
      onCleanup(() => controller.abort());
      detail.value = undefined;
      failed.value = false;
      try {
        const result = await getAgentFeedbackDetail(id, controller.signal);
        if (!controller.signal.aborted) detail.value = result;
      } catch {
        if (!controller.signal.aborted) failed.value = true;
      }
    },
    { immediate: true }
  );
</script>

<style scoped lang="less">
  .feedback-detail {
    display: flex;
    flex-direction: column;
    gap: 24px;
    padding-bottom: 24px;
    font-size: 14px;
    line-height: 22px;
    overflow-wrap: anywhere;
    h3 {
      display: flex;
      align-items: center;
      gap: 8px;
      font-size: 14px;
      font-weight: 500;
    }
    .feedback-summary {
      padding: 14px 16px;
      border: 1px solid var(--text-n8);
      border-radius: var(--border-radius-medium);
      background: var(--text-n9);
    }
    .n-icon {
      vertical-align: -2px;
    }
  }
</style>
