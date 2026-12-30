<template>
  <article
    class="relative w-full min-w-0 [&+&]:mt-[20px]"
    :class="{ 'pr-[40px]': isUser }"
    :aria-label="isUser ? t('aiChat.yourMessage') : 'CORDYS AI'"
    @click="handleSourceClick"
  >
    <CrmAvatar v-if="isUser" is-user :is-word="false" :size="32" class="!absolute right-0 top-[4px]" />
    <div class="flex min-w-0 flex-col" :class="isUser ? 'items-end' : 'items-stretch'">
      <div
        v-if="isUser && (messageContext?.page || messageContext?.references?.length)"
        class="mb-[8px] flex max-w-full flex-wrap justify-end gap-[6px]"
      >
        <AiMobilePageTag v-if="messageContext.page" :context="messageContext" />
        <van-tag v-for="item in messageContext.references" :key="referenceKey(item)" plain size="large">
          <span class="min-w-0 whitespace-normal [overflow-wrap:anywhere]">
            {{ t('aiChat.entity.' + item.type) }} · {{ referenceLabel(item, messageContext.references ?? []) }}
          </span>
        </van-tag>
      </div>
      <AiMobileAttachmentList
        v-if="messageAttachments.length"
        class="mb-[8px] max-w-full"
        :attachments="messageAttachments"
      />

      <div v-if="isUser && textParts.length" class="user-message min-w-0 max-w-[94%]">
        <AiMobileTextBlock v-for="(part, index) in textParts" :key="index" :part="part" :mcps="messageMcps" />
      </div>
      <AiExecution v-else-if="!isUser" v-slot="{ part, index }" :message="message" :generating="isGenerating">
        <AiMobileMarkdownBlock
          :part="part"
          :index="index"
          :is-generating="isGenerating && part.type === 'text'"
          :answer="part.type === 'text' && message.metadata?.finishReason === 'completed'"
          :sources="message.metadata?.sources"
          :rich-answer="message.metadata?.richAnswer"
        />
      </AiExecution>

      <div
        v-if="showActions"
        class="ai-mobile-message__actions"
        :class="{
          'ai-mobile-message__actions--user': isUser,
          'ai-mobile-message__actions--assistant': props.message.role === 'assistant',
        }"
      >
        <div class="flex items-center gap-[4px]">
          <van-button v-if="canCopy" :aria-label="t('common.copy')" @click="handleCopyMessage">
            <CrmIcon name="iconicon_file_copy" width="16px" height="16px" color="var(--text-n2)" />
          </van-button>
          <van-button v-if="canRetry" :aria-label="t('aiChat.retry')" @click="handleRetry">
            <CrmIcon name="iconicon_refresh" width="16px" height="16px" color="var(--text-n2)" />
          </van-button>
          <van-button
            v-if="canFeedback"
            :aria-label="t('aiChat.like')"
            :aria-pressed="feedback === true"
            :disabled="submittingFeedback"
            @click="handleLikeMessage"
          >
            <CrmIcon
              :name="feedback === true ? 'iconicon_good_one' : 'iconicon_good'"
              width="16px"
              height="16px"
              :color="feedback === true ? 'var(--primary-0)' : 'var(--text-n2)'"
            />
          </van-button>
          <van-button
            v-if="canFeedback"
            :aria-label="t('aiChat.dislike')"
            :aria-pressed="feedback === false"
            :aria-expanded="showDislikeForm"
            :disabled="submittingFeedback"
            aria-haspopup="dialog"
            @click="setDislikeFormVisible(true)"
          >
            <CrmIcon
              :name="feedback === false ? 'iconicon_bad_one' : 'iconicon_bad'"
              width="16px"
              height="16px"
              :color="feedback === false ? 'var(--primary-0)' : 'var(--text-n2)'"
            />
          </van-button>
          <van-button v-if="canEdit" :aria-label="t('common.edit')" @click="handleEdit">
            <CrmIcon name="iconicon_edit" width="16px" height="16px" color="var(--text-n2)" />
          </van-button>
        </div>
        <van-button v-if="tokenUsageText" :aria-label="tokenUsageText" @click="showToast(tokenUsageText)">
          <CrmIcon name="iconicon_info_circle" width="16px" height="16px" color="var(--text-n3)" />
        </van-button>
      </div>
    </div>

    <van-action-sheet
      v-if="canFeedback"
      v-model:show="showDislikeForm"
      :title="t('aiChat.feedbackReasonTitle')"
      :aria-label="t('aiChat.feedbackReasonTitle')"
      :style="feedbackSheetStyle"
      teleport="body"
      safe-area-inset-bottom
    >
      <div ref="feedbackContent" class="mx-auto max-w-[540px] px-[16px] pb-[16px]">
        <p class="mb-[8px] text-[13px] text-[var(--text-n2)]">{{ t('aiChat.multiChoice') }}</p>
        <div class="mb-[14px] flex flex-wrap gap-[8px]">
          <van-button
            v-for="reason in feedbackReasons"
            :key="reason"
            size="small"
            plain
            class="feedback-reason"
            :aria-pressed="reasons.includes(reason)"
            :aria-expanded="reason === 'OTHER' ? descriptionRequired : undefined"
            :disabled="submittingFeedback"
            @click="toggleReason(reason)"
          >
            {{ t(feedbackReasonLabels[reason]) }}
          </van-button>
        </div>
        <template v-if="descriptionRequired">
          <div class="mb-[6px] text-[14px] text-[var(--text-n1)]">{{ descriptionLabel }}</div>
          <van-field
            v-model="description"
            type="textarea"
            rows="3"
            :label="descriptionLabel"
            label-class="sr-only"
            :placeholder="t('aiChat.feedbackDescriptionPlaceholder')"
            :maxlength="feedbackDescriptionLimit"
            show-word-limit
            :disabled="submittingFeedback"
            :border="false"
            class="feedback-description"
          />
        </template>
        <p
          v-if="showReviewHint || descriptionRequired"
          class="mb-[16px] mt-[6px] text-[12px] leading-[18px] text-[var(--text-n2)]"
        >
          <span v-if="showReviewHint" class="block">{{ t('aiChat.feedbackReview') }}</span>
          <span v-if="descriptionRequired">{{ t('aiChat.feedbackPrivacy') }}</span>
        </p>
        <van-button
          class="feedback-submit"
          block
          round
          type="primary"
          :disabled="!canSubmitDislike"
          :loading="submittingFeedback"
          @click="submitDislikeMessage"
        >
          {{ t('aiChat.feedbackSubmit') }}
        </van-button>
      </div>
    </van-action-sheet>
    <van-popup
      v-if="source"
      :show="true"
      position="bottom"
      teleport="body"
      round
      closeable
      safe-area-inset-bottom
      @update:show="source = undefined"
    >
      <div class="max-h-[75vh] overflow-y-auto p-[20px]">
        <div class="mb-[16px] pr-[32px] text-[16px] font-semibold">
          {{ t('aiChat.sourcePreview', { type: t('aiChat.entity.' + source.type) }) }}
        </div>
        <AiSourcePreview
          :key="source.type + source.id"
          :source="source"
          :load="sourceRequests[source.type]"
          :can-read="canRead"
          :use-approval="(formType) => useApprovalOperation({ formType })"
        />
      </div>
    </van-popup>
  </article>
</template>

<script setup lang="ts">
  import { showFailToast, showSuccessToast, showToast } from 'vant';

  import {
    type AiChatMessage,
    canRetryAiChatMessage,
    getAiChatMessageCopyText,
    useAiChatRuntime,
  } from '@lib/shared/ai-chat';
  import AiExecution from '@lib/shared/ai-chat/AiExecution.vue';
  import AiSourcePreview from '@lib/shared/ai-chat/AiSourcePreview.vue';
  import useAiFeedback from '@lib/shared/ai-chat/composables/useAiFeedback';
  import { canReference, referenceKey, referenceLabel } from '@lib/shared/ai-chat/composables/useAiReferenceSearch';
  import { feedbackDescriptionLimit, feedbackReasonLabels, feedbackReasons } from '@lib/shared/ai-chat/feedback';
  import { getClickedAnswerSource } from '@lib/shared/ai-chat/utils/message';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { formatThousands } from '@lib/shared/method';
  import type { AiAnswerSource, AiEntityType } from '@lib/shared/models/ai';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import CrmAvatar from '@/components/business/crm-avatar/index.vue';
  import AiMobileMarkdownBlock from '../blocks/AiMobileMarkdownBlock.vue';
  import AiMobileTextBlock from '../blocks/AiMobileTextBlock.vue';
  import AiMobileAttachmentList from './AiMobileAttachmentList.vue';
  import AiMobilePageTag from './AiMobilePageTag.vue';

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
  import useAppStore from '@/store/modules/app';
  import { hasPermission } from '@/utils/permission';

  import useAiModelOptions from '../composables/useAiModelOptions';

  const props = defineProps<{
    message: AiChatMessage;
    isGenerating?: boolean;
  }>();

  const { t } = useI18n();
  const runtime = useAiChatRuntime();
  const { selectedModel } = useAiModelOptions();

  const isUser = computed(() => props.message.role === 'user');
  const appStore = useAppStore();
  const canRead = (type: AiEntityType) => canReference(type, hasPermission, appStore.moduleConfigList);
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

  const textParts = computed(() => props.message.parts.filter((part) => part.type === 'text'));
  const canRetry = computed(() => !runtime.state.loading.value && canRetryAiChatMessage(props.message));
  const copyableText = computed(() => getAiChatMessageCopyText(props.message));
  const canCopy = computed(() => copyableText.value.length > 0);
  const canEdit = computed(() => props.message.role === 'user' && !runtime.state.loading.value);
  const tokenUsageText = computed(() =>
    props.message.metadata?.tokens
      ? t('aiChat.tokensUsed', { tokens: formatThousands(props.message.metadata.tokens) })
      : ''
  );
  const messageContext = computed(() => props.message.metadata?.context);
  const messageAttachments = computed(() => props.message.metadata?.attachments ?? []);
  const messageMcps = computed(() => props.message.metadata?.mcps ?? []);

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
  } = useAiFeedback(
    () => props.message,
    { likeAgentChat, dislikeAgentChat, cancelAgentChatFeedback },
    showSuccessToast
  );

  const feedbackContent = ref<HTMLElement>();
  const feedbackSheetStyle = shallowRef<{ bottom: string; maxHeight: string }>();
  watch(showDislikeForm, (show, _, onCleanup) => {
    const viewport = window.visualViewport;
    if (!show || !viewport) return;
    // 只为当前打开的反馈面板监听键盘变化，保留输入框和提交按钮的可见空间。
    const updateViewport = () => {
      const overlap = window.innerHeight - viewport.height - viewport.offsetTop;
      const keyboard = viewport.scale === 1 && overlap > 80;
      feedbackSheetStyle.value = {
        bottom: keyboard ? `${Math.round(overlap)}px` : '0',
        maxHeight: `min(90vh, ${Math.round(viewport.height) - 12}px)`,
      };
      if (keyboard) nextTick(() => feedbackContent.value?.scrollIntoView({ block: 'end' }));
    };
    updateViewport();
    viewport.addEventListener('resize', updateViewport);
    viewport.addEventListener('scroll', updateViewport);
    onCleanup(() => {
      viewport.removeEventListener('resize', updateViewport);
      viewport.removeEventListener('scroll', updateViewport);
    });
  });

  const showActions = computed(
    () =>
      !props.isGenerating &&
      (canCopy.value || canRetry.value || canFeedback.value || canEdit.value || tokenUsageText.value)
  );

  async function handleCopyMessage() {
    if (!copyableText.value) {
      return;
    }

    try {
      await navigator.clipboard.writeText(copyableText.value);
      showSuccessToast(t('common.copySuccess'));
    } catch {
      showFailToast(t('common.copyNotSupport'));
    }
  }

  async function handleRetry() {
    await runtime.retry(props.message.id, { model: selectedModel.value ?? undefined });
  }

  function handleEdit() {
    runtime.startEditMessage(props.message.id);
  }
</script>

<style scoped lang="less">
  .user-message {
    padding: 10px 14px;
    line-height: 1.65;
    border-radius: 18px;
    background-color: var(--text-n8);
    overflow-wrap: anywhere;
  }
  .ai-mobile-message__actions {
    display: flex;
    justify-content: space-between;
    align-items: center;
    flex-wrap: wrap;
    padding-top: 2px;
    :deep(.van-button) {
      padding: 0;
      width: 36px;
      height: 36px;
      border: 0;
      border-radius: 50%;
      background: transparent;
    }
    &--user {
      justify-content: flex-end;
      margin-right: -6px;
    }
    &--assistant {
      margin-left: -8px;
      width: 100%;
    }
  }
  :deep(.van-action-sheet__header) {
    font-size: 18px;
  }
  .feedback-submit:disabled {
    border-color: var(--text-n8);
    color: var(--text-n2);
    background: var(--text-n8);
    opacity: 1;
  }
  .feedback-reason {
    padding: 0 10px;
    min-height: 36px;
    font-size: 14px;
    border: 1px solid var(--text-n7);
    border-radius: 8px;
    color: var(--text-n1);
    &[aria-pressed='true'] {
      border-color: var(--primary-2);
      color: var(--primary-0);
      background: var(--primary-7);
    }
  }
  .feedback-description {
    padding: 8px 12px;
    font-size: 16px;
    border-radius: 12px;
    background: var(--text-n9);
  }
</style>
