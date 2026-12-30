<template>
  <div class="ai-execution">
    <AiExecutionSteps
      v-if="live || progress.length"
      :key="message?.id"
      :progress="progress"
      :live="live"
      :duration="duration"
      :waiting="!!pending"
      :terminated="finish === 'failed' || finish === 'stopped'"
      :activity-title="activityTitle"
      :replying="!!answers.length"
      :analyzing="analyzing"
    />
    <div v-if="answerPreview" class="answer-preview">{{ answerPreview }}</div>
    <slot v-for="(part, index) in answers" :key="index" :part="part" :index="index" />
    <div v-if="notice" role="status" class="notice" :class="{ failed: finish === 'failed' }">{{ notice }}</div>
  </div>
</template>

<script setup lang="ts">
  import AiExecutionSteps from './AiExecutionSteps.vue';

  import { useAiChatRuntime } from './runtime/useAiChatRuntime';
  import type { AiChatMessage } from './types';
  import formatAiChatDuration from './utils/duration';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  const props = defineProps<{ message?: AiChatMessage; generating?: boolean }>();
  const runtime = useAiChatRuntime();
  const { t } = useI18n();
  // SDK 每次只浅拷贝消息，原地追加或更新 part。为本轮渲染保留快照，让进度和正文都能随推送刷新。
  const parts = computed(() => props.message?.parts.map((part) => ({ ...part })) ?? []);
  const answers = computed(() => parts.value.filter((part) => part.type === 'text'));
  const error = computed(() => parts.value.find((part) => part.type === 'data-error')?.data);
  const finish = computed(() => props.message?.metadata?.finishReason ?? (error.value ? 'failed' : undefined));
  const pending = computed(() => {
    if (props.message && runtime.state.messages.value.at(-1)?.id !== props.message.id) return undefined;
    return runtime.state.pendingConfirm.value;
  });
  const live = computed(() => !finish.value && Boolean(props.generating || pending.value));
  // 临时正文只渲染为纯文本，不进入 Markdown、图表、引用或消息复制流程。
  const answerPreview = computed(() =>
    live.value && !pending.value && !runtime.state.stopping.value && !answers.value.length
      ? runtime.state.answerPreview.value
      : ''
  );
  const progress = computed(() => parts.value.filter((part) => part.type === 'data-progress'));
  const analyzing = computed(
    () =>
      progress.value.filter(({ data }) => data.stage === 'thinking').at(-1)?.data.status === 'RUNNING' ||
      parts.value.at(-1)?.type === 'reasoning'
  );
  const activityTitle = computed(() => {
    if (!live.value) return '';
    if (runtime.state.stopping.value) return t('aiChat.stopping');
    if (pending.value) return t(pending.value.confirmation ? 'aiChat.awaitingApproval' : 'aiChat.awaitingInput');
    return answerPreview.value ? t('aiChat.answerPreview') : '';
  });

  const notice = computed(() => {
    if (live.value) return '';
    if (finish.value === 'failed') {
      const message = error.value?.message?.trim();
      if (message && /^(?:(?:connection|stream|socket) )?closed$|^connection reset$/i.test(message)) {
        return t('aiChat.connectionLost');
      }
      return message || t(error.value ? 'common.operationFailed' : 'aiChat.startFailed');
    }
    if (finish.value === 'stopped') return error.value?.message || t('aiChat.stopped');
    if (finish.value === 'interrupted') {
      return t(props.message?.metadata?.retryUnsafe ? 'aiChat.connectionLost' : 'aiChat.stopUnconfirmed');
    }
    if (!finish.value) return t('aiChat.streamInterrupted');
    return answers.value.length ? '' : t('aiChat.noAnswer');
  });

  const elapsed = ref(0);
  watch(
    () => live.value && props.message?.metadata?.startedAt,
    (start, _, cleanup) => {
      elapsed.value = 0;
      if (!start) return;
      const update = () => {
        elapsed.value = Math.floor((Date.now() - start) / 1000) * 1000;
      };
      update();
      const timer = window.setInterval(update, 1000);
      cleanup(() => window.clearInterval(timer));
    },
    { immediate: true }
  );
  const duration = computed(() =>
    formatAiChatDuration(live.value ? elapsed.value || undefined : props.message?.metadata?.duration)
  );
</script>

<style lang="less" scoped>
  .ai-execution {
    display: grid;
    min-width: 0;
    color: var(--text-n1);
    overflow-wrap: anywhere;
    grid-template-columns: minmax(0, 1fr);
    gap: 8px;
  }
  // 预览切换为正式答复时，纯文本部分保持相同的行宽和行高。
  .answer-preview,
  :deep(.ai-answer) {
    font-size: 14px;
    line-height: 1.75;
  }
  .answer-preview {
    max-width: 52em;
    white-space: pre-wrap;
    user-select: none;
  }
  .notice {
    padding: 10px 12px;
    border-radius: 8px;
    white-space: pre-wrap;
    color: var(--text-n2);
    background: var(--text-n9);
    &.failed {
      color: var(--error-0);
      background: var(--error-5);
    }
  }
</style>
