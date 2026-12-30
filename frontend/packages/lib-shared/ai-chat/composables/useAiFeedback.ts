import { computed, readonly, ref, watch } from 'vue';

import type useAiApi from '../../api/modules/ai';
import { useI18n } from '../../hooks/useI18n';
import type { AgentFeedbackReason } from '../feedback';
import { useAiChatRuntime } from '../runtime/useAiChatRuntime';
import type { AiChatMessage } from '../types';

type FeedbackApi = Pick<ReturnType<typeof useAiApi>, 'likeAgentChat' | 'dislikeAgentChat' | 'cancelAgentChatFeedback'>;

// AI 助手可从设置页直接打开。只通知列表刷新，不在全局状态里保留用户填写的内容。
const revision = ref(0);
export const aiFeedbackRevision = readonly(revision);

export default function useAiFeedback(message: () => AiChatMessage, api: FeedbackApi, notify: (text: string) => void) {
  const { t } = useI18n();
  const runtime = useAiChatRuntime();
  const feedback = computed(() => message().metadata?.helpful);
  const canFeedback = computed(
    () =>
      message().role === 'assistant' && message().metadata?.finishReason === 'completed' && !!message().metadata?.runId
  );
  const showDislikeForm = ref(false);
  const showReviewHint = computed(
    () => showDislikeForm.value && runtime.state.messages.value.at(-1)?.id === message().id
  );
  const submittingFeedback = ref(false);
  const reasons = ref<AgentFeedbackReason[]>([]);
  const description = ref('');
  const descriptionRequired = computed(() => reasons.value.includes('OTHER'));
  const descriptionLabel = computed(() => t('aiChat.feedbackDescriptionRequired'));
  const canSubmitDislike = computed(
    () => reasons.value.length > 0 && (!descriptionRequired.value || !!description.value.trim())
  );

  watch(
    () => message().id,
    () => {
      showDislikeForm.value = false;
    }
  );

  function toggleReason(reason: AgentFeedbackReason) {
    reasons.value = reasons.value.includes(reason)
      ? reasons.value.filter((item) => item !== reason)
      : [...reasons.value, reason];
    if (!descriptionRequired.value) description.value = '';
  }

  async function saveFeedback(helpful: boolean | undefined) {
    const { id, metadata } = message();
    const runId = metadata?.runId;
    if (!runId || submittingFeedback.value || (helpful === false && !canSubmitDislike.value)) return;

    submittingFeedback.value = true;
    try {
      if (helpful === undefined) {
        await api.cancelAgentChatFeedback(runId);
      } else if (helpful) {
        await api.likeAgentChat(runId);
      } else {
        await api.dislikeAgentChat(runId, {
          reasons: reasons.value,
          ...(descriptionRequired.value ? { description: description.value.trim() } : {}),
        });
      }
      if (helpful === false || metadata.helpful === false) revision.value += 1;
      // 反馈返回时可能已经切换了会话。对话里只回显赞踩状态，不写入原因和说明。
      if (!runtime.state.messages.value.some((item) => item.id === id && item.metadata?.runId === runId)) return;
      runtime.updateMessage(id, (item) => ({ ...item, metadata: { ...item.metadata, helpful } }));
      showDislikeForm.value = false;
      if (helpful !== undefined) notify(t(helpful ? 'aiChat.feedbackThanks' : 'aiChat.feedbackSubmitted'));
    } catch {
      // 请求层统一提示错误，保留本次填写的内容以便重试。
    } finally {
      submittingFeedback.value = false;
    }
  }

  function setDislikeFormVisible(show: boolean) {
    if (!show) {
      showDislikeForm.value = false;
      return;
    }
    if (submittingFeedback.value) return;
    if (feedback.value === false) {
      saveFeedback(undefined);
      return;
    }
    reasons.value = [];
    description.value = '';
    showDislikeForm.value = true;
  }

  return {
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
    handleLikeMessage: () => saveFeedback(feedback.value === true ? undefined : true),
    setDislikeFormVisible,
    submitDislikeMessage: () => saveFeedback(false),
  };
}
