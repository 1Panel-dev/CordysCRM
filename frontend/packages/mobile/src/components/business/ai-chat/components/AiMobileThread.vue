<template>
  <div class="relative h-full">
    <div ref="threadRef" class="h-full overflow-y-auto px-[12px] pb-[14px]" @scroll="handleScroll">
      <section
        v-if="messages.length === 0"
        class="mx-auto flex min-h-full max-w-[480px] flex-col justify-center px-[4px] py-[16px] text-[var(--text-n1)]"
      >
        <header class="mb-[20px] flex items-center gap-[10px]">
          <CrmIcon name="iconicon_crmbot" width="32px" height="32px" color="var(--primary-8)" />
          <h2 class="text-[21px] font-semibold leading-[30px]">{{ t('aiChat.welcome') }}</h2>
        </header>
        <div class="flex flex-col gap-[8px]">
          <button
            v-for="(key, index) in suggestions"
            :key="key"
            type="button"
            class="flex w-full items-center gap-[12px] rounded-[12px] border border-solid border-[var(--text-n8)] bg-[var(--text-n10)] px-[12px] py-[10px] text-left active:bg-[var(--primary-7)]"
            @click="emit('prompt', key)"
          >
            <CrmIcon :name="icons[index]" width="24px" height="24px" class="shrink-0" />
            <span class="flex min-w-0 flex-1 flex-col gap-[2px]">
              <strong class="text-[15px] font-semibold leading-[20px]">{{ t('aiChat.short.' + key) }}</strong>
              <span class="text-[13px] leading-[19px] text-[var(--text-n2)] [overflow-wrap:anywhere]">{{
                t('aiChat.' + key)
              }}</span>
            </span>
            <van-icon name="arrow" size="14" color="var(--text-n4)" />
          </button>
        </div>
      </section>

      <template v-else>
        <AiMobileMessage
          v-for="message in messages"
          :key="message.id"
          :message="message"
          :is-generating="runtime.state.loading.value && message.id === latestMessageId"
        />
        <div v-if="showThreadLoading" class="flex w-full items-start gap-[8px] [&+&]:mt-[16px]">
          <CrmIcon
            name="iconicon_crmbot"
            width="32px"
            height="32px"
            color="linear-gradient(180deg, #00A6AB 0%, #3370FF 70.19%)"
          />

          <div class="min-w-0 flex-1">
            <AiMobileLoadingBlock />
          </div>
        </div>
      </template>
    </div>

    <div
      v-if="showBackToBottom"
      class="ai-mobile-thread__back-to-bottom absolute bottom-[12px] right-[12px] z-[1]"
      @click="scrollToBottom"
    >
      <CrmIcon name="iconicon_arrow_down" width="16px" height="16px" color="var(--text-n2)" />
    </div>
  </div>
</template>

<script setup lang="ts">
  import { computed, nextTick, onMounted, ref, watch } from 'vue';
  import { useResizeObserver } from '@vueuse/core';

  import { useAiBusiness, useAiChatRuntime } from '@lib/shared/ai-chat';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import AiMobileLoadingBlock from '../blocks/AiMobileLoadingBlock.vue';
  import AiMobileMessage from './AiMobileMessage.vue';

  const props = withDefaults(
    defineProps<{
      scrollToBottomKey?: string | number;
    }>(),
    {
      scrollToBottomKey: '',
    }
  );

  const emit = defineEmits<{ (e: 'prompt', key: string): void }>();
  const runtime = useAiChatRuntime();
  const { t } = useI18n();
  const threadRef = ref<HTMLElement | null>(null);
  const shouldStickToBottom = ref(true);
  const messages = computed(() => runtime.state.messages.value);
  const latestMessage = computed(() => messages.value.at(-1));
  const latestMessageId = computed(() => latestMessage.value?.id);
  const { suggestions } = useAiBusiness(runtime);
  const icons = ['icon-ai', 'icon-ai3', 'icon-ai2', 'icon-ai4'];
  const showThreadLoading = computed(() => {
    const lastMessage = messages.value.at(-1);

    if (!runtime.state.loading.value || !lastMessage) {
      return false;
    }

    return lastMessage.role !== 'assistant';
  });

  const showBackToBottom = computed(() => messages.value.length > 0 && !shouldStickToBottom.value);

  function isNearBottom(): boolean {
    const el = threadRef.value;

    if (!el) {
      return true;
    }

    return el.scrollHeight - el.scrollTop - el.clientHeight <= 48;
  }

  function handleScroll(): void {
    shouldStickToBottom.value = isNearBottom();
  }

  async function scrollToBottom(): Promise<void> {
    await nextTick();

    const el = threadRef.value;

    if (!el) {
      return;
    }

    el.scrollTop = el.scrollHeight;
    shouldStickToBottom.value = true;
  }

  // 输入区换行或软键盘改变可用高度时，只跟随已经停在底部的对话。
  useResizeObserver(threadRef, () => {
    if (messages.value.length && shouldStickToBottom.value) scrollToBottom();
  });

  watch(
    () => JSON.stringify(messages.value.map((message) => [message.id, message.parts.length, message.parts.at(-1)])),
    () => {
      if (latestMessage.value?.role === 'user') {
        scrollToBottom();
        return;
      }

      if (shouldStickToBottom.value) {
        scrollToBottom();
      }
    },
    { flush: 'post' }
  );

  // 生成结束时正文会重新排版，即便消息长度没有变化也要保持原来的跟随状态。
  watch([showThreadLoading, runtime.state.loading], () => {
    if (shouldStickToBottom.value) {
      scrollToBottom();
    }
  });

  watch(
    () => props.scrollToBottomKey,
    async (key) => {
      if (!key) {
        return;
      }

      await scrollToBottom();
    },
    { flush: 'post' }
  );

  onMounted(async () => {
    await nextTick();

    if (props.scrollToBottomKey || messages.value.length > 0) {
      await scrollToBottom();
    }
  });
</script>

<style scoped lang="less">
  .ai-mobile-thread__back-to-bottom {
    display: flex;
    justify-content: center;
    align-items: center;
    padding: 0;
    width: 32px;
    height: 32px;
    border: 0;
    border-radius: 50%;
    background: var(--text-n10);
    box-shadow: 0 4px 10px -1px #6467671a;
  }
</style>
