<template>
  <article
    class="ai-chat-message group"
    :class="{ 'ai-chat-message--user': isUser, 'ai-chat-message--editing': isEditing }"
    :aria-label="isUser ? t('aiChat.you') : 'CORDYS AI'"
    @click="handleSourceClick"
  >
    <div v-if="isUser" class="mt-[4px] shrink-0">
      <slot name="avatar" :message="message">
        <CrmAvatar :size="32" />
      </slot>
    </div>
    <slot v-else name="avatar" :message="message" />
    <div class="flex min-w-0 flex-1 flex-col" :class="isUser && !isEditing ? 'items-end' : 'items-stretch'">
      <AiContext
        v-if="isUser && (messageContext?.page || messageContext?.references?.length)"
        :context="messageContext"
        class="mb-[6px] justify-end"
      />
      <template v-if="isEditing">
        <div class="ai-chat-message__bubble">
          <div class="ai-chat-message__edit" @keydown.esc="handleEditEscape">
            <AiComposer
              ref="editComposerRef"
              class="!bg-transparent !p-0 !shadow-none"
              :initial-content="editContent"
              :initial-mcps="messageMcps"
              :mcp-options="messageMcps"
              :show-attachments="false"
              :show-footer="false"
              :sync-runtime="false"
              submit-mode="emit"
              @change="handleEditChange"
              @submit="handleEditSubmit"
            />
            <div class="mt-[10px] flex flex-wrap items-center justify-between gap-[8px]">
              <div class="flex min-w-0 items-center gap-[4px] text-[12px] text-[var(--text-n2)]">
                <CrmIcon type="iconicon_info_circle" :size="14" />
                <span>{{ t('aiChat.editRestartTip') }}</span>
              </div>
              <div class="ml-auto flex gap-[8px]">
                <n-button round size="small" :disabled="runtime.state.loading.value" @click="cancelEdit">
                  {{ t('common.cancel') }}
                </n-button>
                <n-button
                  type="primary"
                  size="small"
                  round
                  :disabled="!canSubmitEdit"
                  :loading="runtime.state.loading.value"
                  @click="handleEditButtonClick"
                >
                  {{ t('aiChat.send') }}
                </n-button>
              </div>
            </div>
          </div>
        </div>
      </template>

      <template v-else>
        <AiAttachmentList
          v-if="messageAttachments.length"
          class="mb-[8px]"
          :class="{ 'justify-end': isUser }"
          :attachments="messageAttachments"
        />

        <div v-if="isUser && textParts.length" class="ai-chat-message__bubble">
          <AiTextBlock v-for="(part, index) in textParts" :key="index" :part="part" :mcps="messageMcps" />
        </div>
        <AiExecution v-else-if="!isUser" v-slot="{ part, index }" :message="message" :generating="isGenerating">
          <AiMarkdownBlock
            :part="part"
            :index="index"
            :is-generating="isGenerating && part.type === 'text'"
            :answer="part.type === 'text' && message.metadata?.finishReason === 'completed'"
            :sources="message.metadata?.sources"
            :rich-answer="message.metadata?.richAnswer"
          />
        </AiExecution>
      </template>

      <div v-if="showActions" class="ai-chat-message__actions" :class="{ 'justify-end': isUser }">
        <template v-for="action in messageActions" :key="action.key">
          <n-popover
            v-if="action.key === 'dislike'"
            ref="feedbackPopovers"
            :show="showDislikeForm"
            trigger="click"
            placement="bottom"
            internal-trap-focus
            @update:show="setDislikeFormVisible"
          >
            <template #trigger>
              <n-tooltip :delay="300" :disabled="showDislikeForm">
                <template #trigger>
                  <n-button
                    quaternary
                    size="small"
                    :disabled="submittingFeedback"
                    :aria-pressed="feedback === false"
                    :aria-label="action.tooltipContent"
                    :aria-expanded="showDislikeForm"
                    aria-haspopup="dialog"
                  >
                    <CrmIcon :type="action.iconType" :size="16" :color="actionColor(action.key)" />
                  </n-button>
                </template>
                {{ action.tooltipContent }}
              </n-tooltip>
            </template>
            <section
              class="feedback-form max-h-[calc(50vh-32px)] w-[356px] max-w-[calc(100vw-48px)] overflow-y-auto overscroll-contain py-[4px]"
              role="dialog"
              :aria-label="t('aiChat.feedbackReasonTitle')"
            >
              <header class="mb-[12px] flex items-center gap-[8px]">
                <strong class="text-[var(--text-n1)]">{{ t('aiChat.feedbackReasonTitle') }}</strong>
                <span class="text-[12px] text-[var(--text-n2)]">{{ t('aiChat.multipleAnswers') }}</span>
                <n-button
                  quaternary
                  circle
                  size="small"
                  class="ml-auto"
                  :aria-label="t('common.cancel')"
                  @click="showDislikeForm = false"
                >
                  <CrmIcon type="iconicon_close" :size="16" />
                </n-button>
              </header>
              <div class="mb-[12px] flex flex-wrap gap-[8px]">
                <n-button
                  v-for="reason in feedbackReasons"
                  :key="reason"
                  class="feedback-option"
                  size="small"
                  :type="reasons.includes(reason) ? 'primary' : 'default'"
                  :secondary="reasons.includes(reason)"
                  :aria-pressed="reasons.includes(reason)"
                  :aria-expanded="reason === 'OTHER' ? descriptionRequired : undefined"
                  :disabled="submittingFeedback"
                  @click="toggleReason(reason)"
                >
                  {{ t(feedbackReasonLabels[reason]) }}
                </n-button>
              </div>
              <template v-if="descriptionRequired">
                <div class="mb-[6px] text-[13px] text-[var(--text-n1)]">{{ descriptionLabel }}</div>
                <n-input
                  v-model:value="description"
                  type="textarea"
                  :rows="2"
                  :resizable="false"
                  :placeholder="t('aiChat.feedbackDescriptionPlaceholder')"
                  :input-props="{ 'aria-label': descriptionLabel, 'aria-required': true }"
                  :maxlength="feedbackDescriptionLimit"
                  :count-graphemes="(text) => Array.from(text).length"
                  show-count
                  :disabled="submittingFeedback"
                  @paste="handleDescriptionPaste"
                />
              </template>
              <p
                v-if="showReviewHint || descriptionRequired"
                class="mb-[14px] mt-[6px] text-[12px] leading-[18px] text-[var(--text-n2)]"
              >
                <span v-if="showReviewHint" class="block">{{ t('aiChat.feedbackReview') }}</span>
                <span v-if="descriptionRequired">{{ t('aiChat.feedbackPrivacy') }}</span>
              </p>
              <n-button
                class="feedback-submit"
                type="primary"
                block
                :disabled="!canSubmitDislike"
                :loading="submittingFeedback"
                @click="submitDislikeMessage"
              >
                {{ t('aiChat.feedbackSubmit') }}
              </n-button>
            </section>
          </n-popover>
          <n-tooltip v-else :delay="300">
            <template #trigger>
              <n-button
                quaternary
                size="small"
                :disabled="action.key === 'like' && submittingFeedback"
                :aria-pressed="action.key === 'like' ? feedback === true : undefined"
                :aria-label="action.tooltipContent"
                @click="handleActionSelect(action.key)"
              >
                <CrmIcon :type="action.iconType" :size="16" :color="actionColor(action.key)" />
              </n-button>
            </template>
            {{ action.tooltipContent }}
          </n-tooltip>
        </template>

        <n-tooltip v-if="tokenUsageText" :delay="200">
          <template #trigger>
            <n-button quaternary size="small" :aria-label="tokenUsageText">
              <CrmIcon type="iconicon_info_circle" :size="15" />
            </n-button>
          </template>
          {{ tokenUsageText }}
        </n-tooltip>
      </div>
    </div>
    <CrmModal
      v-if="source"
      :show="true"
      :title="t('aiChat.sourcePreview', { type: t('aiChat.entity.' + source.type) })"
      :width="480"
      :footer="false"
      @update:show="source = undefined"
    >
      <AiSourcePreview
        :key="source.type + source.id"
        :source="source"
        :load="sourceRequests[source.type]"
        :can-read="canReference"
        :use-approval="(formType) => useApprovalOperation({ formType, dataActionMap: {} })"
      />
    </CrmModal>
  </article>
</template>

<script setup lang="ts">
  import { NButton, NInput, NPopover, NTooltip, type PopoverInst, useMessage } from 'naive-ui';

  import {
    type AiChatMessage,
    type AiComposerSubmitPayload,
    canRetryAiChatMessage,
    getAiChatMessageCopyText,
    getAiChatMessageText,
    useAiChatRuntime,
  } from '@lib/shared/ai-chat';
  import AiExecution from '@lib/shared/ai-chat/AiExecution.vue';
  import AiSourcePreview from '@lib/shared/ai-chat/AiSourcePreview.vue';
  import useAiFeedback from '@lib/shared/ai-chat/composables/useAiFeedback';
  import { feedbackDescriptionLimit, feedbackReasonLabels, feedbackReasons } from '@lib/shared/ai-chat/feedback';
  import { getClickedAnswerSource } from '@lib/shared/ai-chat/utils/message';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { formatThousands } from '@lib/shared/method';
  import type { AiAnswerSource } from '@lib/shared/models/ai';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import CrmModal from '@/components/pure/crm-modal/index.vue';
  import CrmAvatar from '@/components/business/crm-avatar/index.vue';
  import AiMarkdownBlock from '../blocks/AiMarkdownBlock.vue';
  import AiTextBlock from '../blocks/AiTextBlock.vue';
  import AiAttachmentList from './AiAttachmentList.vue';
  import AiComposer from './AiComposer.vue';
  import AiContext from './AiContext.vue';

  import {
    cancelAgentChatFeedback,
    dislikeAgentChat,
    getContractDetail,
    getCustomer,
    getCustomerContact,
    getFollowPlanDetail,
    getFollowRecordDetail,
    getLead,
    getOpportunityDetail,
    likeAgentChat,
  } from '@/api/modules';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useLegacyCopy from '@/hooks/useLegacyCopy';

  import useAiModelOptions from '../composables/useAiModelOptions';
  import { canReference } from '../composables/useAiPageContext';

  const props = defineProps<{
    message: AiChatMessage;
    isGenerating?: boolean;
  }>();

  interface AiMessageAction {
    key: 'copy' | 'retry' | 'edit' | 'like' | 'dislike';
    iconType: string;
    tooltipContent: string;
    visible: boolean;
  }

  const { t } = useI18n();
  const Message = useMessage();
  const runtime = useAiChatRuntime();
  const { selectedModel } = useAiModelOptions();
  const { legacyCopy } = useLegacyCopy();

  const isUser = computed(() => props.message.role === 'user');

  const source = shallowRef<AiAnswerSource>();
  const sourceRequests = {
    customer: getCustomer,
    contact: getCustomerContact,
    contract: getContractDetail,
    lead: getLead,
    opportunity: getOpportunityDetail,
    followRecord: getFollowRecordDetail,
    followPlan: getFollowPlanDetail,
  };

  function handleSourceClick(event: MouseEvent) {
    const selected = getClickedAnswerSource(props.message, event);
    if (selected) source.value = selected;
  }

  const messageContext = computed(() => props.message.metadata?.context);

  const isEditing = ref(false);
  const editContent = ref('');
  const editComposerRef = ref<InstanceType<typeof AiComposer> | null>(null);

  const canSubmitEdit = computed(() => editContent.value.trim().length > 0 && !runtime.state.loading.value);
  const isGenerating = computed(() => Boolean(props.isGenerating));
  const copyableText = computed(() => getAiChatMessageCopyText(props.message));
  const canCopy = computed(() => copyableText.value.length > 0);
  const canShowActionArea = computed(() => !isEditing.value && (isUser.value || !isGenerating.value));
  const tokenUsageText = computed(() =>
    props.message.metadata?.tokens
      ? t('aiChat.tokensUsed', { tokens: formatThousands(props.message.metadata.tokens) })
      : ''
  );

  const {
    canFeedback,
    feedback,
    showDislikeForm,
    showReviewHint,
    submittingFeedback,
    reasons,
    description,
    descriptionRequired,
    descriptionLabel,
    canSubmitDislike,
    toggleReason,
    handleLikeMessage,
    setDislikeFormVisible,
    submitDislikeMessage,
  } = useAiFeedback(() => props.message, { likeAgentChat, dislikeAgentChat, cancelAgentChatFeedback }, Message.success);

  function handleDescriptionPaste(event: ClipboardEvent) {
    const { target, clipboardData } = event;
    if (!(target instanceof HTMLTextAreaElement) || !clipboardData) return;

    // 自定义计数时 NInput 会拒绝整次超长粘贴，只截取粘贴内容，保留选区两侧的原文。
    const { value, selectionStart, selectionEnd } = target;
    const retained = value.slice(0, selectionStart) + value.slice(selectionEnd);
    const remaining = feedbackDescriptionLimit - Array.from(retained).length;
    const pasted = Array.from(clipboardData.getData('text/plain').replace(/\r\n?/g, '\n'));
    if (pasted.length <= remaining) return;

    event.preventDefault();
    if (remaining <= 0) return;
    target.setRangeText(pasted.slice(0, remaining).join(''), selectionStart, selectionEnd, 'end');
    description.value = target.value;
  }

  // 弹层位于操作按钮循环中。说明框展开或收起后，按实际高度重新计算弹出方向。
  const feedbackPopovers = ref<PopoverInst[]>([]);
  watch(descriptionRequired, () => feedbackPopovers.value[0]?.syncPosition(), { flush: 'post' });

  function actionColor(key: string): string | undefined {
    if ((key === 'like' && feedback.value === true) || (key === 'dislike' && feedback.value === false)) {
      return 'var(--primary-8)';
    }

    return undefined;
  }

  const messageAttachments = computed(() => props.message.metadata?.attachments ?? []);
  const messageMcps = computed(() => props.message.metadata?.mcps ?? []);

  const textParts = computed(() => props.message.parts.filter((part) => part.type === 'text'));
  const canRetry = computed(() => !runtime.state.loading.value && canRetryAiChatMessage(props.message));

  watch(
    () => props.message.id,
    () => {
      isEditing.value = false;
      editContent.value = '';
    }
  );

  // 重试
  async function handleRetry(): Promise<void> {
    await runtime.retry(props.message.id, { model: selectedModel.value ?? undefined });
  }

  async function handleCopyMessage(): Promise<void> {
    const text = copyableText.value;

    if (!text.trim()) {
      return;
    }

    await legacyCopy(text);
  }

  function startEdit(): void {
    editContent.value = getAiChatMessageText(props.message, '\n').trim();
    isEditing.value = true;
    nextTick(() => editComposerRef.value?.focusInput());
  }

  const messageActions = computed(
    () =>
      [
        {
          key: 'copy',
          iconType: 'iconicon_file_copy',
          tooltipContent: t('common.copy'),
          visible: canCopy.value && (isUser.value || !isGenerating.value),
        },
        {
          key: 'retry',
          iconType: 'iconicon_refresh',
          tooltipContent: t('common.retry'),
          visible: canRetry.value,
        },
        {
          key: 'like',
          iconType: 'iconicon_good',
          tooltipContent: t('aiChat.like'),
          visible: canFeedback.value,
        },
        {
          key: 'dislike',
          iconType: 'iconicon_bad',
          tooltipContent: t('aiChat.dislike'),
          visible: canFeedback.value,
        },
        {
          key: 'edit',
          iconType: 'iconicon_edit',
          tooltipContent: t('common.edit'),
          visible: isUser.value && !runtime.state.loading.value,
        },
      ].filter((action) => action.visible) as AiMessageAction[]
  );

  const showActions = computed(
    () => canShowActionArea.value && (messageActions.value.length > 0 || tokenUsageText.value)
  );

  async function handleActionSelect(key: string) {
    switch (key) {
      case 'copy':
        await handleCopyMessage();
        break;
      case 'retry':
        await handleRetry();
        break;
      case 'edit':
        startEdit();
        break;
      case 'like':
        await handleLikeMessage();
        break;
      default:
        break;
    }
  }

  function cancelEdit(): void {
    isEditing.value = false;
    editContent.value = '';
  }

  function handleEditEscape(event: KeyboardEvent): void {
    if (event.isComposing || event.defaultPrevented) return;
    event.stopPropagation();
    cancelEdit();
  }

  function handleEditChange(payload: AiComposerSubmitPayload): void {
    editContent.value = payload.content;
  }

  async function handleEditSubmit(payload?: AiComposerSubmitPayload): Promise<void> {
    if (!canSubmitEdit.value) {
      return;
    }

    const editPayload = payload ?? editComposerRef.value?.getSubmitPayload();
    const content = (editPayload?.content ?? editContent.value).trim();

    if (!content) {
      return;
    }

    isEditing.value = false;
    editContent.value = '';
    await runtime.edit(props.message.id, content, {
      model: selectedModel.value ?? undefined,
      mcps: editPayload?.options?.mcps ?? [],
    });
  }

  async function handleEditButtonClick(): Promise<void> {
    await handleEditSubmit();
  }
</script>

<style scoped lang="scss">
  .ai-chat-message {
    margin-bottom: 30px;
    min-width: 0;
    &:last-child {
      margin-bottom: 0;
    }
  }
  .feedback-form {
    font-size: 14px;
    line-height: 22px;
    .feedback-submit:disabled {
      color: var(--text-n2);
      background: var(--text-n8);
      opacity: 1;
    }
    .feedback-option {
      min-height: 30px;
      font-size: 13px;
      border-radius: var(--border-radius-small);
      &[aria-pressed='true'] {
        box-shadow: inset 0 0 0 1px var(--primary-3);
      }
    }
  }
  .ai-chat-message__actions {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    margin: 7px -6px 0;
    color: var(--text-n3);
    :deep(.n-button) {
      padding: 0;
      width: 32px;
      height: 32px;
      border-radius: 7px;
      color: inherit;
      &:hover,
      &:focus-visible {
        color: var(--text-n1);
      }
    }
  }
  .ai-chat-message__bubble :deep(.ai-chat-block + .ai-chat-block) {
    margin-top: 8px;
  }
  .ai-chat-message--user {
    display: flex;
    flex-direction: row-reverse;
    align-items: flex-start;
    margin-bottom: 10px;
    gap: 10px;
    :deep(.n-avatar:not(:has(img))) {
      color: var(--primary-8);
      background: var(--primary-7);
    }
    .ai-chat-message__actions {
      margin-top: 2px;
    }
    &:not(.ai-chat-message--editing) .ai-chat-message__bubble {
      padding: 9px 16px;
      max-width: min(100%, 660px);
      font-size: 15px;
      border-radius: 18px;
      color: var(--text-n1);
      line-height: 1.7;
      overflow-wrap: anywhere;
      background: var(--text-n9);
    }
  }
  .ai-chat-message__edit {
    margin-bottom: 18px;
    padding: 14px 16px;
    border: 1px solid var(--text-n7);
    border-radius: 16px;
    background: var(--text-n10);
  }
  @media (hover: hover) {
    .ai-chat-message--user:not(:hover, :focus-within) .ai-chat-message__actions {
      opacity: 0;
    }
  }
</style>
