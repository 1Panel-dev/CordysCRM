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

    <AiConfirmModal v-if="pendingConfirm" :key="pendingConfirm.dialogId" :confirm="pendingConfirm" />

    <!-- 输入区 -->
    <div>
      <slot name="composer">
        <AiComposer />
      </slot>
    </div>
  </section>
</template>

<script setup lang="ts">
  import { computed, useSlots } from 'vue';

  import { useAiChatRuntime } from '@lib/shared/ai-chat';

  import AiComposer from './AiComposer.vue';
  import AiConfirmModal from './AiConfirmModal.vue';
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
