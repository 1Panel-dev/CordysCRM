<template>
  <div class="ai-execution">
    <section v-if="live || expandable" class="activity">
      <component
        :is="expandable ? 'button' : 'div'"
        class="summary"
        :type="expandable ? 'button' : undefined"
        :aria-label="expandable ? [headline, stepCount, attention, duration].filter(Boolean).join(' · ') : undefined"
        :aria-expanded="expandable ? expanded : undefined"
        @click="expandable && (expanded = !expanded)"
      >
        <span v-if="live" aria-hidden="true" class="indicator" :class="{ waiting: pending }" />
        <svg v-else width="16" height="16" viewBox="0 0 16 16" fill="none" aria-hidden="true">
          <path
            d="M2 3.5h1m3 0h8M2 8h1m3 0h8M2 12.5h1m3 0h6"
            stroke="currentColor"
            stroke-width="1.5"
            stroke-linecap="round"
          />
        </svg>
        <span class="headline" role="status">{{ headline }}</span>
        <span v-if="stepCount" class="meta">{{ stepCount }}</span>
        <span v-if="attention" class="attention">{{ attention }}</span>
        <span v-if="duration" class="meta">{{ duration }}</span>
        <span v-if="expandable" class="chevron" aria-hidden="true" />
      </component>
      <p v-if="!expanded && preview" class="preview">{{ preview }}</p>
      <div v-if="expanded && expandable" class="details">
        <slot v-for="(part, index) in reasoning" :key="index" :part="part" :index="index" />
        <ol v-if="steps.length">
          <li v-for="step in steps" :key="step.id" :class="step.tone">
            <div class="step-heading">
              <span class="step-name">{{ step.title }}</span>
              <span class="step-state">{{ t('aiChat.step.' + step.status) }}</span>
              <span v-if="step.duration" class="meta">{{ step.duration }}</span>
            </div>
            <p v-if="step.input && step.input !== step.summary" class="scope">{{ step.input }}</p>
            <p v-if="step.summary">{{ step.summary }}</p>
          </li>
        </ol>
      </div>
    </section>
    <div v-if="answerPreview" class="answer-preview">{{ answerPreview }}</div>
    <slot v-for="(part, index) in answers" :key="index" :part="part" :index="index" />
    <div v-if="notice" role="status" class="notice" :class="{ failed: finish === 'failed' }">{{ notice }}</div>
  </div>
</template>

<script setup lang="ts">
  import { useAiChatRuntime } from './runtime/useAiChatRuntime';
  import type { AiChatMessage } from './types';
  import formatAiChatDuration from './utils/duration';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AgentChatProgressData } from '@lib/shared/models/ai';

  const props = defineProps<{ message?: AiChatMessage; generating?: boolean }>();
  const runtime = useAiChatRuntime();
  const { t } = useI18n();
  const expanded = ref(false);
  // SDK 每次只浅拷贝消息，原地追加或更新 part。为本轮渲染保留快照，让进度和正文都能随推送刷新。
  const parts = computed(() => props.message?.parts.map((part) => ({ ...part })) ?? []);
  const answers = computed(() => parts.value.filter((part) => part.type === 'text'));
  const reasoning = computed(() => parts.value.filter((part) => part.type === 'reasoning'));
  const error = computed(() => parts.value.find((part) => part.type === 'data-error')?.data);
  const finish = computed(() => props.message?.metadata?.finishReason ?? (error.value ? 'failed' : undefined));
  const pending = computed(() => {
    if (props.message && runtime.state.messages.value.at(-1)?.id !== props.message.id) return undefined;
    return runtime.state.pendingConfirm.value;
  });
  const live = computed(() => !finish.value && Boolean(props.generating || pending.value));
  // 临时正文只渲染为纯文本，不进入 Markdown、图表、引用或消息复制流程。
  const answerPreview = computed(() =>
    live.value && !pending.value && !runtime.state.stopping.value && !answers.value.length
      ? runtime.state.answerPreview.value
      : ''
  );
  const progress = computed(() => parts.value.filter((part) => part.type === 'data-progress'));
  const statuses = new Set(['RUNNING', 'SUCCESS', 'FAILED', 'CANCELLED', 'PENDING', 'UNKNOWN', 'PARTIAL', 'ENDED']);

  function toStep(data: AgentChatProgressData, id?: string) {
    // 旧版标题自带状态前缀。状态只取自协议，不能根据文案推断写入是否成功。
    const legacy =
      typeof data.title === 'string'
        ? data.title.replace(/^(?:正在处理|已完成|执行失败|已取消|待核验|提交结果不明|部分完成|已结束)：/, '')
        : '';
    const title = typeof data.actionTitle === 'string' && data.actionTitle.trim() ? data.actionTitle : legacy;
    let status = statuses.has(data.status) ? data.status : 'ENDED';
    if (status === 'RUNNING' && !live.value) status = 'UNFINISHED';
    const tone = {
      RUNNING: 'running',
      SUCCESS: 'success',
      FAILED: 'failed',
      UNKNOWN: 'warning',
      PENDING: 'warning',
      PARTIAL: 'warning',
    }[status];
    const summary = data.details?.output || data.description || data.details?.input;
    return {
      id: data.actionId || id,
      title: title || t('aiChat.action'),
      status,
      tone,
      duration: formatAiChatDuration(data.durationMs),
      showPreview: data.schemaVersion === 2,
      summary: typeof summary === 'string' ? summary : '',
      input: typeof data.details?.input === 'string' ? data.details.input : '',
      sequence: data.sequence,
    };
  }

  const steps = computed(() =>
    progress.value.filter(({ data }) => data.stage !== 'thinking').map(({ data, id }) => toStep(data, id))
  );
  const expandable = computed(() => steps.value.length > 0 || reasoning.value.length > 0);
  const stepCount = computed(() => {
    const count = steps.value.length;
    return count ? t(count === 1 ? 'aiChat.oneStep' : 'aiChat.steps', { count }) : '';
  });
  const running = computed(() => steps.value.filter((step) => step.status === 'RUNNING'));
  const headline = computed(() => {
    if (!live.value) return t('aiChat.execution');
    if (runtime.state.stopping.value) return t('aiChat.stopping');
    if (pending.value) return t(pending.value.confirmation ? 'aiChat.awaitingApproval' : 'aiChat.awaitingInput');
    if (answerPreview.value) return t('aiChat.answerPreview');
    if (running.value.length > 1) return t('aiChat.parallel', { count: running.value.length });
    if (running.value.length) return running.value[0].title;
    if (answers.value.length) return t('aiChat.replying');
    if (
      progress.value.some(({ data }) => data.stage === 'thinking' && data.status === 'RUNNING') ||
      reasoning.value.length
    )
      return t('aiChat.analyzing');
    return t(steps.value.length ? 'aiChat.reviewing' : 'aiChat.preparing');
  });
  const preview = computed(() => {
    if (!live.value || pending.value || runtime.state.stopping.value || answers.value.length || answerPreview.value)
      return '';
    if (running.value.length > 1) return running.value.map((step) => step.title).join(' · ');
    // 并行工具按发起顺序排列，预览按实际事件序号取最新回执。
    const latest =
      running.value[0] ??
      steps.value.reduce((last, step) => (step.sequence >= last.sequence ? step : last), steps.value[0]);
    return latest?.showPreview ? latest.summary : '';
  });
  const attention = computed(() => {
    // 整轮终止时正文已给出原因，主动取消的步骤保留在明细中，其他异常仍需单独提示。
    const terminated = finish.value === 'stopped' || finish.value === 'failed';
    const issues = steps.value.filter(
      (step) => !['RUNNING', 'SUCCESS', 'ENDED'].includes(step.status) && !(terminated && step.status === 'CANCELLED')
    );
    if (!issues.length) return '';
    const { status } = issues[0];
    // 单步失败或取消不代表整轮失败；提交状态不明时仍要明确提醒。
    if (
      issues.every((step) => step.status === status) &&
      (issues.length === steps.value.length || !['FAILED', 'CANCELLED'].includes(status))
    ) {
      return t(`aiChat.step.${status}`);
    }
    return t(issues.length === 1 ? 'aiChat.oneAttention' : 'aiChat.attention', { count: issues.length });
  });
  const notice = computed(() => {
    if (live.value) return '';
    if (finish.value === 'failed') {
      const message = error.value?.message?.trim();
      if (message && /^(?:(?:connection|stream|socket) )?closed$|^connection reset$/i.test(message)) {
        return t('aiChat.connectionLost');
      }
      return message || t(error.value ? 'common.operationFailed' : 'aiChat.startFailed');
    }
    if (finish.value === 'stopped') return error.value?.message || t('aiChat.stopped');
    if (finish.value === 'interrupted') {
      return t(props.message?.metadata?.retryUnsafe ? 'aiChat.connectionLost' : 'aiChat.stopUnconfirmed');
    }
    if (!finish.value) return t('aiChat.streamInterrupted');
    return answers.value.length ? '' : t('aiChat.noAnswer');
  });

  const elapsed = ref(0);
  watch(
    () => live.value && props.message?.metadata?.startedAt,
    (start, _, cleanup) => {
      if (!start) return;
      const update = () => {
        elapsed.value = Math.floor((Date.now() - start) / 1000) * 1000;
      };
      update();
      const timer = window.setInterval(update, 1000);
      cleanup(() => window.clearInterval(timer));
    },
    { immediate: true }
  );
  const duration = computed(() =>
    formatAiChatDuration(live.value ? elapsed.value || undefined : props.message?.metadata?.duration)
  );
</script>

<style lang="less" scoped>
  .ai-execution {
    display: grid;
    min-width: 0;
    color: var(--text-n1);
    overflow-wrap: anywhere;
    grid-template-columns: minmax(0, 1fr);
    gap: 12px;
  }
  .answer-preview {
    white-space: pre-wrap;
    line-height: 1.7;
    user-select: none;
  }
  .activity {
    font-size: 13px;
    line-height: 20px;
    color: var(--text-n2);
  }
  .summary,
  .step-heading {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 4px 10px;
  }
  .summary {
    padding: 4px 0;
    max-width: 100%;
    border: 0;
    font: inherit;
    text-align: left;
    color: inherit;
    background: transparent;
    .headline {
      font-weight: 500;
    }
    .chevron {
      width: 7px;
      height: 7px;
      border-right: 1.5px solid currentcolor;
      border-bottom: 1.5px solid currentcolor;
      transform: rotate(-45deg);
    }
    &[aria-expanded='true'] .chevron {
      transform: translateY(-2px) rotate(45deg);
    }
  }
  button.summary {
    padding-right: 6px;
    border-radius: 4px;
    cursor: pointer;
    &:hover {
      color: var(--primary-0);
    }
    &:focus-visible {
      outline: 2px solid var(--primary-8);
      outline-offset: 2px;
    }
  }
  .indicator {
    box-sizing: border-box;
    margin: 0 1px;
    width: 14px;
    height: 14px;
    border: 2px solid var(--primary-5);
    border-top-color: var(--primary-0);
    border-radius: 50%;
    &.waiting {
      border-color: var(--warning-0);
    }
  }
  @media (prefers-reduced-motion: no-preference) {
    .indicator:not(.waiting) {
      animation: rotate 1s linear infinite;
    }
  }
  @keyframes rotate {
    to {
      transform: rotate(360deg);
    }
  }
  p,
  ol {
    margin: 0;
  }
  .meta {
    font-size: 12px;
    font-variant-numeric: tabular-nums;
    color: var(--text-n2);
  }
  .preview {
    overflow: hidden;
    margin: 2px 0 0 26px;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .warning {
    --accent: var(--warning-0);
  }
  .attention {
    padding: 0 6px;
    font-size: 12px;
    border-radius: 4px;
    color: var(--text-n1);
    background: var(--warning-4);
  }
  .running {
    --accent: var(--primary-0);
  }
  .success {
    --accent: var(--success-0);
  }
  .failed {
    --accent: var(--error-0);
  }
  .details {
    margin: 6px 0;
    ol {
      padding: 0;
      list-style: none;
    }
    li {
      position: relative;
      padding: 0 0 14px 26px;
      &:last-child {
        padding-bottom: 0;
      }
      &:not(:last-child)::before {
        position: absolute;
        top: 17px;
        bottom: -3px;
        left: 7px;
        width: 1px;
        background: var(--text-n7);
        content: '';
      }
      &::after {
        position: absolute;
        top: 6px;
        left: 4px;
        width: 7px;
        height: 7px;
        border-radius: 50%;
        background: var(--accent, var(--text-n5));
        content: '';
      }
    }
    .step-name {
      font-weight: 500;
      color: var(--text-n1);
    }
    .step-state {
      font-size: 12px;
    }
    .failed .step-state {
      color: var(--error-0);
    }
    p {
      overflow: auto;
      margin-top: 3px;
      max-height: 160px;
      white-space: pre-wrap;
    }
    .scope {
      font-size: 12px;
    }
  }
  .notice {
    padding: 10px 12px;
    border-radius: 8px;
    white-space: pre-wrap;
    color: var(--text-n2);
    background: var(--text-n9);
    &.failed {
      color: var(--error-0);
      background: var(--error-5);
    }
  }
</style>
