<template>
  <div
    v-if="part.text"
    class="ai-chat-block ai-mobile-markdown"
    :class="{ 'ai-mobile-markdown--thinking': isThinkingBlock }"
  >
    <van-collapse v-if="isThinkingBlock" v-model="activeNames" :border="false">
      <van-collapse-item :name="partId" :title="t('aiChat.thinking')">
        <div class="ai-reasoning" @click="handleMarkdownClick" v-html="blocks[0].html" />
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
    @media (max-width: 640px) {
      :deep(.ai-answer .ai-table-wrapper td:first-child) {
        text-wrap: balance;
      }
      :deep(.ai-answer .ai-table-wrapper .ai-source-name) {
        min-width: 32px;
        min-height: 32px;
        text-wrap: balance;
      }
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
