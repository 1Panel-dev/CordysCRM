<template>
  <div
    v-if="part.text"
    class="ai-chat-block ai-mobile-markdown"
    :class="{ 'ai-mobile-markdown--thinking': isThinkingBlock }"
  >
    <van-collapse v-if="isThinkingBlock" v-model="activeNames" :border="false">
      <van-collapse-item :name="partId" :title="t('aiChat.thinking')">
        <div @click="handleMarkdownClick" v-html="blocks[0].html" />
      </van-collapse-item>
    </van-collapse>
    <template v-else>
      <template v-for="(block, i) in blocks" :key="i">
        <div v-if="block.type === 'markdown'" class="ai-answer" @click="handleMarkdownClick" v-html="block.html" />
        <AiAnswerChart
          v-else-if="block.type === 'chart'"
          :chart="answer ? block.chart : undefined"
          :text="block.text"
        />
        <AiDraft
          v-else-if="block.type === 'draft'"
          :text="block.text"
          :ready="answer && block.closed && !!block.text.trim()"
          :generating="isGenerating"
          @copy-text="copyText"
        />
        <AiScenario v-else-if="answer && block.closed" v-slot="{ label, checked, update }" :text="block.text">
          <van-checkbox class="option" shape="square" :model-value="checked" @update:model-value="update">
            {{ label }}
          </van-checkbox>
        </AiScenario>
        <div v-else class="whitespace-pre-wrap">{{ block.text }}</div>
      </template>
    </template>
  </div>
</template>

<script setup lang="ts">
  import { showToast } from 'vant';

  import AiAnswerChart from '@lib/shared/ai-chat/AiAnswerChart.vue';
  import AiDraft from '@lib/shared/ai-chat/AiDraft.vue';
  import AiScenario from '@lib/shared/ai-chat/AiScenario.vue';
  import { getSourceLabels, renderMarkdownBlocks } from '@lib/shared/ai-chat/utils/markdown';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AiAnswerSource } from '@lib/shared/models/ai';

  import '@lib/shared/ai-chat/answer.less';
  import type { ReasoningUIPart, TextUIPart } from 'ai';

  const props = defineProps<{
    part: TextUIPart | ReasoningUIPart;
    index?: number;
    isGenerating?: boolean;
    answer?: boolean;
    richAnswer?: boolean;
    sources?: AiAnswerSource[];
  }>();

  const { t } = useI18n();
  const partId = computed(() => `${props.part.type}_${props.index ?? 0}`);
  const isThinkingBlock = computed(() => props.part.type === 'reasoning');
  const activeNames = ref<string[]>(props.isGenerating ? [partId.value] : []);
  const answer = computed(() => Boolean(props.answer && !props.isGenerating));
  const blocks = computed(() =>
    renderMarkdownBlocks(props.part.text, {
      copyText: t('common.copy'),
      reasoning: isThinkingBlock.value,
      answer: answer.value,
      richAnswer: props.richAnswer,
      sourceLabels: getSourceLabels(props.sources, t),
    })
  );

  async function copyText(text: string) {
    try {
      await navigator.clipboard.writeText(text);
      showToast(t('common.copySuccess'));
    } catch {
      showToast(t('common.copyNotSupport'));
    }
  }

  async function handleMarkdownClick(event: MouseEvent): Promise<void> {
    if (!(event.target instanceof HTMLElement)) {
      return;
    }

    const copyButton = event.target.closest('[data-ai-code-copy]');

    if (!(copyButton instanceof HTMLElement)) {
      return;
    }

    const code = copyButton.parentElement?.nextElementSibling?.textContent;

    if (code) await copyText(code);
  }

  watch(
    () => partId.value,
    (id) => {
      activeNames.value = props.isGenerating ? [id] : [];
    }
  );

  watch(
    () => props.isGenerating,
    (isGenerating) => {
      activeNames.value = isGenerating ? [partId.value] : [];
    }
  );
</script>

<style scoped lang="less">
  .ai-mobile-markdown {
    overflow: hidden;
    width: 100%;
    font-size: 14px;
    color: var(--text-n1);
    line-height: 1.65;
    word-break: break-word;
    :deep(p),
    :deep(blockquote),
    :deep(hr),
    :deep(ol),
    :deep(pre),
    :deep(table),
    :deep(ul),
    :deep(.ai-code-block) {
      margin: 0 0 10px;
    }
    :deep(p:last-child),
    :deep(ol:last-child),
    :deep(ul:last-child),
    :deep(pre:last-child),
    :deep(table:last-child) {
      margin-bottom: 0;
    }
    :deep(h1),
    :deep(h2),
    :deep(h3),
    :deep(h4),
    :deep(h5),
    :deep(h6) {
      margin: 14px 0 8px;
      font-weight: 600;
      color: var(--text-n1);
      line-height: 1.35;
    }
    :deep(h1) {
      font-size: 20px;
    }
    :deep(h2) {
      font-size: 18px;
    }
    :deep(h3) {
      font-size: 16px;
    }
    :deep(h4),
    :deep(h5),
    :deep(h6) {
      font-size: 14px;
    }
    :deep(ul),
    :deep(ol) {
      padding-left: 20px;
    }
    :deep(ul) {
      list-style: disc;
    }
    :deep(ol) {
      list-style: decimal;
    }
    :deep(blockquote) {
      padding: 8px 10px;
      border-left: 3px solid var(--primary-8);
      color: var(--text-n3);
      background: var(--text-n9);
    }
    :deep(a) {
      text-decoration: none;
      color: var(--primary-8);
      word-break: break-all;
    }
    :deep(table) {
      display: block;
      overflow-x: auto;
      width: 100%;
      border-top: 1px solid var(--text-n9);
      border-bottom: 1px solid var(--text-n9);
      white-space: nowrap;
      background: var(--text-n10);
      border-spacing: 0;
      border-collapse: collapse;
    }
    :deep(th),
    :deep(td) {
      padding: 0 10px;
      height: 46px;
      border-top: 1px solid var(--text-n9);
      border-bottom: 1px solid var(--text-n9);
      text-align: left;
    }
    :deep(th) {
      font-weight: 500;
      color: var(--text-n4);
      background: var(--text-n10);
    }
    :deep(td) {
      color: var(--text-n1);
      background: var(--text-n10);
    }
    @media (max-width: 640px) {
      :deep(.ai-answer .ai-table-wrapper .ai-source-name) {
        min-width: 32px;
        min-height: 32px;
        text-wrap: balance;
      }
      // 横滑查阅日期、金额时保留记录名称。普通表格和单行摘要沿用原布局。
      :deep(.ai-table-wrapper table:not(.ai-snapshot):has(td:first-child:not(:last-child) > .ai-source-name)) {
        --ai-name-width: min(38vw, 180px);
        th:first-child,
        td:first-child {
          position: sticky;
          left: 0;
          z-index: 1;
          min-width: var(--ai-name-width);
          max-width: var(--ai-name-width);
          background-color: var(--text-n10);
          box-shadow: 1px 0 var(--text-n8);
        }
        // 滑到末尾时让最后一列填满余下的窄屏空间，避免前一列露出零散数字。
        th:last-child,
        td:last-child {
          min-width: calc(min(100cqi, 420px) - var(--ai-name-width));
        }
      }
    }
    :deep(code:not(.hljs)) {
      padding: 1px 4px;
      border-radius: 3px;
      color: var(--primary-8);
      background: var(--primary-7);
    }
    :deep(.ai-code-block) {
      overflow: hidden;
      border: 1px solid var(--text-n8);
      border-radius: 6px;
      background: var(--text-n9);
    }
    :deep(.ai-code-block__header) {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding: 6px 8px;
      font-size: 12px;
      color: var(--text-n4);
      background: var(--text-n8);
    }
    :deep(.ai-code-block__copy) {
      padding: 0;
      border: 0;
      color: var(--primary-8);
      background: transparent;
    }
    :deep(.ai-code-block__body) {
      display: block;
      overflow-x: auto;
      padding: 10px;
      max-width: 100%;
      font-size: 12px;
      white-space: pre;
      line-height: 1.55;
    }
    :deep(.katex-display) {
      overflow-x: auto;
      overflow-y: hidden;
    }
  }
  .ai-mobile-markdown--thinking {
    color: var(--text-n2);
    :deep(.van-collapse) {
      width: 100%;
    }
    :deep(.van-cell) {
      padding: 0;
      color: var(--text-n2);
      background: transparent;
    }
    :deep(.van-cell::after) {
      display: none;
    }
    :deep(.van-cell__title) {
      margin-right: 4px;
      max-width: calc(100% - 20px);
      flex: none;
    }
    :deep(.van-collapse-item__content) {
      padding-right: 0;
      padding-left: 0;
      color: var(--text-n2);
    }
  }
</style>
