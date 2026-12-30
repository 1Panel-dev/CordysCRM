<template>
  <div ref="threadRef" class="relative h-full">
    <n-scrollbar ref="threadScrollbarRef" class="h-full" content-class="min-h-full flex" @scroll="handleScroll">
      <div
        ref="threadContentRef"
        class="mx-auto w-full min-w-0 max-w-[888px] p-[24px]"
        :class="{ 'flex items-center justify-center': messages.length === 0 }"
        @click.capture="handleDisclosure"
        @mouseup.left="offerQuote"
        @keyup.shift="offerQuote"
      >
        <div v-if="messages.length === 0" class="w-full min-w-0 max-w-[624px]">
          <slot name="empty">
            <n-empty :description="props.emptyText" />
          </slot>
        </div>

        <template v-else>
          <AiMessage
            v-for="message in messages"
            :key="message.id"
            :message="message"
            :is-generating="runtime.state.loading.value && message.id === latestMessageId"
          />
          <article v-if="showThreadLoading" aria-label="CORDYS AI">
            <AiExecution :generating="true" />
          </article>
        </template>
      </div>
    </n-scrollbar>

    <n-button
      v-if="quote && canQuote"
      round
      size="small"
      class="base-box-shadow absolute z-[1]"
      :style="{ left: quote.x + 'px', top: quote.y + 'px', backgroundColor: 'var(--text-n10)' }"
      @mousedown.prevent
      @click="insertQuote"
    >
      <template #icon>
        <CrmIcon type="iconicon_chat" :size="15" />
      </template>
      {{ t('aiChat.quoteSelection') }}
    </n-button>

    <n-button
      v-if="showBackToBottom"
      circle
      :aria-label="t('aiChat.backToBottom')"
      :title="t('aiChat.backToBottom')"
      class="base-box-shadow absolute bottom-[16px] right-[24px] z-[1]"
      @click="scrollToBottom"
    >
      <template #icon>
        <CrmIcon type="iconicon_arrow_down" :size="16" />
      </template>
    </n-button>
  </div>
</template>

<script setup lang="ts">
  import { useEventListener, useResizeObserver } from '@vueuse/core';
  import { NButton, NEmpty, NScrollbar, ScrollbarInst } from 'naive-ui';

  import { useAiChatRuntime } from '@lib/shared/ai-chat';
  import AiExecution from '@lib/shared/ai-chat/AiExecution.vue';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import AiMessage from './AiMessage.vue';

  const props = withDefaults(
    defineProps<{
      /**
       * 是否在用户处于底部附近时跟随新消息滚动。
       * 用户主动往上看历史时不会被强行拉回底部。
       */
      autoScroll?: boolean;
      scrollToBottomKey?: string | number;
      emptyText?: string;
    }>(),
    {
      autoScroll: true,
      scrollToBottomKey: '',
      emptyText: '',
    }
  );

  const runtime = useAiChatRuntime();
  const { t } = useI18n();
  const threadRef = ref<HTMLElement | null>(null);
  const threadScrollbarRef = ref<ScrollbarInst>();
  const threadContentRef = ref<HTMLElement | null>(null);
  const shouldStickToBottom = ref(true);

  const messages = computed(() => runtime.state.messages.value);
  const latestMessage = computed(() => messages.value.at(-1));
  const latestMessageId = computed(() => latestMessage.value?.id);
  const showThreadLoading = computed(() => runtime.state.loading.value && latestMessage.value?.role === 'user');
  const showBackToBottom = computed(() => messages.value.length > 0 && !shouldStickToBottom.value);

  const quote = ref<{ x: number; y: number; text: string }>();
  const canQuote = computed(
    () =>
      runtime.state.status.value === 'ready' &&
      !runtime.state.pendingConfirm.value &&
      !runtime.state.selectedMcps.value.length
  );
  function clearQuote(): void {
    quote.value = undefined;
  }
  function offerQuote(): void {
    const selection = window.getSelection();
    const thread = threadRef.value;
    if (!thread || !canQuote.value || !selection?.rangeCount || selection.isCollapsed) return;
    const range = selection.getRangeAt(0);
    const start = range.startContainer;
    const answer = (start instanceof Element ? start : start.parentElement)?.closest('.ai-answer');
    if (!answer || !thread.contains(answer) || !answer.contains(range.endContainer)) return;
    const text = selection.toString().trim();
    if (!text) return;
    const bounds = thread.getBoundingClientRect();
    const rect = range.getBoundingClientRect();
    if (!rect.height) return;
    // 上方空间不足时避开整个多行选区，并将气泡留在可视区域内。
    const top = rect.top - bounds.top;
    quote.value = {
      x: Math.max(4, Math.min(rect.left - bounds.left, bounds.width - 156)),
      y: top >= 40 ? top - 36 : Math.min(rect.bottom - bounds.top + 4, bounds.height - 36),
      text,
    };
  }

  function insertQuote(): void {
    if (!quote.value || !canQuote.value) return;
    const draft = runtime.state.input.value;
    const citation = quote.value.text.replace(/^/gm, '> ');
    window.getSelection()?.removeAllRanges();
    clearQuote();
    runtime.setInput(`${citation}\n\n${draft}`);
  }

  useEventListener(document, 'selectionchange', () => {
    if (quote.value && window.getSelection()?.toString().trim() !== quote.value.text) clearQuote();
  });
  useEventListener(document, 'keydown', (event) => {
    if (event.key === 'Escape') clearQuote();
  });

  function updateStickToBottom(): void {
    const thread = threadRef.value;
    const content = threadContentRef.value;
    if (thread && content) {
      shouldStickToBottom.value = content.getBoundingClientRect().bottom - thread.getBoundingClientRect().bottom <= 2;
    }
  }

  let lastScrollTop = 0;
  function handleScroll(event: Event): void {
    const { scrollTop } = event.target as HTMLElement;
    if (scrollTop !== lastScrollTop) clearQuote();
    // 自动下滚的事件到达时，表格可能又长高了。只有向上滚动才退出跟随。
    if (!props.autoScroll || !shouldStickToBottom.value || scrollTop < lastScrollTop) updateStickToBottom();
    lastScrollTop = scrollTop;
  }

  // 手动展开过程时保留当前阅读位置，避免新增内容把展开行推到视口外。
  function handleDisclosure(event: MouseEvent): void {
    if (event.target instanceof Element && event.target.closest('[data-ai-execution][aria-expanded="false"]')) {
      shouldStickToBottom.value = false;
      // 短会话展开后仍可能未撑满视口，此时 ResizeObserver 不一定触发。
      requestAnimationFrame(updateStickToBottom);
    }
  }

  function scrollToBottom(): void {
    shouldStickToBottom.value = true;
    if (threadContentRef.value && messages.value.length) {
      threadScrollbarRef.value?.scrollTo({ top: threadContentRef.value.scrollHeight });
    }
  }

  // 同时观察可用高度和正文排版，覆盖输入区换行、过程收起和图表异步渲染。
  useResizeObserver([threadRef, threadContentRef], () => {
    if (props.autoScroll && shouldStickToBottom.value) {
      scrollToBottom();
    } else {
      updateStickToBottom();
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
