<template>
  <div class="relative h-full">
    <div ref="threadRef" class="h-full overflow-y-auto px-[16px] pb-[14px]" @scroll="handleScroll">
      <section
        v-if="messages.length === 0"
        class="mx-auto flex min-h-full max-w-[480px] flex-col justify-center px-[4px] py-[16px] text-[var(--text-n1)]"
      >
        <header class="mb-[20px] flex items-center gap-[10px]">
          <CrmIcon name="iconicon_crmbot" width="32px" height="32px" color="var(--primary-8)" />
          <h2 class="text-[21px] font-semibold leading-[30px]">{{ t('aiChat.welcome') }}</h2>
        </header>
        <van-tabs
          v-if="canSwitchGroup"
          v-model:active="promptGroup"
          type="card"
          class="mb-[16px]"
          color="var(--primary-8)"
        >
          <van-tab name="sales" :title="t('aiChat.sales')" />
          <van-tab name="management" :title="t('aiChat.management')" />
        </van-tabs>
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

      <div
        v-else
        ref="threadContentRef"
        class="mx-auto flow-root max-w-[768px] pt-[16px]"
        @click.capture="handleDisclosure"
      >
        <AiMobileMessage
          v-for="message in messages"
          :key="message.id"
          :message="message"
          :is-generating="runtime.state.loading.value && message.id === latestMessageId"
        />
        <article v-if="showThreadLoading" class="mt-[16px]">
          <AiExecution :generating="true" />
        </article>
      </div>
    </div>

    <van-button
      v-if="showBackToBottom"
      native-type="button"
      round
      :aria-label="t('aiChat.backToBottom')"
      class="ai-mobile-thread__back-to-bottom bottom-[12px] right-[12px] z-[1]"
      @click="scrollToBottom"
    >
      <CrmIcon name="iconicon_arrow_down" width="16px" height="16px" color="var(--text-n2)" />
    </van-button>
  </div>
</template>

<script setup lang="ts">
  import { useResizeObserver } from '@vueuse/core';

  import { useAiBusiness, useAiChatRuntime } from '@lib/shared/ai-chat';
  import AiExecution from '@lib/shared/ai-chat/AiExecution.vue';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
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
  const threadContentRef = ref<HTMLElement | null>(null);
  const shouldStickToBottom = ref(true);
  const messages = computed(() => runtime.state.messages.value);
  const latestMessage = computed(() => messages.value.at(-1));
  const latestMessageId = computed(() => latestMessage.value?.id);
  const { suggestions, canSwitchGroup, promptGroup } = useAiBusiness(runtime);
  const icons = ['icon-ai', 'icon-ai3', 'icon-ai2', 'icon-ai4'];
  const showThreadLoading = computed(() => runtime.state.loading.value && latestMessage.value?.role === 'user');
  const showBackToBottom = computed(() => messages.value.length > 0 && !shouldStickToBottom.value);

  let lastScrollTop = 0;
  function handleScroll(): void {
    const el = threadRef.value;
    if (el) {
      // 忽略流式内容增长时迟到的自动下滚事件，用户向上滚动仍可暂停跟随。
      if (!shouldStickToBottom.value || el.scrollTop < lastScrollTop) {
        shouldStickToBottom.value = el.scrollHeight - el.scrollTop - el.clientHeight <= 2;
      }
      lastScrollTop = el.scrollTop;
    }
  }

  // 手动展开过程时保留当前阅读位置，避免新增内容把展开行推到视口外。
  function handleDisclosure(event: MouseEvent): void {
    if (event.target instanceof Element && event.target.closest('[data-ai-execution][aria-expanded="false"]')) {
      shouldStickToBottom.value = false;
      requestAnimationFrame(handleScroll);
    }
  }

  function scrollToBottom(): void {
    shouldStickToBottom.value = true;
    const el = threadRef.value;
    if (el && messages.value.length) {
      el.scrollTop = el.scrollHeight;
    }
  }

  // 输入区、软键盘和消息排版都会改变可用空间，只在贴底时跟随。
  useResizeObserver([threadRef, threadContentRef], () => {
    if (shouldStickToBottom.value) {
      scrollToBottom();
    } else {
      handleScroll();
    }
  });

  onMounted(scrollToBottom);
  watch(
    [latestMessageId, () => props.scrollToBottomKey],
    ([id, key], [previousId, previousKey]) => {
      if ((key && key !== previousKey) || (id !== previousId && latestMessage.value?.role === 'user')) {
        scrollToBottom();
      }
    },
    { flush: 'post' }
  );
</script>

<style scoped lang="less">
  .ai-mobile-thread__back-to-bottom {
    position: absolute;
    padding: 0;
    width: 40px;
    height: 40px;
    border-color: var(--text-n8);
    background: var(--text-n10);
    box-shadow: 0 4px 10px -1px var(--text-n8);
  }
</style>
