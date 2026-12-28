<template>
  <CrmDrawer
    v-model:show="show"
    no-padding
    :footer="false"
    :show-mask="false"
    :title="row.name || t('log.detail')"
    header-class="!font-medium"
    :width="752"
    style="max-width: 100vw"
    @cancel="emit('cancel')"
  >
    <template #titleLeft><AiLogStatus :status="displayStatus" /></template>
    <template #titleRight>
      <n-button-group>
        <n-button
          v-for="action in actions"
          :key="action.label"
          size="small"
          :disabled="action.disabled"
          :title="action.label"
          :aria-label="action.label"
          @click="emit('move', action.offset)"
        >
          <template #icon><n-icon :component="action.icon" /></template>
        </n-button>
      </n-button-group>
    </template>

    <div class="ai-log-body">
      <div class="metadata">
        <span :title="t('common.operator')"> <n-icon :component="PersonOutline" />{{ operatorName(row) }} </span>
        <span :title="t('log.executionTime')"> <n-icon :component="TimeOutline" />{{ formatTime(row.callTime) }} </span>
        <span v-if="model" :title="t('log.model')"> <n-icon :component="HardwareChipOutline" />{{ model }} </span>
        <span v-if="detail?.callIp" :title="t('log.operationIp')">
          <n-icon :component="GlobeOutline" />{{ detail.callIp }}
        </span>
        <span v-if="trace.durationMs != null" :title="t('log.runDuration')">
          <n-icon :component="StopwatchOutline" />{{ t('log.runDuration') }} {{ formatLatency(trace.durationMs) }}
        </span>
      </div>

      <div v-if="measured || summary.totalTokens != null" class="usage" :class="{ 'usage-tokens-only': !measured }">
        <div class="tokens">
          <div class="metric">
            {{ t('log.tokenCost') }} <strong>{{ formatCount(summary.totalTokens) }}</strong>
          </div>
          <template v-if="detail && (detail.inputTokens != null || detail.outputTokens != null)">
            <div v-if="tokenSum" class="ratio">
              <div :style="{ width: `${((detail.inputTokens ?? 0) / tokenSum) * 100}%` }"></div>
            </div>
            <div class="token-split">
              <span>{{ t('log.input') }} {{ formatCount(detail.inputTokens) }}</span>
              <span>{{ t('log.output') }} {{ formatCount(detail.outputTokens) }}</span>
            </div>
          </template>
        </div>
        <template v-if="measured">
          <div class="metric">
            {{ t('log.callCount') }}
            <strong>{{ formatCount(summary.callCount) }}</strong>
          </div>
          <div class="metric">
            {{ t('log.failures') }}
            <strong :class="{ failed: summary.failureCount }">
              {{ formatCount(summary.failureCount) }}
            </strong>
          </div>
          <div class="metric">
            {{ t('log.modelLatency') }}
            <strong>{{ formatLatency(summary.totalLatencyMs) }}</strong>
          </div>
        </template>
      </div>

      <n-result v-if="loadFailed" status="error" :title="t('log.loadFailed')" class="mt-[48px]">
        <template #footer>
          <n-button @click="retry += 1">{{ t('common.retry') }}</n-button>
        </template>
      </n-result>
      <div v-else-if="!detail" class="mt-[30px]" role="status">
        <n-skeleton text :repeat="4" />
      </div>
      <template v-else>
        <CrmTab v-model:active-tab="activeTab" :tab-list="tabs" no-content type="line" />
        <div v-if="activeTab === 'content'" class="panel">
          <div v-if="trace.toolIssueCount" class="tool-notice">
            {{ t('log.toolIssues', { count: trace.toolIssueCount }) }}
            <n-button text type="primary" @click="activeTab = 'calls'">{{ t('log.calls') }}</n-button>
          </div>
          <div
            v-if="trace.error || trace.errorCode || unsuccessful"
            class="failure"
            :class="{ cancelled: detail.status === 'cancelled' }"
            role="status"
          >
            <h3>
              {{ t(detail.status === 'cancelled' ? 'log.cancelled' : 'log.failureReason') }}
              <span v-if="trace.errorCode" class="font-normal">{{ trace.errorCode }}</span>
              <AiLogCopy class="ml-auto" :text="failure" :label="t('log.failureReason')" />
            </h3>
            <div class="message">{{ failure || t('log.unknownFailure') }}</div>
          </div>

          <section>
            <h3>
              <n-icon :component="ChatbubbleEllipsesOutline" />{{ t('log.rawPrompt') }}
              <AiLogCopy class="ml-auto" :text="detail.prompt" :label="t('log.rawPrompt')" />
            </h3>
            <AiLogText :text="detail.prompt" :limit="600" />
            <div v-if="trace.promptTruncated" class="notice">
              {{
                trace.promptLength
                  ? t('log.promptExcerpt', { length: formatCount(trace.promptLength) })
                  : t('log.promptTruncated')
              }}
            </div>
          </section>
          <section v-if="answer || !unsuccessful">
            <h3>
              <n-icon :component="SparklesOutline" />{{ t('log.aiResult') }}
              <AiLogCopy class="ml-auto" :text="answer" :label="t('log.aiResult')" />
            </h3>
            <AiLogAnswer v-if="answer && answer.length <= 16000" :text="answer" />
            <AiLogText v-else-if="answer" :text="answer" :limit="4000" />
            <div v-else class="text-[var(--text-n3)]">{{ t('log.noAnswer') }}</div>
          </section>
          <div v-if="trace.truncated" class="notice">
            {{
              trace.answerLength
                ? t('log.answerTruncated', { length: formatCount(trace.answerLength) })
                : t('log.truncated')
            }}
          </div>
        </div>

        <AiLogCalls v-else :detail="detail" :trace="trace" />
      </template>
    </div>
  </CrmDrawer>
</template>

<script setup lang="ts">
  import { NButton, NButtonGroup, NIcon, NResult, NSkeleton } from 'naive-ui';
  import {
    ChatbubbleEllipsesOutline,
    ChevronDown,
    ChevronUp,
    GlobeOutline,
    HardwareChipOutline,
    PersonOutline,
    SparklesOutline,
    StopwatchOutline,
    TimeOutline,
  } from '@vicons/ionicons5';

  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AiExecutionLogDetail, AiExecutionLogItem } from '@lib/shared/models/system/log';

  import CrmDrawer from '@/components/pure/crm-drawer/index.vue';
  import CrmTab from '@/components/pure/crm-tab/index.vue';
  import AiLogCalls from './aiLogCalls.vue';
  import AiLogCopy from './aiLogCopy.vue';
  import AiLogStatus from './aiLogStatus.vue';
  import AiLogText from './aiLogText.vue';

  import { aiExecutionLogDetail } from '@/api/modules/system/log';

  import { formatCount, formatLatency, formatTime, hasMetrics, operatorName, readTrace } from './aiLog';

  const AiLogAnswer = defineAsyncComponent(() => import('./aiLogAnswer.vue'));
  const { t } = useI18n();
  const props = defineProps<{ row: AiExecutionLogItem; hasPrevious: boolean; hasNext: boolean }>();
  const emit = defineEmits<{ move: [offset: number]; cancel: [] }>();
  const show = defineModel<boolean>('show', { required: true });
  const actions = computed(() => [
    { label: t('log.previous'), icon: ChevronUp, offset: -1, disabled: !props.hasPrevious },
    { label: t('log.next'), icon: ChevronDown, offset: 1, disabled: !props.hasNext },
  ]);
  const tabs = [
    { name: 'content', tab: t('log.conversation') },
    { name: 'calls', tab: t('log.calls') },
  ];
  const activeTab = ref('content');
  const detail = shallowRef<AiExecutionLogDetail>();
  const loadFailed = ref(false);
  const retry = ref(0);

  watch(
    [show, () => props.row.id, retry],
    async ([visible, id], _, onCleanup) => {
      if (!visible) return;
      const controller = new AbortController();
      onCleanup(() => controller.abort());
      detail.value = undefined;
      loadFailed.value = false;
      try {
        const data = await aiExecutionLogDetail(id, controller.signal);
        if (!controller.signal.aborted) {
          detail.value = data;
          loadFailed.value = !data;
        }
      } catch {
        if (!controller.signal.aborted) loadFailed.value = true;
      }
    },
    { immediate: true }
  );

  const summary = computed(() => detail.value ?? props.row);
  const measured = computed(() => hasMetrics(summary.value));
  const trace = computed(() => readTrace(detail.value?.trace));
  // 旧版只区分成功和失败，已记录的工具异常可在详情中进一步识别。
  const displayStatus = computed(() =>
    summary.value.status === 'success' && trace.value.toolIssueCount ? 'partial' : summary.value.status
  );
  const model = computed(() => {
    const selected = detail.value?.modelUsages?.find((item) => item.modelId === trace.value.modelId);
    return selected?.modelName || trace.value.modelId;
  });
  const tokenSum = computed(() => (detail.value?.inputTokens ?? 0) + (detail.value?.outputTokens ?? 0));
  const unsuccessful = computed(() => ['failed', 'cancelled'].includes(summary.value.status));
  const failure = computed(() => trace.value.error || (unsuccessful.value ? trace.value.plain : ''));
  const answer = computed(() => trace.value.answer || (!unsuccessful.value ? trace.value.plain : ''));
</script>

<style scoped lang="less">
  // 助手入口可被拖到任意位置。详情打开时让它位于抽屉下方，避免遮挡正文和工具耗时。
  :global(body:has(.ai-log-body) .ai-chat-floating-entry) {
    z-index: 100;
  }
  .ai-log-body {
    padding: 20px 26px 32px 34px;
    font-size: 14px;
    font-weight: 400;
    color: var(--text-n1);
    line-height: 22px;
    overflow-wrap: anywhere;
    container-type: inline-size;
  }
  .metadata,
  .metadata span,
  h3,
  .token-split {
    display: flex;
    align-items: center;
    gap: 8px;
  }
  .metadata {
    flex-wrap: wrap;
    gap: 8px 20px;
    font-size: 13px;
    color: var(--text-n2);
    .n-icon {
      font-size: 15px;
      color: var(--text-n3);
    }
  }
  .usage {
    display: grid;
    font-variant-numeric: tabular-nums;
    grid-template-columns: minmax(220px, 2fr) repeat(3, 1fr);
    align-items: center;
    gap: 16px;
    margin: 18px 0 10px;
    padding: 16px 20px;
    border: 1px solid var(--text-n8);
    border-radius: var(--border-radius-large);
    background: linear-gradient(110deg, var(--primary-7), var(--text-n9) 60%);
  }
  .metric {
    display: flex;
    flex-direction: column;
    gap: 5px;
    font-size: 13px;
    color: var(--text-n2);
    strong {
      font-size: 18px;
      font-weight: 500;
      color: var(--text-n1);
      line-height: 24px;
    }
  }
  .metric strong.failed {
    color: var(--error-0);
  }
  .tokens {
    padding-right: 16px;
    border-right: 1px solid var(--text-n8);
    .metric {
      flex-direction: row;
      align-items: baseline;
      gap: 10px;
    }
  }
  .usage-tokens-only {
    display: block;
    .tokens {
      padding-right: 0;
      border: 0;
    }
    .token-split {
      justify-content: space-between;
      font-size: 13px;
    }
  }
  .ratio {
    overflow: hidden;
    margin: 8px 0;
    height: 5px;
    border-radius: 3px;
    background: var(--info-2);
    div {
      height: 100%;
      background: var(--primary-8);
    }
  }
  .token-split {
    flex-wrap: wrap;
    gap: 4px 14px;
    font-size: 12px;
    color: var(--text-n2);
    span::before {
      display: inline-block;
      margin-right: 5px;
      width: 7px;
      height: 7px;
      border-radius: 50%;
      background: var(--primary-8);
      content: '';
    }
    span:last-child::before {
      background: var(--info-2);
    }
  }
  .panel {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: 20px;
    padding-top: 18px;
    line-height: 24px;
    text-autospace: normal;
  }
  h3 {
    margin-bottom: 8px;
    font-size: 14px;
    font-weight: 500;
    .n-icon {
      font-size: 16px;
      color: var(--primary-0);
    }
  }
  .tool-notice {
    display: flex;
    justify-content: space-between;
    align-items: center;
    padding: 10px 16px;
    border-radius: var(--border-radius-medium);
    background: var(--warning-5);
    flex-wrap: wrap;
    gap: 8px;
  }
  .message {
    white-space: pre-wrap;
  }
  .failure {
    padding: 14px 16px;
    border: 1px solid var(--error-4);
    border-radius: var(--border-radius-medium);
    color: var(--error-0);
    background: var(--error-5);
    &.cancelled {
      border-color: var(--text-n8);
      color: var(--text-n2);
      background: var(--text-n9);
    }
  }
  .notice {
    margin-top: 8px;
    font-size: 13px;
    color: var(--text-n2);
  }
  @container (max-width: 565px) {
    .usage {
      grid-template-columns: repeat(3, 1fr);
    }
    .tokens {
      grid-column: 1 / -1;
      padding-right: 0;
      border: 0;
    }
  }
</style>
