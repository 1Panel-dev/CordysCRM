import { computed } from 'vue';

import { useI18n } from '../../hooks/useI18n';
import type { AiChatRuntime } from '../runtime/types';
import type { AiChatMessage } from '../types';
import { getAiChatMessageText } from '../utils/message';

// 只从当前轮判断下一步，不把回答、工具参数或 CRM 字段原文拼进用户的指令。
function nextPrompt(question: string, reply: AiChatMessage, page?: string) {
  const answer = getAiChatMessageText(reply).trim();
  if (!answer) return '';
  const steps = reply.parts.flatMap((part) =>
    part.type === 'data-progress' && part.data.stage !== 'thinking' ? [part.data] : []
  );
  const statuses = steps.map((step) => step.status);
  if (statuses.some((status) => ['PENDING', 'UNKNOWN'].includes(status))) return 'verify';
  if (statuses.some((status) => ['PARTIAL', 'RUNNING'].includes(status))) return 'gaps';
  // 同一操作、同一范围随后有成功回执时，允许按答案推荐追问，不改变原步骤的状态。
  const unresolved = steps.some(
    (step) =>
      step.status === 'FAILED' &&
      !steps.some(
        (later) =>
          later.status === 'SUCCESS' &&
          later.sequence > step.sequence &&
          step.actionTitle &&
          step.actionTitle === later.actionTitle &&
          step.details?.input &&
          step.details.input === later.details?.input
      )
  );
  if (unresolved) return 'gaps';
  if (statuses.includes('CANCELLED') || /[？?]$/.test(answer)) return '';

  const topic = question.toLowerCase();
  const result = answer.slice(0, 240).replace(/\*/g, '');
  // 本期没有新增记录时，继续按这些记录分组或评估优先级没有意义。
  if (
    /今日|今天|本周|本月|\btoday\b|\bthis (?:week|month)\b/.test(topic) &&
    /新增|新建|创建|\b(?:new|created)\b/.test(topic) &&
    /^[^。！？\n]*?(?:新增|新建|创建)[^\d。！？\n]{0,16}0\s*[条家个份笔]|^[^.?!\n]*?\b(?:no|0) new\b/i.test(result)
  )
    return 'recent';
  // 只用开头的总体结论判断空结果，避免某个区域的零值盖过整份汇总。
  const [conclusion = ''] = result.split(/[。！？；\n]|，其中|，但/, 1);
  const noMatches =
    /未(?:找到|查到|匹配)|没有(?:满足|符合|匹配)|(?:共|匹配|结果为|新增客户(?:数)?(?:为)?|^)\s*0\s*[条家个份笔]|\bno (?:matching |results|records|new customers|open deals)/i;
  if (
    /审批|\bapprovals?\b/.test(topic) &&
    /(?:共|合计|总数为)\s*0\s*项|暂无待审批|\bno pending approvals\b/i.test(result)
  )
    return '';
  if (noMatches.test(conclusion)) return 'filters';
  if (/话术|文案|邮件|微信|短信|草拟|\b(?:draft|email|message)\b/.test(topic)) return 'rewrite';
  if (/区域|\bregions?\b/.test(topic) && /跟进时间|\bfollow-up date\b/i.test(topic + result)) return 'coverage';
  if (/商机|\bdeals?\b/.test(topic) && /未跟进|没跟进|跟进早于|\b(?:no follow-up|last followed up)\b/.test(topic))
    return 'review';
  if (/今年|本年|\byear-to-date\b/.test(topic) && /赢单|\bclosed-won\b/.test(topic) && !/目标|\btargets?\b/.test(topic))
    return 'targets';
  if (/同期|\bsame period\b/.test(topic) && /实收|回款|\bpayments?\b/.test(topic)) return 'nextSteps';
  if (/最该跟进|优先级|优先跟进|\bprioriti[sz]e\b/.test(topic)) return 'outreach';
  // 逾期也适用于跟进计划和审批，仅在明确涉及款项时建议催收。
  if (/回款|应收|欠款|款项|\b(?:payments?|receivables?)\b/.test(topic)) return 'overdue';
  if (/审批|\bapprovals?\b/.test(topic)) {
    return /数量|总数|多少|汇总|统计|不查.*明细|\b(?:count|total|how many|summary)\b/.test(topic)
      ? 'approvalShare'
      : 'approval';
  }
  if (/商机|\b(?:opportunit(?:y|ies)|deals?)\b/.test(topic)) {
    return /阶段|分布|\bstages?\b/.test(topic) ? 'risks' : 'stages';
  }
  if (/合同|\bcontracts?\b/.test(topic)) return 'contract';
  const count = /多少|总数|数量|\b(?:how many|count|total)\b/.test(topic);
  if (/跟进|沟通|\bfollow[- ]?ups?\b/.test(topic)) return count ? 'trend' : 'followUp';
  if (/线索|\bleads?\b/.test(topic)) return count && !/来源|\bsource\b/.test(topic) ? 'leadSource' : 'priority';
  if (/客户|\b(?:accounts?|customers?)\b/.test(topic)) {
    if (!count) return 'priority';
    return /等级|分级|\btier\b/.test(topic) ? 'tierAdvice' : 'customerTier';
  }
  if (/统计|业绩|报表|简报|趋势|\b(?:report|trend|sales)\b/.test(topic)) return 'trend';

  switch (page) {
    case 'opportunity':
      return 'risks';
    case 'contract':
      return 'contract';
    case 'customer':
    case 'lead':
    case 'contact':
    case 'followPlan':
    case 'followRecord':
      return 'followUp';
    case 'dashboard':
      return 'trend';
    default:
      return statuses.length || /分析|建议|方案|总结|\b(?:analysis|plan|summary)\b/.test(topic) ? 'nextSteps' : '';
  }
}

export default function useAiPromptSuggestion(runtime: AiChatRuntime) {
  const { state } = runtime;
  const { t } = useI18n();
  const suggestion = computed(() => {
    if (
      state.input.value ||
      state.status.value !== 'ready' ||
      state.pendingConfirm.value ||
      state.editingMessageId.value ||
      state.attachments.value.length ||
      state.references.value.length ||
      state.selectedMcps.value.length
    )
      return '';

    const reply = state.messages.value.at(-1);
    const request = state.messages.value.at(-2);
    if (
      reply?.role !== 'assistant' ||
      reply.id === state.dismissedSuggestionId.value ||
      reply.metadata?.finishReason !== 'completed' ||
      reply.metadata.helpful === false ||
      request?.role !== 'user' ||
      request.metadata?.mcps?.length
    )
      return '';

    const question = getAiChatMessageText(request).trim();
    const context = request.metadata?.context;
    const key = nextPrompt(question, reply, context?.references?.[0]?.type ?? context?.page);
    if (!key) return '';
    const prompt = t(`aiChat.suggest.${key}`);
    return prompt === question ? '' : prompt;
  });

  function dismiss() {
    // 切回同一会话时仍尊重本轮选择，不随聊天记录保存。
    state.dismissedSuggestionId.value = state.messages.value.at(-1)?.id;
  }

  function accept() {
    if (!suggestion.value) return;
    runtime.setInput(suggestion.value);
    dismiss();
  }

  return { suggestion, accept, dismiss };
}
