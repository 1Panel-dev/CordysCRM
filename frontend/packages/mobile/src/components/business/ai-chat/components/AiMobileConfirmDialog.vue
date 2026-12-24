<template>
  <van-dialog
    v-if="confirm.confirmation"
    v-model:show="showDialog"
    :title="title"
    :show-cancel-button="true"
    :confirm-button-text="t('aiChat.confirmExecute')"
    :cancel-button-text="t('aiChat.confirmCancel')"
    :before-close="submitConfirm"
  >
    <div class="max-h-[60vh] overflow-y-auto px-[16px] pb-[4px] pt-[12px]">
      <p class="mb-[12px] text-[13px] text-[var(--text-n2)]">{{ t('aiChat.confirmWarning') }}</p>
      <div v-for="(item, index) in confirmItems" :key="index" class="mb-[12px]">
        <AiConfirmDetails :item="item" />
        <p v-if="item.hint" class="mt-[4px] text-[13px] text-[var(--text-n2)]">{{ item.hint }}</p>
      </div>
    </div>
  </van-dialog>

  <section
    v-else
    class="question-panel"
    :aria-label="title"
    :aria-busy="submitting"
    :style="{ marginBottom: keyboardInset + 'px' }"
  >
    <header class="flex items-center justify-between gap-[8px] text-[13px] text-[var(--text-n2)]" aria-live="polite">
      <span>{{ title }}</span>
      <span v-if="reviewing">{{ t('aiChat.reviewAnswers') }}</span>
      <span v-else class="shrink-0 tabular-nums">{{ index + 1 }} / {{ confirmItems.length }}</span>
    </header>

    <div :key="index" class="min-h-0 overflow-y-auto overscroll-contain">
      <template v-if="current">
        <h3 class="mb-[6px] text-[16px] font-semibold leading-[24px]">
          {{ current.title || current.prompt }}
          <span v-if="multiple" class="text-[13px] font-normal text-[var(--text-n2)]">{{
            t('aiChat.multiChoice')
          }}</span>
        </h3>
        <p v-if="current.hint" class="mb-[8px] text-[13px] text-[var(--text-n2)]">{{ current.hint }}</p>
        <van-field
          v-if="searchable"
          v-model="query"
          clearable
          left-icon="search"
          :label="t('aiChat.filterOptions')"
          label-class="sr-only"
          :placeholder="t('aiChat.filterOptions')"
          :disabled="submitting"
          :border="false"
          class="question-input mb-[8px]"
        />
        <van-field
          v-if="current.textInput"
          v-model="textValues[index]"
          type="textarea"
          rows="1"
          :label="current.title || current.prompt"
          label-class="sr-only"
          :autosize="{ maxHeight: 112 }"
          :disabled="submitting"
          :maxlength="2000"
          :placeholder="t('common.pleaseInput')"
          :border="false"
          class="question-input"
        />
        <p v-else-if="!visibleOptions.length" role="status" class="p-[12px] text-center text-[var(--text-n2)]">
          {{ t('aiChat.noMatchingOptions') }}
        </p>
        <van-checkbox-group v-else-if="multiple" v-model="multipleValues[index]" :disabled="submitting">
          <van-checkbox
            v-for="option in visibleOptions"
            :key="option.value"
            :name="option.value"
            shape="square"
            class="option"
            :class="{ selected: multipleValues[index]?.includes(option.value) }"
          >
            {{ option.label }}
            <small v-if="option.description" class="description">{{ option.description }}</small>
          </van-checkbox>
        </van-checkbox-group>
        <van-radio-group v-else v-model="singleValues[index]" :disabled="submitting">
          <van-radio
            v-for="option in visibleOptions"
            :key="option.value"
            :name="option.value"
            class="option"
            :class="{ selected: singleValues[index] === option.value }"
          >
            {{ option.label }}
            <small v-if="option.description" class="description">{{ option.description }}</small>
          </van-radio>
        </van-radio-group>
      </template>
      <template v-else-if="reviewing">
        <AiConfirmDetails v-if="confirm.values && Object.keys(confirm.values).length" :values="confirm.values" />
        <button
          v-for="(item, field) in confirmItems"
          :key="field"
          type="button"
          class="review-field"
          :disabled="submitting"
          @click="index = field"
        >
          <span class="min-w-0 flex-1">
            <small class="description">{{ item.title || item.prompt }}</small>
            <span class="whitespace-pre-wrap">{{ answerLabels(field).join('\n') }}</span>
          </span>
          <van-icon name="edit" color="var(--text-n2)" />
        </button>
        <p class="mt-[12px] text-[13px] text-[var(--text-n2)]">{{ t('aiChat.questionWarning') }}</p>
      </template>
      <p v-else>{{ t('aiChat.completeFields') }}</p>
    </div>
    <footer class="flex items-center gap-[8px]">
      <van-button size="small" plain round :disabled="submitting" @click="submitConfirm('cancel')">
        {{ t('aiChat.confirmCancel') }}
      </van-button>
      <span class="flex-1" />
      <van-button v-if="index" size="small" plain round :disabled="submitting" @click="index--">
        {{ t('aiChat.previousQuestion') }}
      </van-button>
      <van-button
        v-if="reviewing"
        type="primary"
        size="small"
        round
        :disabled="!response"
        :loading="submitting"
        @click="authorize"
      >
        {{ t('aiChat.authorizeCreate') }}
      </van-button>
      <van-button v-else type="primary" size="small" round :disabled="!answered || submitting" @click="advance">
        {{ t(willReview ? 'aiChat.reviewAnswers' : 'aiChat.nextQuestion') }}
      </van-button>
    </footer>
  </section>
</template>

<script setup lang="ts">
  import { useEventListener } from '@vueuse/core';
  import { showFailToast } from 'vant';

  import { useAiChatRuntime } from '@lib/shared/ai-chat';
  import AiConfirmDetails from '@lib/shared/ai-chat/AiConfirmDetails.vue';
  import useAiConfirmation from '@lib/shared/ai-chat/composables/useAiConfirmation';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AgentChatConfirmData } from '@lib/shared/models/ai';

  const props = defineProps<{ confirm: AgentChatConfirmData }>();
  const { t } = useI18n();
  const runtime = useAiChatRuntime();
  const showDialog = ref(true);
  const submitting = ref(false);
  const {
    title,
    confirmItems,
    singleValues,
    multipleValues,
    textValues,
    response,
    page: index,
    question: current,
    multiple,
    reviewing,
    answered,
    willReview,
    advance,
    answerLabels,
    query,
    searchable,
    visibleOptions,
  } = useAiConfirmation(() => props.confirm);

  const keyboardInset = ref(0);
  const viewport = window.visualViewport;
  if (viewport && !props.confirm.confirmation) {
    const updateInset = () => {
      const overlap = window.innerHeight - viewport.height - viewport.offsetTop;
      keyboardInset.value = overlap > 80 && viewport.scale === 1 ? Math.round(overlap) : 0;
    };
    useEventListener(viewport, 'resize', updateInset);
    useEventListener(viewport, 'scroll', updateInset);
    updateInset();
  }

  async function submitConfirm(action: string): Promise<boolean> {
    if (
      submitting.value ||
      !props.confirm.dialogId ||
      props.confirm.dialogId !== runtime.state.pendingConfirm.value?.dialogId
    )
      return false;
    // 补齐字段可能直接授权创建，只能在复核页显式提交。
    if (action === 'confirm' && !props.confirm.confirmation && !reviewing.value) return false;
    const request = action === 'confirm' ? response.value : { outcome: 'CANCELLED' as const, answers: {} };
    if (!request) {
      showFailToast(t('aiChat.completeFields'));
      return false;
    }
    try {
      submitting.value = true;
      await runtime.confirm(props.confirm, request);
      return true;
    } catch (error) {
      showFailToast((error instanceof Error && error.message) || t('common.operationFailed'));
      return false;
    } finally {
      submitting.value = false;
    }
  }

  function authorize(event: MouseEvent) {
    if (event.detail > 1 || response.value?.outcome !== 'ANSWERED') return;
    submitConfirm('confirm');
  }
</script>

<style scoped lang="less">
  .question-panel {
    display: flex;
    margin: 0 12px;
    padding: 14px 16px max(12px, env(safe-area-inset-bottom));
    width: min(768px, calc(100% - 24px));
    min-height: 0;
    max-height: 60%;
    border: 1px solid var(--text-n7);
    border-radius: 18px 18px 0 0;
    color: var(--text-n1);
    background: var(--text-n10);
    flex-direction: column;
    gap: 12px;
    align-self: center;
    line-height: 20px;
    overflow-wrap: anywhere;
    :deep(.van-button) {
      padding: 0 12px;
      min-height: 36px;
      font-size: 13px;
    }
  }
  .question-input {
    padding: 8px 12px;
    font-size: 16px;
    border-radius: 12px;
    background: var(--text-n9);
  }
  .option {
    padding: 10px 12px;
    min-height: 44px;
    border: 1px solid var(--text-n8);
    border-radius: 12px;
    & + & {
      margin-top: 6px;
    }
    &.selected {
      border-color: var(--primary-2);
      background: var(--primary-7);
    }
  }
  .description {
    display: block;
    font-size: 13px;
    color: var(--text-n2);
  }
  .review-field {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 10px 0;
    width: 100%;
    border-bottom: 1px solid var(--text-n8);
    text-align: left;
  }
</style>
