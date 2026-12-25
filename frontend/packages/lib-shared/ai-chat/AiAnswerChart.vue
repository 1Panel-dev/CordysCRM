<template>
  <figure v-if="plot" class="answer-chart">
    <figcaption>
      <strong>{{ plot.title || t('aiChat.chart.title') }}</strong>
      <button v-if="plot.canDraw" type="button" @click="showData = !showData">
        {{ showData ? t('aiChat.chart.viewChart') : t('aiChat.chart.viewData') }}
      </button>
    </figcaption>
    <dl v-if="showData || !plot.canDraw" class="values">
      <div v-for="row in plot.rows" :key="row.name">
        <dt>{{ row.name }}</dt>
        <dd>{{ row.amount }}</dd>
      </div>
    </dl>
    <div v-else-if="plot.kind === 'line'" class="trend">
      <div class="axis">
        <span>{{ plot.highLabel }}</span>
        <span>{{ plot.lowLabel }}</span>
      </div>
      <div class="plot">
        <span v-if="plot.low < 0 && plot.high > 0" class="zero" :style="{ bottom: plot.zero }" />
        <svg
          aria-hidden="true"
          viewBox="0 0 100 100"
          preserveAspectRatio="none"
          :style="{ width: 100 - 100 / plot.rows.length + '%' }"
        >
          <polyline
            :points="plot.points"
            fill="none"
            stroke="currentColor"
            stroke-width="2"
            vector-effect="non-scaling-stroke"
          />
        </svg>
        <div
          v-for="row in plot.rows"
          :key="row.name"
          class="point"
          :title="row.name + ' · ' + row.amount"
          :style="{ '--level': row.level }"
        >
          <span class="period">{{ row.name }}</span>
          <span class="label" :class="{ below: row.below, long: row.label.length > 5 }">{{ row.label }}</span>
        </div>
      </div>
    </div>
    <div v-else-if="plot.kind === 'pie'" class="composition">
      <div class="ring" aria-hidden="true" :style="{ background: plot.gradient }" />
      <div class="legend">
        <template v-for="row in plot.rows" :key="row.name">
          <span class="swatch" :style="{ background: row.color }" />
          <span>{{ row.name }}</span>
          <span class="share">{{ row.share }}</span>
          <span class="amount" :title="row.amount">{{ row.label }}</span>
        </template>
      </div>
    </div>
    <div v-else class="bars">
      <template v-for="row in plot.rows" :key="row.name">
        <span>{{ row.name }}</span>
        <div class="track" aria-hidden="true">
          <div class="bar" :style="{ left: row.left, width: row.width }" />
          <div v-if="plot.low < 0" class="baseline" :style="{ left: plot.zero }" />
        </div>
        <span class="amount" :title="row.amount">{{ row.label }}</span>
      </template>
    </div>
  </figure>
  <details v-else class="chart-original">
    <summary>{{ t('aiChat.chart.unavailable') }}</summary>
    <div>{{ text }}</div>
  </details>
</template>

<script setup lang="ts">
  import type { AnswerChart } from './utils/answerParts';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  const props = defineProps<{ chart?: AnswerChart; text: string }>();
  const { t } = useI18n();
  const showData = ref(false);
  watch(
    () => props.text,
    () => {
      showData.value = false;
    }
  );

  const colors = ['--primary-0', '--info-2', '--warning-1', '--error-2', '--success-2', '--text-n3'];
  const format = (value: number) => value.toLocaleString('en-US', { maximumSignificantDigits: 17 });
  const shortNumber = new Intl.NumberFormat('en-US', { maximumFractionDigits: 2 });
  const plot = computed(() => {
    if (!props.chart) return;
    const { title, kind, rows } = props.chart;
    const values = rows.map((row) => row.value);
    // 柱长以 0 为基线，折线按实际值域标注上下限，图形比例不参与业务计算。
    const min = Math.min(...values);
    const max = Math.max(...values);
    const useRange = kind === 'line' && min !== max;
    const low = useRange ? min : Math.min(0, min);
    const high = useRange ? max : Math.max(0, max);
    const span = high - low || 1;
    // 图上简写长小数，悬停和数据视图保留原数。不能把微小值显示成零，或把不同数据点标成同一个值。
    const distinct = new Set([...values, low, high]);
    const canRound = new Set(Array.from(distinct, shortNumber.format)).size === distinct.size;
    function label(value: number) {
      const exact = format(value);
      if (!canRound || Math.abs(value) < 0.01) return exact;
      const short = shortNumber.format(value);
      return short === exact ? exact : `≈${short}`;
    }
    const total = values.reduce((sum, value) => sum + value, 0);
    const canDraw =
      rows.length >= (kind === 'pie' ? 2 : 3) && rows.length <= (kind === 'pie' ? colors.length : 12) && high !== low;
    const points =
      kind === 'line' && canDraw
        ? values.map((value, i) => `${(100 * i) / (rows.length - 1)},${((high - value) / span) * 100}`).join(' ')
        : '';
    let offset = 0;
    const stops: string[] = [];
    const items = rows.map(({ name, value }, i) => {
      const color = `var(${colors[i % colors.length]})`;
      const share = kind === 'pie' ? (value / total) * 100 : 0;
      if (kind === 'pie') stops.push(`${color} ${offset}% ${offset + share}%`);
      offset += share;
      return {
        name,
        amount: format(value),
        label: label(value),
        below: value < values[i - 1] && value < values[i + 1] && (value - low) / span > 0.2,
        level: `${((value - low) / span) * 100}%`,
        left: `${((Math.min(value, 0) - low) / span) * 100}%`,
        width: `${(Math.abs(value) / span) * 100}%`,
        color,
        share: share > 0 && share < 0.05 ? '<0.1%' : `${Number(share.toFixed(1))}%`,
      };
    });
    return {
      kind,
      title,
      rows: items,
      canDraw,
      low,
      lowLabel: label(low),
      highLabel: label(high),
      high,
      points,
      zero: `${(-low / span) * 100}%`,
      gradient: `conic-gradient(${stops.join(',')})`,
    };
  });
</script>

<style lang="less" scoped>
  .answer-chart {
    container-type: inline-size;
    margin: 0;
    padding: 10px 16px 16px;
    min-width: 0;
    font-size: 13px;
    border: 1px solid var(--text-n8);
    border-radius: 10px;
    color: var(--text-n1);
    background: var(--text-n10);
    line-height: 1.55;
    font-variant-numeric: tabular-nums;
    overflow-wrap: anywhere;
  }
  figcaption,
  .values div {
    display: flex;
    justify-content: space-between;
    align-items: center;
    gap: 12px;
  }
  figcaption {
    margin-bottom: 8px;
    font-size: 14px;
  }
  button {
    flex: none;
    padding: 4px;
    min-height: 32px;
    font-size: 13px;
    border: 0;
    color: var(--primary-0);
    background: transparent;
    cursor: pointer;
    &:hover {
      text-decoration: underline;
    }
    &:focus-visible {
      outline: 2px solid var(--primary-8);
    }
  }
  .values,
  dd {
    margin: 0;
  }
  .values div {
    padding: 6px 0;
    border-top: 1px solid var(--text-n8);
  }
  .amount,
  dd {
    font-weight: 500;
    text-align: right;
  }
  .legend,
  .bars {
    display: grid;
    align-items: center;
    grid-template-columns: fit-content(32%) minmax(0, 1fr) fit-content(35%);
    gap: 12px;
  }
  .track {
    position: relative;
    height: 10px;
    border-radius: 3px;
    background: var(--text-n9);
  }
  .bar {
    position: absolute;
    height: 100%;
    border-radius: inherit;
    background: var(--primary-8);
  }
  .baseline {
    position: absolute;
    top: -2px;
    width: 1px;
    height: 14px;
    background: var(--text-n5);
  }
  .composition {
    display: flex;
    justify-content: center;
    align-items: center;
    gap: 7%;
  }
  .ring {
    flex: none;
    width: min(28%, 134px);
    border-radius: 50%;
    aspect-ratio: 1;
    &::after {
      display: block;
      margin: 18%;
      border-radius: 50%;
      background: var(--text-n10);
      content: '';
      aspect-ratio: 1;
    }
  }
  .legend {
    min-width: 0;
    max-width: 360px;
    flex: 1;
    grid-template-columns: 9px minmax(0, 1fr) auto fit-content(36%);
    gap: 10px;
  }
  .swatch {
    height: 9px;
    border-radius: 3px;
  }
  .share {
    text-align: right;
    color: var(--text-n2);
  }
  @container (max-width: 420px) {
    .composition {
      flex-direction: column;
      gap: 16px;
    }
    .ring {
      width: 104px;
    }
    .legend {
      width: 100%;
    }
  }
  .trend {
    display: flex;
    margin: 32px 0 28px;
    height: 140px;
    font-size: 12px;
    gap: 10px;
  }
  .axis {
    display: flex;
    flex-direction: column;
    justify-content: space-between;
    margin-block: -9px;
    max-width: 22%;
    text-align: right;
    color: var(--text-n2);
  }
  .plot {
    position: relative;
    display: flex;
    flex: 1;
    border-block: 1px solid var(--text-n8);
    &::before,
    .zero {
      position: absolute;
      bottom: 50%;
      width: 100%;
      border-top: 1px dashed var(--text-n8);
      content: '';
    }
    .zero {
      border-top: 1px solid var(--text-n5);
    }
    svg {
      position: absolute;
      left: 50%;
      height: 100%;
      color: var(--primary-8);
      transform: translateX(-50%);
    }
  }
  .point {
    position: relative;
    flex: 1;
    container-type: inline-size;
    text-align: center;
    &::before {
      position: absolute;
      bottom: var(--level);
      left: 50%;
      width: 8px;
      height: 8px;
      border: 2px solid var(--primary-8);
      border-radius: 50%;
      background: var(--text-n10);
      content: '';
      transform: translate(-50%, 50%);
    }
    &:hover::before {
      background: var(--primary-8);
    }
    span {
      position: absolute;
      left: 0;
      overflow: hidden;
      width: 100%;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .period {
      top: calc(100% + 9px);
      color: var(--text-n2);
    }
    .label {
      bottom: calc(var(--level) + 6px);
      font-weight: 500;
      text-shadow: 0 0 3px var(--text-n10), 0 0 3px var(--text-n10);
      &.below {
        top: calc(100% - var(--level) + 6px);
        bottom: auto;
      }
    }
  }
  // 按每个点实际分到的宽度减少标注，保留折线的所有顶点和可核对的原数。
  @container (max-width: 80px) {
    .point .long {
      display: none;
    }
  }
  @container (max-width: 43px) {
    .point span {
      left: 50%;
      width: 200%;
      transform: translateX(-50%);
    }
    .point:not(:nth-of-type(3n + 1), :last-child) span,
    .point:nth-last-child(2) span {
      display: none;
    }
    .point:first-of-type span {
      left: 0;
      text-align: left;
      transform: none;
    }
    .point:last-child span {
      right: 0;
      left: auto;
      text-align: right;
      transform: none;
    }
  }
  .chart-original {
    font-size: 13px;
    color: var(--text-n2);
    summary {
      cursor: pointer;
    }
    div {
      white-space: pre-wrap;
      overflow-wrap: anywhere;
    }
  }
</style>
