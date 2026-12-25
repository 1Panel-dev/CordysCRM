<template>
  <div
    v-if="props.part.text"
    ref="markdownRef"
    class="ai-chat-block ai-chat-block-markdown"
    :class="{ 'ai-chat-block-markdown--thinking': isThinkingBlock }"
    @click="handleMarkdownClick"
  >
    <template v-if="isThinkingBlock">
      <n-collapse v-model:expanded-names="expandedNames" arrow-placement="right">
        <n-collapse-item :title="t('aiChat.thinking')" :name="partId">
          <div v-html="blocks[0].html" />
        </n-collapse-item>
      </n-collapse>
    </template>

    <template v-else>
      <template v-for="(block, i) in blocks" :key="i">
        <div v-if="block.type === 'markdown'" class="ai-answer" v-html="block.html" />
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
          downloadable
          @copy-text="legacyCopy"
        />
        <AiScenario v-else-if="answer && block.closed" v-slot="{ label, checked, update }" :text="block.text">
          <n-checkbox class="option" :checked="checked" @update:checked="update">{{ label }}</n-checkbox>
        </AiScenario>
        <div v-else class="whitespace-pre-wrap">{{ block.text }}</div>
      </template>
    </template>
  </div>
</template>

<script setup lang="ts">
  import { NCheckbox, NCollapse, NCollapseItem } from 'naive-ui';

  import AiAnswerChart from '@lib/shared/ai-chat/AiAnswerChart.vue';
  import AiDraft from '@lib/shared/ai-chat/AiDraft.vue';
  import AiScenario from '@lib/shared/ai-chat/AiScenario.vue';
  import { getSourceLabels, renderMarkdownBlocks } from '@lib/shared/ai-chat/utils/markdown';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AiAnswerSource } from '@lib/shared/models/ai';

  import useLegacyCopy from '@/hooks/useLegacyCopy';

  import '@lib/shared/ai-chat/answer.less';
  import { disposeAiChartBlock, initializeAiCharts, renderAiChartBlock } from './utils/aiChart';
  import type { ReasoningUIPart, TextUIPart } from 'ai';
  import DOMPurify from 'dompurify';
  import mermaid from 'mermaid';

  // 避免每个 markdown block 都重复 initialize
  const mermaidState = mermaid as typeof mermaid & {
    __aiChatInitialized?: boolean;
  };

  function initializeMermaid(): void {
    if (mermaidState.__aiChatInitialized) {
      return;
    }

    mermaid.initialize({
      startOnLoad: false,
      securityLevel: 'strict',
      theme: 'default',
    });
    mermaidState.__aiChatInitialized = true;
  }

  const props = defineProps<{
    part: TextUIPart | ReasoningUIPart;
    index?: number;
    isGenerating?: boolean;
    answer?: boolean;
    richAnswer?: boolean;
    sources?: AiAnswerSource[];
  }>();

  const { t } = useI18n();
  const { legacyCopy } = useLegacyCopy();
  const partId = computed(() => `${props.part.type}_${props.index ?? 0}`);
  const markdownRef = ref<HTMLElement | null>(null);
  const expandedNames = ref<string[]>(props.isGenerating ? [partId.value] : []);
  const isThinkingBlock = computed(() => props.part.type === 'reasoning');
  const mermaidIdPrefix = `ai-mermaid-${Math.random().toString(36).slice(2)}`;

  initializeMermaid();
  initializeAiCharts();

  watch(
    () => partId.value,
    (id) => {
      expandedNames.value = props.isGenerating ? [id] : [];
    }
  );

  watch(
    () => props.isGenerating,
    (isGenerating) => {
      expandedNames.value = isGenerating ? [partId.value] : [];
    }
  );

  const answer = computed(() => Boolean(props.answer && !props.isGenerating));
  const blocks = computed(() =>
    renderMarkdownBlocks(props.part.text, {
      copyText: t('common.copy'),
      reasoning: isThinkingBlock.value,
      answer: answer.value,
      richAnswer: props.richAnswer,
      copyTableText: answer.value ? t('aiChat.copyTable') : undefined,
      sourceLabels: getSourceLabels(props.sources, t),
    })
  );

  async function renderAiCharts(): Promise<void> {
    await nextTick();

    const markdownElement = markdownRef.value;
    if (!markdownElement) {
      return;
    }

    const chartBlocks = markdownElement.querySelectorAll<HTMLElement>('[data-ai-chart]');

    chartBlocks.forEach((block) => {
      renderAiChartBlock(block, t('crmViewSelect.counts'));
    });
  }

  function disposeAiCharts(): void {
    markdownRef.value?.querySelectorAll<HTMLElement>('.ai-chart__render').forEach((item) => {
      disposeAiChartBlock(item);
      // 当只有其他段落更新时，原图表的 DOM 会被复用，需要允许重新初始化。
      item.parentElement?.removeAttribute('data-rendered');
    });
  }

  async function renderMermaid(): Promise<void> {
    await nextTick();

    const markdownElement = markdownRef.value;
    if (!markdownElement) {
      return;
    }

    const mermaidBlocks = markdownElement.querySelectorAll<HTMLElement>('[data-ai-mermaid]');

    mermaidBlocks.forEach((block, index) => {
      const source = block.querySelector<HTMLElement>('.ai-mermaid__source')?.textContent?.trim();
      const renderTarget = block.querySelector<HTMLElement>('.ai-mermaid__render');

      if (!source || !renderTarget || block.dataset.rendered === source) {
        return;
      }

      mermaid
        .render(`${mermaidIdPrefix}-${index}`, source)
        .then(({ svg }) => {
          renderTarget.innerHTML = DOMPurify.sanitize(svg, {
            USE_PROFILES: { svg: true, svgFilters: true },
          });
          block.dataset.rendered = source;
          block.classList.remove('ai-mermaid--error');
        })
        .catch(() => {
          block.classList.add('ai-mermaid--error');
        });
    });
  }

  async function renderDynamicBlocks(): Promise<void> {
    await Promise.all([renderMermaid(), renderAiCharts()]);
  }

  async function handleMarkdownClick(event: MouseEvent): Promise<void> {
    if (!(event.target instanceof Element)) {
      return;
    }

    const table = event.target.closest('[data-ai-table-copy]')?.nextElementSibling;
    if (table instanceof HTMLTableElement) {
      // 复制为可直接粘贴到表格的文本，避免单元格换行错列或被解释为公式。
      const rows = Array.from(table.rows, (row) =>
        Array.from(row.cells, (cell) => {
          const value = cell.innerText.replace(/[\r\n\t]+/g, ' ').trim();
          return /^[=+@-]/.test(value) && !/^[+-]\d+(?:\.\d+)?%?$/.test(value) ? `'${value}` : value;
        }).join('\t')
      );
      await legacyCopy(rows.join('\n'));
      return;
    }

    const copyButton = event.target.closest('[data-ai-code-copy]');

    if (!(copyButton instanceof HTMLElement)) {
      return;
    }

    const code = copyButton.parentElement?.nextElementSibling?.textContent;

    if (code) {
      await legacyCopy(code);
    }
  }

  onMounted(renderDynamicBlocks);
  onBeforeUnmount(disposeAiCharts);
  const html = computed(() => blocks.value.map((block) => block.html).join('\0'));
  watch(html, disposeAiCharts, { flush: 'pre' });

  watch(
    html,
    () => {
      renderDynamicBlocks().catch(() => undefined);
    },
    { flush: 'post' }
  );
</script>

<style scoped lang="scss">
  .ai-chat-block-markdown {
    // 基础块级排版
    :deep(p),
    :deep(blockquote),
    :deep(hr),
    :deep(ol),
    :deep(pre),
    :deep(ul),
    :deep(.ai-code-block),
    :deep(.ai-chart),
    :deep(.ai-table-wrapper),
    :deep(.ai-mermaid) {
      margin: 0 0 12px;
    }

    // 标题
    :deep(h1),
    :deep(h2),
    :deep(h3),
    :deep(h4),
    :deep(h5),
    :deep(h6) {
      margin: 24px 0 10px;
      font-weight: 600;
      color: var(--text-n1);
      line-height: 1.35;
    }
    :deep(h1) {
      padding-bottom: 8px;
      font-size: 24px;
    }
    :deep(h2) {
      padding-bottom: 6px;
      font-size: 20px;
    }
    :deep(h3) {
      font-size: 18px;
    }
    :deep(h4) {
      font-size: 16px;
    }
    :deep(h5) {
      font-size: 14px;
    }
    :deep(h6) {
      font-size: 14px;
      color: var(--text-n3);
    }

    // 列表
    :deep(ul) {
      padding-left: 24px;
    }
    :deep(ul) {
      list-style: disc;
    }
    :deep(ol) {
      padding-left: 4em;
      list-style: decimal;
    }
    :deep(ul ul),
    :deep(ol ul) {
      list-style: circle;
    }
    :deep(ol ol),
    :deep(ul ol) {
      list-style: lower-alpha;
    }
    :deep(li + li) {
      margin-top: 4px;
    }
    :deep(li > p) {
      margin: 0;
    }

    // 行内元素
    :deep(a) {
      text-decoration: none;
      color: var(--primary-8);
    }
    :deep(a:hover) {
      text-decoration: underline;
    }
    :deep(strong) {
      font-weight: 600;
    }
    :deep(del) {
      color: var(--text-n3);
    }
    :deep(img) {
      max-width: 100%;
      border-radius: 4px;
    }

    // 代码
    :deep(code) {
      padding: 2px 4px;
      font-size: 12px;
      border-radius: 4px;
      background: var(--text-n8);
    }
    :deep(pre) {
      overflow: auto;
      border-radius: 6px;
      background: var(--text-n9);
    }
    :deep(pre code) {
      padding: 0;
      background: transparent;
    }
    :deep(.ai-code-block) {
      padding: 0;
      border-radius: 6px;
      background: var(--text-n9);
    }
    :deep(.ai-code-block__header) {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding: 6px 10px;
      font-size: 12px;
      border-bottom: 1px solid var(--text-n8);
      color: var(--text-n4);
      gap: 8px;
    }
    :deep(.ai-code-block__lang) {
      overflow: hidden;
      min-width: 0;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    :deep(.ai-code-block__lang:empty::before) {
      content: 'text';
    }
    :deep(.ai-code-block__copy) {
      padding: 0;
      font-size: 12px;
      border: 0;
      color: var(--primary-8);
      background: transparent;
      flex: none;
      cursor: pointer;
    }
    :deep(.ai-code-block__body) {
      display: block;
      overflow: auto;
      padding: 10px 12px;
      background: transparent;
    }

    // 公式和图表
    :deep(.katex-display) {
      overflow-x: auto;
      overflow-y: hidden;
      padding: 2px 0;
    }
    :deep(.ai-chart),
    :deep(.ai-mermaid) {
      overflow: auto;
      padding: 12px;
      border: 1px solid var(--text-n8);
      border-radius: 6px;
      background: var(--text-n10);
    }
    :deep(.ai-chart) {
      min-width: 280px;
      height: 360px;
    }
    :deep(.ai-chart__source) {
      display: none;
    }
    :deep(.ai-chart__render) {
      height: 100%;
    }
    :deep(.ai-mermaid__source) {
      display: none;
    }
    :deep(.ai-mermaid__render) {
      min-width: 240px;
      text-align: center;
    }
    :deep(.ai-mermaid__render svg) {
      max-width: 100%;
      height: auto;
    }
    :deep(.ai-mermaid--error .ai-mermaid__source) {
      display: block;
      margin: 0;
      padding: 0;
      white-space: pre-wrap;
      color: var(--error-red);
      background: transparent;
    }
    :deep(.ai-chart--error) {
      height: auto;
    }
    :deep(.ai-chart--error .ai-chart__source) {
      display: block;
      margin: 0;
      padding: 0;
      white-space: pre-wrap;
      color: var(--error-red);
      background: transparent;
    }

    // 引用、分割线、表格
    :deep(blockquote) {
      padding: 0 0 0 12px;
      border-left: 4px solid var(--text-n8);
      color: var(--text-n3);
    }
    :deep(hr) {
      height: 1px;
      border: 0;
      background: var(--text-n8);
    }
    :deep(.ai-table-wrapper) {
      overflow-x: auto;
      width: 100%;
      max-width: 100%;
    }
    :deep(table) {
      width: 100%;
      font-size: 14px;
      border-top: 1px solid var(--text-n9);
      border-bottom: 1px solid var(--text-n9);
      background: var(--text-n10);
      border-collapse: collapse;
    }
    :deep(.ai-table-wrapper table) {
      width: max-content;
      min-width: 100%;
    }
    :deep(th),
    :deep(td) {
      padding: 0 10px;
      height: 46px;
      border-top: 1px solid var(--text-n9);
      border-bottom: 1px solid var(--text-n9);
      text-align: left;
      vertical-align: middle;
    }
    :deep(th) {
      font-weight: 500;
      white-space: nowrap;
      color: var(--text-n4);
      background: var(--text-n10);
    }
    :deep(td) {
      max-width: 320px;
      overflow-wrap: anywhere;
      white-space: normal;
      color: var(--text-n1);
      background: var(--text-n10);
      word-break: break-word;
    }
  }
  .ai-chat-block-markdown--thinking {
    width: 100%;
    color: var(--text-n2);
    :deep(.n-collapse) {
      width: 100%;
    }
    :deep(.n-collapse-item) {
      margin-left: 0;
    }
    :deep(.n-collapse-item__header) {
      min-width: 0;
    }
    :deep(.n-collapse-item__header .n-collapse-item__header-main) {
      overflow: hidden;
      min-width: 0;
      max-width: 100%;
      color: var(--text-n2);
    }
    :deep(.n-collapse-item__content-wrapper .n-collapse-item__content-inner) {
      padding-top: 8px;
      color: var(--text-n2);
    }
    :deep(.n-collapse-item__content-wrapper .n-collapse-item__content-inner *) {
      color: inherit;
    }
  }
</style>
