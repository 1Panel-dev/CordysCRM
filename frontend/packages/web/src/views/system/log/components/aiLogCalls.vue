<template>
  <div class="calls">
    <section>
      <h3>{{ t('log.modelCalls') }}</h3>
      <article v-for="model in detail.modelUsages" :key="model.modelId">
        <div class="model">
          <strong class="font-medium">{{ model.modelName || model.modelId }}</strong>
          <span v-if="model.modelName">{{ model.modelId }}</span>
          <AiLogCopy compact :text="model.modelId" :label="t('log.modelId')" />
        </div>
        <dl>
          <div v-for="item in metrics(model)" :key="item.label">
            <dt>{{ item.label }}</dt>
            <dd>{{ item.value }}</dd>
          </div>
        </dl>
      </article>
      <div v-if="!detail.modelUsages?.length" class="model">
        <template v-if="trace.modelId">
          {{ t('log.modelId') }}
          <span>{{ trace.modelId }}</span>
          <AiLogCopy compact :text="trace.modelId" :label="t('log.modelId')" />
        </template>
        <span v-else>{{ t('log.noModel') }}</span>
      </div>
      <p v-if="!hasMetrics(detail)">{{ t('log.noMetrics') }}</p>
    </section>
    <section v-if="trace.tools.length">
      <h3>{{ t('log.tools', { count: trace.toolCount }) }}</h3>
      <ol>
        <li v-for="(tool, index) in trace.tools" :key="index">
          <span class="step">{{ index + 1 }}</span>
          <span>{{ tool.name }}</span>
          <span
            :class="{
              'text-[var(--error-0)]': tool.status === 'FAILED',
              'text-[var(--warning-0)]': ['PARTIAL', 'PENDING', 'UNKNOWN'].includes(tool.status),
            }"
          >
            {{ labels[tool.status] || t('log.ended') }}
          </span>
          <span class="text-right">{{ formatLatency(tool.durationMs) }}</span>
        </li>
      </ol>
      <p v-if="trace.toolCount > trace.tools.length">{{ t('log.toolsLimited', { count: trace.tools.length }) }}</p>
    </section>
  </div>
</template>

<script setup lang="ts">
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AiExecutionLogDetail, AiExecutionModelUsage } from '@lib/shared/models/system/log';

  import AiLogCopy from './aiLogCopy.vue';

  import { formatCount, formatLatency, hasMetrics, type readTrace } from './aiLog';

  defineProps<{ detail: AiExecutionLogDetail; trace: ReturnType<typeof readTrace> }>();
  const { t } = useI18n();
  const labels: Record<string, string> = {
    SUCCESS: t('common.success'),
    FAILED: t('common.fail'),
    CANCELLED: t('log.cancelled'),
    PENDING: t('log.pending'),
    UNKNOWN: t('log.unknown'),
    PARTIAL: t('log.partial'),
  };

  function metrics(model: AiExecutionModelUsage) {
    const tokens = [
      { label: t('log.input'), value: formatCount(model.inputTokens) },
      { label: t('log.output'), value: formatCount(model.outputTokens) },
      { label: t('log.tokenCost'), value: formatCount(model.totalTokens) },
    ];
    if (!hasMetrics(model)) return tokens;
    return [
      ...tokens,
      { label: t('log.modelLatency'), value: formatLatency(model.totalLatencyMs) },
      { label: t('log.callCount'), value: formatCount(model.callCount) },
      { label: t('common.success'), value: formatCount(model.successCount) },
      { label: t('common.fail'), value: formatCount(model.failureCount) },
      { label: t('log.fallback'), value: formatCount(model.fallbackCount) },
    ];
  }
</script>

<style scoped lang="less">
  h3 {
    margin: 18px 0 10px;
    font-size: 14px;
    font-weight: 500;
  }
  article {
    margin-bottom: 12px;
    padding: 14px 16px;
    border: 1px solid var(--text-n8);
    border-radius: var(--border-radius-medium);
  }
  .model {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 8px;
  }
  dl {
    display: grid;
    grid-template-columns: repeat(4, 1fr);
    gap: 12px;
    margin-top: 14px;
    dd {
      margin-top: 3px;
      font-weight: 500;
      font-variant-numeric: tabular-nums;
    }
  }
  p,
  dt,
  .model > span {
    font-size: 13px;
    color: var(--text-n2);
  }
  p {
    margin-top: 12px;
  }
  li {
    display: grid;
    grid-template-columns: 24px 1fr auto 80px;
    align-items: center;
    gap: 12px;
    padding: 10px 0;
    border-bottom: 1px solid var(--text-n8);
  }
  .step {
    font-size: 12px;
    border-radius: 50%;
    text-align: center;
    color: var(--primary-0);
    background: var(--primary-7);
    line-height: 24px;
  }
  @container (max-width: 460px) {
    dl {
      grid-template-columns: repeat(2, 1fr);
    }
  }
</style>
