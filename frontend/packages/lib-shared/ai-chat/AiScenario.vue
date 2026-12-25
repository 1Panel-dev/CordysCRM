<template>
  <section v-if="result" class="ai-scenario" :aria-label="t('aiChat.scenario.title')">
    <div class="heading">
      <strong>{{ t('aiChat.scenario.title') }}</strong>
      <span>{{ t('aiChat.scenario.unit', { unit: result.unit }) }}</span>
    </div>
    <div class="projection" role="status" aria-atomic="true">
      <span>
        {{ t('aiChat.scenario.total') }}
        <strong>{{ formatScenarioValue(result.total) }}</strong>
      </span>
      <span :class="{ reached: result.total >= result.target }">{{ result.status }}</span>
    </div>
    <div class="track" aria-hidden="true">
      <div :style="{ width: result.totalWidth }" />
      <div :style="{ width: result.actualWidth }" />
    </div>
    <div class="baseline">
      <span>{{ t('aiChat.scenario.actual', { amount: formatScenarioValue(result.actual) }) }}</span>
      <span>{{ t('aiChat.scenario.target', { amount: formatScenarioValue(result.target) }) }}</span>
    </div>
    <fieldset>
      <legend>{{ t('aiChat.scenario.choose') }}</legend>
      <div
        v-for="item in result.items"
        :key="item.name"
        class="choice"
        :class="{ selected: selected.includes(item.name) }"
      >
        <slot
          :label="item.name"
          :checked="selected.includes(item.name)"
          :update="(on: boolean) => select(item.name, on)"
        />
        <span class="amount">+{{ formatScenarioValue(item.amount) }}</span>
      </div>
    </fieldset>
    <div class="hint">{{ t('aiChat.scenario.hint') }}</div>
  </section>
  <div v-else class="fallback">{{ text }}</div>
</template>

<script setup lang="ts">
  import { formatScenarioValue, parseScenario } from './utils/scenario';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  const props = defineProps<{ text: string }>();
  const { t } = useI18n();
  const scenario = computed(() => parseScenario(props.text));
  const selected = ref<string[]>([]);
  function select(name: string, on: boolean) {
    selected.value = on ? [...selected.value, name] : selected.value.filter((item) => item !== name);
  }
  watch(scenario, () => {
    selected.value = [];
  });

  const result = computed(() => {
    const data = scenario.value;
    if (!data) return;
    const total = data.items.reduce(
      (sum, item) => (selected.value.includes(item.name) ? sum + item.amount : sum),
      data.actual
    );
    let status = t('aiChat.scenario.met');
    if (total < data.target) {
      status = t('aiChat.scenario.short', { amount: formatScenarioValue(data.target - total) });
    } else if (total > data.target) {
      status = t('aiChat.scenario.over', { amount: formatScenarioValue(total - data.target) });
    }
    // 仅用于绘制进度，超过目标的金额仍在文字中完整展示。
    const width = (value: bigint) => `${Math.min(100, (Number(value) / Number(data.target)) * 100)}%`;
    return { ...data, total, status, totalWidth: width(total), actualWidth: width(data.actual) };
  });
</script>

<style lang="less" scoped>
  .ai-scenario {
    padding: 14px 16px;
    min-width: 0;
    font-size: 14px;
    border: 1px solid var(--text-n8);
    border-radius: 10px;
    color: var(--text-n1);
    background: var(--text-n10);
    line-height: 1.5;
    font-variant-numeric: tabular-nums;
    overflow-wrap: anywhere;
  }
  .heading,
  .projection,
  .baseline {
    display: flex;
    flex-wrap: wrap;
    justify-content: space-between;
    align-items: baseline;
    gap: 4px 12px;
  }
  .heading span,
  .baseline,
  .hint,
  legend {
    font-size: 13px;
    color: var(--text-n2);
  }
  .projection {
    margin-top: 12px;
    strong {
      margin-left: 4px;
      font-size: 18px;
    }
    .reached {
      padding: 2px 8px;
      border-radius: 6px;
      background: var(--success-4);
    }
  }
  .track {
    position: relative;
    overflow: hidden;
    margin: 8px 0;
    height: 8px;
    border-radius: 4px;
    background: var(--text-n8);
    div {
      position: absolute;
      height: 100%;
      background: var(--primary-3);
      &:last-child {
        background: var(--primary-8);
      }
    }
  }
  fieldset {
    margin: 16px 0 6px;
    padding: 0;
    min-width: 0;
    border: 0;
  }
  legend {
    padding: 0 0 4px;
    max-width: 100%;
  }
  .choice {
    display: grid;
    align-items: center;
    border-top: 1px solid var(--text-n8);
    grid-template-columns: minmax(0, 1fr) fit-content(48%);
    gap: 8px;
    :slotted(.option) {
      display: flex;
      align-items: center;
      padding: 6px 0;
      min-height: 44px;
    }
    &.selected .amount {
      font-weight: 600;
      color: var(--primary-8);
    }
  }
  .amount {
    text-align: right;
  }
  .fallback {
    white-space: pre-wrap;
    overflow-wrap: anywhere;
  }
</style>
