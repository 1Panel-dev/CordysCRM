import { computed, ref } from 'vue';

import { useI18n } from '../../hooks/useI18n';
import type { AiBusinessContext } from '../../models/ai';
import type { AiChatRuntime } from '../runtime/types';
import { useAiChatRuntime } from '../runtime/useAiChatRuntime';

// 卡片按提问类型匹配图标，长指令只在卡片上简写，点击仍填入原文。
const promptCards: Record<string, { icon: string; caption?: string }> = {
  pending: { icon: 'iconicon_check_rectangle' },
  priority: { icon: 'iconicon_flag' },
  talk: { icon: 'iconicon_user_talk' },
  nextSteps: { icon: 'iconicon_time' },
  plan: { icon: 'iconicon_calendar' },
  record: { icon: 'iconicon_edit' },
  connections: { icon: 'iconicon_link' },
  contacts: { icon: 'iconicon_usergroup' },
  compare: { icon: 'iconicon_order_adjustment_column' },
  summarizeProgress: { icon: 'iconicon_timeline' },
  customerProgress: { icon: 'iconicon_timeline', caption: 'aiChat.card.customerProgress' },
  payments: { icon: 'iconicon_money_circle' },
  terms: { icon: 'iconicon_contract' },
  due: { icon: 'iconicon_calendar' },
  reminder: { icon: 'iconicon_chat' },
  pipeline: { icon: 'iconicon_chart_pie', caption: 'aiChat.card.pipeline' },
  closingSoon: { icon: 'iconicon_calendar', caption: 'aiChat.card.closingSoon' },
  risks: { icon: 'iconicon_error_circle' },
  stage: { icon: 'iconicon_target' },
  reportSummary: { icon: 'iconicon_dashboard', caption: 'aiChat.card.reportSummary' },
  stalledDeals: { icon: 'iconicon_time', caption: 'aiChat.card.stalledDeals' },
  regionCoverage: { icon: 'iconicon_map', caption: 'aiChat.card.regionCoverage' },
  reportTrend: { icon: 'iconicon_data', caption: 'aiChat.card.reportTrend' },
  emptyCustomerLookup: { icon: 'iconicon_search', caption: 'aiChat.card.emptyCustomerLookup' },
  emptySalesBrief: { icon: 'iconicon_file', caption: 'aiChat.card.emptySalesBrief' },
  emptyReceivablesSummary: { icon: 'iconicon_money_circle', caption: 'aiChat.card.emptyReceivablesSummary' },
  emptyOpportunityStats: { icon: 'iconicon_chart_pie' },
};

export function describeListScope(query: Pick<AiBusinessContext, 'viewId' | 'keyword'>, viewName?: string) {
  const { t } = useI18n();
  const { viewId, keyword } = query;
  return [
    viewId && viewId !== 'ALL' && (viewName || t('aiContext.view', { name: viewId })),
    keyword && t('aiContext.keyword', { keyword }),
  ]
    .filter(Boolean)
    .join(' · ');
}

export default function useAiBusiness(runtime: AiChatRuntime = useAiChatRuntime()) {
  const { t } = useI18n();
  const { pageContext, omitPage, references, selectedMcps } = runtime.state;
  const context = computed<AiBusinessContext | undefined>(() => {
    if (selectedMcps.value.length) return undefined;
    const page = omitPage.value ? undefined : pageContext.value;
    if (!references.value.length) return page;
    return { ...page, references: references.value };
  });

  function showFilterInLabel(data?: AiBusinessContext) {
    if (!data?.filters || data.record || data.selected?.length) return false;
    // 单独的视图名不受翻译长度限制，只有组合筛选等较长描述才折叠。
    const viewOnly = data.viewId && data.viewId !== 'ALL' && !data.keyword && !data.listFilter;
    return viewOnly || data.filters.length <= 16;
  }

  function describePage(data?: AiBusinessContext) {
    if (!data?.page) return '';
    const label = t(`aiChat.entity.${data.page}`);
    if (data.page === 'dashboard') return showFilterInLabel(data) ? `${label} · ${data.filters}` : label;
    if (data.record) return `${label} · ${data.record.name}`;
    if (data.selected?.length) return `${label} · ${t('aiChat.selected', { count: data.selected.length })}`;
    if (showFilterInLabel(data)) return `${label} · ${data.filters}`;
    return data.filters ? `${label} · ${t('aiChat.filtered')}` : label;
  }

  function pageDetail(data?: AiBusinessContext) {
    return [showFilterInLabel(data) ? '' : data?.filters, data?.selected?.map((item) => item.name).join(', ')]
      .filter(Boolean)
      .join('\n');
  }

  const promptGroup = ref('sales');
  const canSwitchGroup = computed(() => !context.value && !selectedMcps.value.length);
  const managementPrompts = ['reportSummary', 'stalledDeals', 'regionCoverage', 'reportTrend'];
  const suggestions = computed(() => {
    if (selectedMcps.value.length) return [];
    const data = context.value;
    const entity = data?.references?.[0]?.type ?? data?.page;
    const targets = data?.references?.length ? data.references : data?.selected;
    const scoped = data?.record || targets?.length;
    if (targets && targets.length > 1) {
      if (targets.some((item) => item.type !== entity))
        return ['connections', 'summarizeProgress', 'pending', 'nextSteps'];
      if (entity === 'contract') return ['payments', 'due', 'terms', 'nextSteps'];
      if (entity === 'opportunity') return ['compare', 'risks', 'stage', 'nextSteps'];
      return ['priority', 'compare', 'pending', 'nextSteps'];
    }
    if (entity === 'dashboard' || (canSwitchGroup.value && promptGroup.value === 'management'))
      return managementPrompts;
    if (!entity) return ['emptyCustomerLookup', 'emptySalesBrief', 'emptyReceivablesSummary', 'emptyOpportunityStats'];
    if (entity === 'contract') return ['payments', 'terms', 'due', 'reminder'];
    if (entity === 'followRecord') return ['summarizeProgress', 'pending', 'talk', 'plan'];
    if (entity === 'followPlan') return ['pending', 'priority', 'talk', 'nextSteps'];
    if (entity === 'opportunity')
      return scoped ? ['risks', 'stage', 'pending', 'plan'] : ['pipeline', 'closingSoon', 'stalledDeals', 'risks'];
    if (scoped && entity === 'customer') return ['customerProgress', 'talk', 'record', 'plan'];
    if (entity === 'customer') return ['priority', 'regionCoverage', 'pending', 'plan'];
    if (scoped && entity === 'lead') return ['summarizeProgress', 'talk', 'record', 'plan'];
    return [scoped ? 'summarizeProgress' : 'priority', entity === 'contact' ? 'contacts' : 'pending', 'talk', 'plan'];
  });

  const suggestionCards = computed(() =>
    suggestions.value.map((key) => ({
      key,
      icon: promptCards[key]?.icon ?? 'iconicon_chat',
      title: t(`aiChat.short.${key}`),
      caption: t(promptCards[key]?.caption ?? `aiChat.${key}`),
    }))
  );

  const showQuickPrompts = computed(() =>
    Boolean(
      context.value && runtime.state.messages.value.length && !runtime.state.loading.value && !runtime.state.input.value
    )
  );

  let lastPrompt = '';
  function usePrompt(key: string) {
    const draft = runtime.state.input.value.trimEnd();
    const prompt = t(`aiChat.${key}`);
    // 选中引用会更换整组快捷提问。只替换上次填入且未经编辑的文本，保留手写草稿。
    if (!draft || draft === lastPrompt) {
      lastPrompt = prompt;
      runtime.setInput(prompt);
    } else if (!draft.split('\n').includes(prompt)) {
      lastPrompt = '';
      runtime.setInput(`${draft}\n${prompt}`);
    }
  }

  function removeReference(index: number) {
    references.value = references.value.filter((_, i) => i !== index);
  }

  return {
    context,
    references,
    pageContext,
    omitPage,
    promptGroup,
    canSwitchGroup,
    suggestions,
    suggestionCards,
    usePrompt,
    removeReference,
    showQuickPrompts,
    describePage,
    pageDetail,
  };
}
