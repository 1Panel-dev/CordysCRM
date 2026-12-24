<template>
  <section class="flex h-full w-full flex-col bg-[var(--text-n10)]">
    <div class="flex-1 overflow-hidden">
      <!-- 消息列表区域 -->
      <slot name="thread">
        <AiThread :scroll-to-bottom-key="props.scrollToBottomKey">
          <template v-if="slots.empty" #empty>
            <slot name="empty" />
          </template>
        </AiThread>
      </slot>
    </div>

    <template v-if="pendingConfirm" :key="pendingConfirm.dialogId">
      <AiConfirmModal v-if="pendingConfirm.confirmation" :confirm="pendingConfirm" />
      <AiQuestionPanel v-else :confirm="pendingConfirm" />
    </template>

    <!-- 补充信息时保留普通输入区的草稿和附件。 -->
    <div v-show="!pendingConfirm || pendingConfirm.confirmation">
      <slot name="composer">
        <AiComposer />
      </slot>
    </div>
  </section>
</template>

<script setup lang="ts">
  import { useAiChatRuntime } from '@lib/shared/ai-chat';

  import AiComposer from './AiComposer.vue';
  import AiConfirmModal from './AiConfirmModal.vue';
  import AiQuestionPanel from './AiQuestionPanel.vue';
  import AiThread from './AiThread.vue';

  const props = withDefaults(
    defineProps<{
      scrollToBottomKey?: string | number;
    }>(),
    {
      scrollToBottomKey: '',
    }
  );

  const runtime = useAiChatRuntime();
  const slots = useSlots();
  const pendingConfirm = computed(() => runtime.state.pendingConfirm.value);
</script>
