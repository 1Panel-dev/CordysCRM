<template>
  <section class="question-panel" :aria-label="title" :aria-busy="!!submitting">
    <div class="question-card">
      <header class="flex flex-wrap items-center justify-between gap-[8px] text-[13px] text-[var(--text-n2)]">
        <span>{{ title }}</span>
        <span v-if="question" aria-live="polite">
          {{ t('aiChat.questionProgress', { current: page + 1, total: confirmItems.length }) }}
        </span>
      </header>

      <div :key="page" ref="body" class="question-body" tabindex="-1">
        <template v-if="question">
          <div class="question-heading">
            <h3 class="text-[16px] font-semibold">{{ question.title || question.prompt }}</h3>
            <span v-if="multiple" class="text-[13px] text-[var(--text-n2)]">{{ t('aiChat.multipleAnswers') }}</span>
            <n-input
              v-if="searchable"
              v-model:value="query"
              class="ml-auto max-w-[200px]"
              size="small"
              clearable
              round
              :placeholder="t('aiChat.filterOptions')"
              :input-props="{ 'aria-label': t('aiChat.filterOptions') }"
              :disabled="!!submitting"
            />
          </div>
          <p v-if="question.hint" class="mb-[10px] whitespace-pre-wrap text-[13px] text-[var(--text-n2)]">{{
            question.hint
          }}</p>
          <n-input
            v-if="question.textInput"
            v-model:value="textValues[page]"
            type="textarea"
            :autosize="{ minRows: 2, maxRows: 4 }"
            :maxlength="2000"
            :input-props="{ 'aria-label': question.title || question.prompt }"
            :placeholder="t('common.pleaseInput')"
            :disabled="!!submitting"
            @keydown="onTextKeydown"
          />
          <p v-else-if="!visibleOptions.length" class="p-[12px] text-center text-[var(--text-n2)]" role="status">
            {{ t('aiChat.noMatchingOptions') }}
          </p>
          <n-checkbox-group
            v-else-if="multiple"
            v-model:value="multipleValues[page]"
            :aria-label="question.title || question.prompt"
            :disabled="!!submitting"
            class="choices"
            :class="{ 'choices--many': searchable }"
          >
            <n-checkbox v-for="option in visibleOptions" :key="option.value" :value="option.value" class="choice">
              {{ option.label }}
              <span v-if="option.description" class="block text-[13px] text-[var(--text-n2)]">
                {{ option.description }}
              </span>
            </n-checkbox>
          </n-checkbox-group>
          <n-radio-group
            v-else
            v-model:value="singleValues[page]"
            :name="confirm.dialogId"
            :aria-label="question.title || question.prompt"
            :disabled="!!submitting"
            class="choices"
            :class="{ 'choices--many': searchable }"
          >
            <n-radio v-for="option in visibleOptions" :key="option.value" :value="option.value" class="choice">
              {{ option.label }}
              <span v-if="option.description" class="block text-[13px] text-[var(--text-n2)]">
                {{ option.description }}
              </span>
            </n-radio>
          </n-radio-group>
        </template>

        <template v-else-if="response">
          <AiConfirmDetails v-if="confirm.values && Object.keys(confirm.values).length" :values="confirm.values" />
          <h3 class="my-[8px] font-semibold">{{ t('aiChat.reviewAnswers') }}</h3>
          <div v-for="(item, index) in confirmItems" :key="item.prompt" class="answer-row">
            <span class="text-[var(--text-n2)]">{{ item.title || item.prompt }}</span>
            <div class="min-w-0 whitespace-pre-wrap">
              <div v-for="value in answerLabels(index)" :key="value">{{ value }}</div>
            </div>
            <n-button
              text
              type="primary"
              :aria-label="t('aiChat.editAnswer', { name: item.title || item.prompt })"
              :disabled="!!submitting"
              @click="page = index"
            >
              {{ t('common.edit') }}
            </n-button>
          </div>
        </template>
        <p v-else>{{ t('aiChat.completeFields') }}</p>
      </div>

      <p v-if="!question && response" class="text-[13px] text-[var(--text-n2)]">{{ t('aiChat.questionWarning') }}</p>
      <footer class="flex flex-wrap items-center gap-[8px]">
        <n-button
          class="mr-auto"
          quaternary
          round
          :loading="submitting === 'CANCELLED'"
          :disabled="!!submitting"
          @click="submit({ outcome: 'CANCELLED', answers: {} })"
        >
          {{ t('aiChat.confirmCancel') }}
        </n-button>
        <n-button v-if="page > 0" secondary round :disabled="!!submitting" @click="page--">
          {{ t('aiChat.previousQuestion') }}
        </n-button>
        <n-button v-if="question" type="primary" round :disabled="!answered || !!submitting" @click="advance">
          {{ t(willReview ? 'aiChat.reviewAnswers' : 'aiChat.nextQuestion') }}
        </n-button>
        <n-button
          v-else-if="response"
          type="primary"
          round
          :disabled="!!submitting"
          :loading="submitting === 'ANSWERED'"
          @click="authorize"
        >
          {{ t('aiChat.authorizeCreate') }}
        </n-button>
      </footer>
    </div>
  </section>
</template>

<script setup lang="ts">
  import { NButton, NCheckbox, NCheckboxGroup, NInput, NRadio, NRadioGroup, useMessage } from 'naive-ui';

  import { useAiChatRuntime } from '@lib/shared/ai-chat';
  import AiConfirmDetails from '@lib/shared/ai-chat/AiConfirmDetails.vue';
  import useAiConfirmation from '@lib/shared/ai-chat/composables/useAiConfirmation';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AgentChatConfirmData, AgentChatConfirmRequest } from '@lib/shared/models/ai';

  const props = defineProps<{ confirm: AgentChatConfirmData }>();
  const { t } = useI18n();
  const message = useMessage();
  const runtime = useAiChatRuntime();
  const {
    title,
    confirmItems,
    singleValues,
    multipleValues,
    textValues,
    response,
    page,
    question,
    multiple,
    answered,
    willReview,
    advance,
    answerLabels,
    query,
    searchable,
    visibleOptions,
  } = useAiConfirmation(() => props.confirm);
  const body = ref<HTMLElement>();
  const submitting = ref<AgentChatConfirmRequest['outcome']>();

  function onTextKeydown(event: KeyboardEvent) {
    if (event.key !== 'Enter' || event.isComposing || event.shiftKey) return;
    event.preventDefault();
    if (!event.repeat && !submitting.value) advance();
  }

  async function submit(request: AgentChatConfirmRequest) {
    if (
      submitting.value ||
      !props.confirm.dialogId ||
      props.confirm.dialogId !== runtime.state.pendingConfirm.value?.dialogId
    )
      return;
    submitting.value = request.outcome;
    try {
      await runtime.confirm(props.confirm, request);
    } catch (error) {
      submitting.value = undefined;
      message.error((error instanceof Error && error.message) || t('common.operationFailed'));
    }
  }

  // 最终回答可直接授权创建。切换到复核页不提交，也不接收上一步的双击。
  function authorize(event: MouseEvent) {
    if (event.detail > 1 || page.value !== confirmItems.value.length || response.value?.outcome !== 'ANSWERED') return;
    submit(response.value);
  }

  watchPostEffect(() => {
    const container = body.value;
    if (!container) return;
    const selected = container.querySelector<HTMLElement>('input:checked, [aria-checked="true"]');
    const first = container.querySelector<HTMLElement>('textarea, input, [role="checkbox"]');
    (selected ?? first ?? container).focus({ preventScroll: true });
    selected?.scrollIntoView({ block: 'nearest' });
  });
</script>

<style lang="less" scoped>
  .question-panel {
    display: flex;
    margin: 0 auto;
    padding: 0 24px 24px;
    width: 100%;
    max-width: 888px;
    min-height: 0;
    max-height: 65%;
  }
  .question-card {
    container-type: inline-size;
    display: flex;
    overflow-y: auto;
    padding: 16px;
    width: 100%;
    min-width: 0;
    border: 1px solid var(--text-n7);
    border-radius: 16px;
    color: var(--text-n1);
    box-shadow: 0 3px 14px color-mix(in srgb, var(--text-n1) 7%, transparent);
    flex-direction: column;
    gap: 12px;
    overflow-wrap: anywhere;
    line-height: 1.5;
  }
  .question-body {
    overflow-y: auto;
    min-height: 64px;
    outline: none;
    overscroll-behavior: contain;
  }
  .question-heading {
    position: sticky;
    top: 0;
    z-index: 1;
    display: flex;
    align-items: center;
    padding-bottom: 10px;
    background: var(--text-n10);
    flex-wrap: wrap;
    gap: 8px;
  }
  .choices {
    display: grid;
    width: 100%;
    grid-template-columns: minmax(0, 1fr);
    gap: 4px;
    &.choices--many {
      @container (min-width: 560px) {
        grid-template-columns: repeat(2, minmax(0, 1fr));
      }
    }
    .choice {
      display: flex;
      align-items: flex-start;
      padding: 9px 12px;
      border-radius: 8px;
      line-height: 22px;
      white-space: normal;
      cursor: pointer;
      &:hover {
        background: var(--text-n9);
      }
      &:focus-visible,
      &:has(:focus-visible) {
        outline: 1px solid var(--primary-8);
        outline-offset: -1px;
      }
      &:has(:checked),
      &[aria-checked='true'] {
        background: var(--primary-7);
      }
    }
  }
  .answer-row {
    display: grid;
    grid-template-columns: min(26%, 120px) minmax(0, 1fr) auto;
    align-items: baseline;
    gap: 12px;
    padding: 9px 0;
    & + & {
      border-top: 1px solid var(--text-n8);
    }
  }
</style>
