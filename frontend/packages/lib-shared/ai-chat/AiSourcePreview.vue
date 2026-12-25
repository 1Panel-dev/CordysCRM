<template>
  <div v-if="loading" role="status">{{ t('aiChat.loadingSource') }}</div>
  <dl v-else-if="fields.length" class="ai-source-preview">
    <template v-for="[label, value] in fields" :key="label">
      <dt>{{ label }}</dt>
      <dd>{{ value }}</dd>
    </template>
  </dl>
  <div v-else role="status">{{ t('aiChat.sourceUnavailable') }}</div>
</template>

<script setup lang="ts">
  import {
    type ApprovalAccess,
    canReadReferenceRow,
    isFollowUp,
    needsReferenceApproval,
    toCrmFormKey,
  } from './composables/useAiReferenceSearch';
  import { CustomerFollowPlanStatusEnum } from '@lib/shared/enums/customerEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { formatThousands } from '@lib/shared/method';
  import { readRichText } from '@lib/shared/method/richText';
  import type { AiAnswerSource, AiEntityType } from '@lib/shared/models/ai';
  import type { RichTextNode } from '@lib/shared/models/richText';

  interface SourceDetail {
    id: string;
    name?: string;
    hasPermission?: boolean;
    ownerName?: string;
    customerName?: string;
    opportunityName?: string;
    clueName?: string;
    stageName?: string;
    amount?: number;
    content?: string;
    status?: string;
    estimatedTime?: number;
    followTime?: number;
    updateTime?: number;
  }

  const props = defineProps<{
    source: AiAnswerSource;
    load: (id: string) => Promise<SourceDetail>;
    canRead: (type: AiEntityType) => boolean;
    useApproval: (formType: string) => ApprovalAccess;
  }>();
  const { t } = useI18n();
  const { type, id } = props.source;
  const approval = props.useApproval(toCrmFormKey(type));
  const loading = ref(true);
  const detail = shallowRef<SourceDetail>();

  // 预览随弹窗销毁。每次打开重新核对详情和审批读取权限，不从历史消息恢复业务字段。
  onMounted(async () => {
    try {
      if (!props.canRead(type)) return;
      const [row] = await Promise.all([
        props.load(id),
        needsReferenceApproval(type) && approval.initApprovalPermission(true),
      ]);
      if (row?.id === id && props.canRead(type) && canReadReferenceRow(type, row, approval)) detail.value = row;
    } catch {
      detail.value = undefined;
    } finally {
      loading.value = false;
    }
  });

  function formatDate(time?: number) {
    if (!time || !Number.isFinite(new Date(time).getTime())) return '';
    return new Date(time).toLocaleString([], { dateStyle: 'medium', timeStyle: 'short' });
  }

  // 跟进内容可能是编辑器文档，预览只取正文，忽略图片、链接地址和排版属性。
  function followText(value?: string) {
    const doc = readRichText(value);
    if (!doc) return value;
    function read(node: RichTextNode, depth: number): string {
      if (!node || typeof node !== 'object' || depth > 24) return '';
      if (node.type === 'text') return typeof node.text === 'string' ? node.text : '';
      if (node.type === 'hardBreak') return '\n';
      if (!('content' in node) || !Array.isArray(node.content)) return '';
      return node.content
        .map((child) => read(child, depth + 1))
        .join(['paragraph', 'heading'].includes(node.type) ? '' : '\n');
    }
    return doc.content.map((item) => read(item, 0)).join('\n');
  }

  const planStates = new Map<string, string>([
    [CustomerFollowPlanStatusEnum.PREPARED, 'common.notStarted'],
    [CustomerFollowPlanStatusEnum.UNDERWAY, 'common.inProgress'],
    [CustomerFollowPlanStatusEnum.COMPLETED, 'common.completed'],
    [CustomerFollowPlanStatusEnum.CANCELLED, 'common.canceled'],
  ]);

  const fields = computed(() => {
    const row = detail.value;
    if (!row || !props.canRead(type)) return [];
    const planState = type === 'followPlan' && row.status && planStates.get(row.status);
    return [
      [t('aiChat.sourceName'), row.name],
      [t('aiChat.entity.customer'), row.customerName],
      [t('aiChat.entity.opportunity'), isFollowUp(type) && row.opportunityName],
      [t('aiChat.entity.lead'), isFollowUp(type) && row.clueName],
      [t('aiChat.sourceStage'), row.stageName],
      [t('aiChat.sourceAmount'), formatThousands(row.amount, { maximumFractionDigits: 20 })],
      [t('aiChat.sourceOwner'), row.ownerName],
      [t('aiChat.sourceFollowTime'), type === 'followRecord' && formatDate(row.followTime)],
      [t('aiChat.sourcePlanTime'), type === 'followPlan' && formatDate(row.estimatedTime)],
      [t('common.status'), planState && t(planState)],
      [t('aiChat.sourceContent'), isFollowUp(type) && followText(row.content)],
      [t('common.updateTime'), formatDate(row.updateTime)],
      [t('aiChat.sourceId'), row.id],
    ].filter((pair): pair is [string, string] => typeof pair[1] === 'string' && Boolean(pair[1].trim()));
  });
</script>

<style scoped lang="less">
  .ai-source-preview {
    display: grid;
    margin: 0;
    font-size: 14px;
    line-height: 1.6;
    grid-template-columns: minmax(0, max-content) minmax(0, 1fr);
    gap: 10px 16px;
    dt {
      color: var(--text-n2);
    }
    dd {
      margin: 0;
      white-space: pre-wrap;
      color: var(--text-n1);
      overflow-wrap: anywhere;
    }
  }
</style>
