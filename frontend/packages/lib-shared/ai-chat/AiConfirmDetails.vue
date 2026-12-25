<template>
  <div class="ai-confirm-details">
    <div v-if="title" class="ai-confirm-title">{{ title }}</div>
    <div v-if="details.text">{{ details.text }}</div>
    <dl v-if="details.fields.length">
      <template v-for="(field, index) in details.fields" :key="index">
        <dt>{{ field.label }}</dt>
        <dd>
          <div v-for="(value, valueIndex) in field.values" :key="valueIndex">
            {{ value.text }}<span v-if="value.id" class="ai-confirm-id">{{ value.id }}</span>
          </div>
        </dd>
      </template>
    </dl>
  </div>
</template>

<script setup lang="ts">
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AgentChatConfirmItem } from '@lib/shared/models/ai';

  const props = defineProps<{ item?: AgentChatConfirmItem; values?: Record<string, unknown> }>();
  const { t } = useI18n();
  const isBatchApproval = computed(() => props.item?.title?.trim() === '批量提审');

  const title = computed(() => {
    if (props.values) return t('aiChat.knownFields');
    if (!props.item) return '';
    const name = props.item.title?.trim();
    if (!name || props.item.prompt.trimStart().startsWith(name)) return '';
    return isBatchApproval.value ? t('aiChat.batchApproval') : name;
  });

  function fieldValues(value: string): string[] {
    if (value.startsWith('[') && value.endsWith(']')) {
      try {
        const list: unknown = JSON.parse(value);
        if (Array.isArray(list) && list.length && list.every((entry) => typeof entry === 'string' && entry.trim())) {
          return list;
        }
      } catch {
        // 方括号也可能只是普通文本，无法确定是多选值时保留原文。
      }
    }
    return [value];
  }

  function displayValue(text: string) {
    const id = text.match(/（\d{12,}）$/u)?.[0];
    return { text: id ? text.slice(0, -id.length) : text, id };
  }

  // 仅拆分确认提示中明确标出的字段列表，保留操作对象、字段内换行和原始提交内容。
  const details = computed(() => {
    if (props.values) {
      // 已有信息保留选项边界。复合字段保留完整键值，不截断或猜测字段含义。
      const fields = Object.entries(props.values).map(([label, value]) => {
        const entries = Array.isArray(value) && value.length ? value : [value];
        const values = entries.map((entry) =>
          displayValue(typeof entry === 'string' ? entry : JSON.stringify(entry, null, 2))
        );
        return { label, values };
      });
      return { text: '', fields };
    }
    const prompt = props.item?.prompt ?? '';
    const plain = { text: prompt, fields: [] };
    const header = /^(?:字段|Fields)[ \t]*[:：][ \t]*\r?\n(?=- )/im.exec(prompt);
    if (!header) return plain;

    const rows = prompt
      .slice(header.index + header[0].length)
      .split(/\r?\n(?=- )/)
      .map((row) => row.match(/^- ([^：:\r\n]+)(?:：|:[ \t]+)([\s\S]*)$/u));
    if (!rows.every((row) => row !== null)) return plain;

    const fields = rows.map(([, label, value]) => {
      // 只翻译审批预览的固定文案，记录名称按核实的原文展示。
      if (isBatchApproval.value && label === '审批对象') {
        return { label: t('aiChat.approvalTargets'), values: [displayValue(value)] };
      }
      if (isBatchApproval.value && label === '审批操作' && value === '提交审批') {
        return { label: t('aiChat.approvalAction'), values: [displayValue(t('aiChat.submitApproval'))] };
      }
      return { label, values: fieldValues(value).map(displayValue) };
    });
    return { text: prompt.slice(0, header.index).trimEnd(), fields };
  });
</script>

<style scoped lang="less">
  .ai-confirm-details {
    display: grid;
    gap: 10px;
    font-size: 14px;
    line-height: 22px;
    text-align: left;
    white-space: pre-wrap;
    color: var(--text-n1);
    overflow-wrap: anywhere;
    container-type: inline-size;
    .ai-confirm-title {
      font-weight: 600;
    }
    dl {
      display: grid;
      margin: 0;
      padding: 14px 16px;
      border: 1px solid var(--text-n8);
      border-radius: 6px;
      background: var(--text-n9);
      grid-template-columns: fit-content(32%) minmax(0, 1fr);
      gap: 10px 20px;
    }
    dt {
      color: var(--text-n2);
    }
    dd {
      margin: 0;
    }
    .ai-confirm-id {
      display: inline-block;
      max-width: 100%;
      font-size: 13px;
      font-variant-numeric: tabular-nums;
      color: var(--text-n2);
    }
    @container (max-width: 400px) {
      dl {
        padding: 12px;
        grid-template-columns: minmax(0, 1fr);
        gap: 0;
      }
      dt {
        font-size: 12px;
      }
      dd + dt {
        margin-top: 8px;
      }
    }
  }
</style>
