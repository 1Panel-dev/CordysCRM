<template>
  <section v-if="live || expandable" class="activity">
    <component
      :is="expandable ? 'button' : 'div'"
      class="summary"
      data-ai-execution
      :type="expandable ? 'button' : undefined"
      :aria-label="expandable ? [headline, stepCount, attention, duration].filter(Boolean).join(' · ') : undefined"
      :aria-expanded="expandable ? expanded : undefined"
      @click="expandable && (expanded = !expanded)"
    >
      <span class="activity-icon" aria-hidden="true">
        <span v-if="live && !waiting" class="indicator" />
        <svg v-else viewBox="0 0 18 18" :class="{ waiting: live }">
          <path v-if="live" d="M6.5 6v6m5-6v6M16.25 9a7.25 7.25 0 1 1-14.5 0 7.25 7.25 0 1 1 14.5 0Z" />
          <path v-else d="M3 4h.5M3 9h.5M3 14h.5M7 4h8M7 9h8M7 14h6" />
        </svg>
      </span>
      <span class="summary-text">
        <span class="headline" role="status">{{ headline }}</span>
        <span v-if="stepCount || duration" class="meta">
          <span v-if="stepCount">{{ stepCount }}</span>
          <span v-if="duration">{{ duration }}</span>
        </span>
        <span v-if="attention" class="attention">{{ attention }}</span>
      </span>
      <svg v-if="expandable" class="chevron" viewBox="0 0 16 16" aria-hidden="true">
        <path d="m5 6 3.5 3.5L12 6" />
      </svg>
    </component>
    <p v-if="!expanded && preview" class="preview">{{ preview }}</p>
    <ol v-if="expanded && expandable" class="details" :aria-label="t('aiChat.execution')">
      <li v-for="step in steps" :key="step.id" :class="step.tone">
        <span class="marker" aria-hidden="true">
          <span v-if="step.status === 'RUNNING'" class="indicator" />
          <svg v-else viewBox="0 0 16 16">
            <circle cx="8" cy="8" r="6.6" />
            <path v-if="step.tone === 'success'" d="m5 8 2 2 4-4" />
            <path v-else-if="step.tone === 'failed'" d="m6 6 4 4m0-4-4 4" />
            <path v-else-if="step.tone === 'warning'" d="M8 4.8v3.7m0 2.5v.2" />
            <path v-else d="M5.5 8h5" />
          </svg>
        </span>
        <div class="step-heading">
          <span class="step-name">{{ step.title }}</span>
          <span class="step-info">
            <span class="step-state">{{ t('aiChat.step.' + step.status) }}</span>
            <span v-if="step.duration" class="meta">{{ step.duration }}</span>
          </span>
        </div>
        <p v-if="step.input && step.input !== step.summary" class="scope">{{ step.input }}</p>
        <p v-if="step.summary" class="result">{{ step.summary }}</p>
      </li>
    </ol>
  </section>
</template>

<script setup lang="ts">
  import formatAiChatDuration from './utils/duration';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AgentChatProgressData } from '@lib/shared/models/ai';

  // 聊天流和反馈详情共用同一执行记录。详情只提供经过筛选的步骤，不注入聊天运行环境。
  const props = defineProps<{
    progress: { id?: string; data: AgentChatProgressData }[];
    live?: boolean;
    duration?: string;
    waiting?: boolean;
    terminated?: boolean;
    activityTitle?: string;
    replying?: boolean;
    analyzing?: boolean;
  }>();
  const expanded = ref(false);
  const { t } = useI18n();
  const statuses = new Set(['RUNNING', 'SUCCESS', 'FAILED', 'CANCELLED', 'PENDING', 'UNKNOWN', 'PARTIAL', 'ENDED']);

  function toStep(data: AgentChatProgressData, id?: string) {
    // 旧版标题自带状态前缀。状态只取自协议，不能根据文案推断写入是否成功。
    const legacy =
      typeof data.title === 'string'
        ? data.title.replace(/^(?:正在处理|已完成|执行失败|已取消|待核验|提交结果不明|部分完成|已结束)：/, '')
        : '';
    const title = typeof data.actionTitle === 'string' && data.actionTitle.trim() ? data.actionTitle : legacy;
    let status = statuses.has(data.status) ? data.status : 'ENDED';
    if (status === 'RUNNING' && !props.live) status = 'UNFINISHED';
    const tone = {
      RUNNING: 'running',
      SUCCESS: 'success',
      FAILED: 'failed',
      UNKNOWN: 'warning',
      PENDING: 'warning',
      PARTIAL: 'warning',
      UNFINISHED: 'warning',
    }[status];
    const summary = data.details?.output || data.description || data.details?.input;
    return {
      id: id || data.actionId,
      title: title || t('aiChat.action'),
      status,
      tone,
      duration: formatAiChatDuration(data.durationMs),
      showPreview: data.schemaVersion === 2,
      summary: typeof summary === 'string' && summary !== title ? summary : '',
      input: typeof data.details?.input === 'string' ? data.details.input : '',
      sequence: data.sequence,
    };
  }

  const steps = computed(() =>
    props.progress.filter(({ data }) => data.stage !== 'thinking').map(({ data, id }) => toStep(data, id))
  );
  // Pi 仅公开推理阶段的起止。旧消息中的思考正文也不作为可展开的业务步骤。
  const expandable = computed(() => steps.value.length > 0);
  const stepCount = computed(() => {
    const count = steps.value.length;
    return count ? t(count === 1 ? 'aiChat.oneStep' : 'aiChat.steps', { count }) : '';
  });
  const running = computed(() => steps.value.filter((step) => step.status === 'RUNNING'));

  const headline = computed(() => {
    if (!props.live) return t('aiChat.execution');
    if (props.activityTitle) return props.activityTitle;
    if (running.value.length > 1) return t('aiChat.parallel', { count: running.value.length });
    if (running.value.length) return running.value[0].title;
    if (props.replying) return t('aiChat.replying');
    if (props.analyzing) return t('aiChat.analyzing');
    return t(steps.value.length ? 'aiChat.reviewing' : 'aiChat.preparing');
  });
  const preview = computed(() => {
    if (!props.live || props.activityTitle || props.replying) return '';
    if (running.value.length > 1) {
      const groups = new Map<string, number>();
      running.value.forEach(({ title }) => groups.set(title, (groups.get(title) ?? 0) + 1));
      return Array.from(groups, ([name, count]) => (count > 1 ? `${name} × ${count}` : name)).join(' · ');
    }
    // 并行工具按发起顺序排列，预览按实际事件序号取最新回执。
    const latest =
      running.value[0] ??
      steps.value.reduce((last, step) => (step.sequence >= last.sequence ? step : last), steps.value[0]);
    if (!latest?.showPreview || !latest.summary) return '';
    return running.value.length ? latest.summary : `${latest.title} · ${latest.summary}`;
  });
  const attention = computed(() => {
    // 整轮终止时正文已给出原因，主动取消的步骤保留在明细中，其他异常仍需单独提示。
    const issues = steps.value.filter(
      (step) =>
        !['RUNNING', 'SUCCESS', 'ENDED'].includes(step.status) && !(props.terminated && step.status === 'CANCELLED')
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
</script>

<style lang="less" scoped>
  .activity {
    min-width: 0;
    overflow-wrap: anywhere;
    font-size: 13px;
    line-height: 20px;
    color: var(--text-n2);
    svg {
      flex: none;
      width: 16px;
      height: 16px;
      fill: none;
      stroke: currentcolor;
      stroke-linecap: round;
      stroke-linejoin: round;
      stroke-width: 1.5px;
    }
  }
  .summary {
    display: inline-flex;
    align-items: center;
    margin-left: -8px;
    padding: 6px 8px;
    max-width: 100%;
    min-height: 36px;
    border: 0;
    text-align: left;
    color: inherit;
    background: transparent;
    box-sizing: border-box;
    gap: 8px;
    font: inherit;
    vertical-align: middle;
    .headline {
      font-size: 14px;
      font-weight: 500;
      line-height: 22px;
      color: var(--text-n1);
    }
    .activity-icon {
      display: grid;
      flex: none;
      width: 18px;
      height: 22px;
      place-items: center;
      svg {
        width: 18px;
        height: 18px;
      }
    }
    .summary-text {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 4px 10px;
      min-width: 0;
    }
    .chevron {
      stroke-width: 1.8px;
    }
    &[aria-expanded='true'] .chevron {
      transform: rotate(180deg);
    }
  }
  button.summary {
    border-radius: var(--border-radius-medium);
    cursor: pointer;
    &:focus-visible {
      outline: 2px solid var(--primary-0);
      outline-offset: 2px;
    }
    @media (hover: hover) {
      &:hover {
        color: var(--primary-0);
        background: var(--text-n9);
      }
    }
    @media (pointer: coarse) {
      min-height: 42px;
    }
  }
  .indicator {
    box-sizing: border-box;
    width: 14px;
    height: 14px;
    border: 2px solid var(--primary-5);
    border-top-color: var(--primary-0);
    border-radius: 50%;
  }
  @media (prefers-reduced-motion: no-preference) {
    .indicator {
      animation: rotate 1s linear infinite;
    }
    .chevron {
      transition: transform 160ms ease-out;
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
    white-space: nowrap;
    color: var(--text-n2);
    font-variant-numeric: tabular-nums;
    span + span::before {
      margin: 0 6px;
      content: '·';
    }
  }
  .preview {
    @apply line-clamp-2;

    margin-left: 26px;
  }
  .waiting,
  .warning .marker {
    color: var(--warning-0);
  }
  .attention {
    padding: 0 6px;
    font-size: 12px;
    border-radius: var(--border-radius-small);
    color: var(--text-n1);
    background: var(--warning-4);
  }
  .running .step-state,
  .success .marker {
    color: var(--primary-0);
  }
  .failed .marker,
  .failed .step-state {
    color: var(--error-0);
  }
  .details {
    padding: 4px 0 6px;
    list-style: none;
    li {
      position: relative;
      padding: 0 0 16px 26px;
      &:last-child {
        padding-bottom: 0;
      }
      &:not(:last-child)::before {
        position: absolute;
        top: 23px;
        bottom: 0;
        left: 8.5px;
        width: 1px;
        background: var(--text-n7);
        content: '';
      }
    }
    .marker {
      position: absolute;
      top: 0;
      left: 0;
      display: grid;
      width: 18px;
      height: 22px;
      place-items: center;
    }
    .step-heading {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 2px 10px;
    }
    .step-name {
      font-size: 14px;
      font-weight: 500;
      line-height: 22px;
      color: var(--text-n1);
    }
    .step-info {
      display: inline-flex;
      align-items: baseline;
      gap: 8px;
      font-size: 12px;
    }
    p {
      margin-top: 3px;
      white-space: pre-wrap;
    }
    .scope + .result,
    .warning .result,
    .failed .result {
      color: var(--text-n1);
    }
  }
</style>
