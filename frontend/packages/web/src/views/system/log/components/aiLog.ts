import dayjs from 'dayjs';

import { useI18n } from '@lib/shared/hooks/useI18n';
import type { AiExecutionLogItem } from '@lib/shared/models/system/log';

const numberFormat = new Intl.NumberFormat();
export function formatCount(value?: number) {
  return value == null ? '—' : numberFormat.format(value);
}

// 旧版仅统计 Token，调用次数和耗时固定写为 1 和 0，不能据此推断真实调用情况。
export function hasMetrics(usage: Pick<AiExecutionLogItem, 'callCount' | 'totalLatencyMs'>) {
  return usage.callCount === 0 || (usage.totalLatencyMs ?? 0) > 0;
}

export function formatLatency(ms?: number) {
  if (ms == null) return '—';
  return ms < 1000 ? `${ms} ms` : `${Number((ms / 1000).toFixed(2))} s`;
}

export function formatTime(time?: number) {
  return time ? dayjs(time).format('YYYY-MM-DD HH:mm:ss') : '—';
}

export function operatorName(row: AiExecutionLogItem) {
  return row.operator === 'auto' ? useI18n().t('log.autoExecution') : row.operatorName || row.operator || '—';
}

// 新版保存带截断标识的摘要。旧记录可能是纯文本、普通 JSON 或不完整的 JSON。
export function readTrace(raw = '') {
  let record: Record<string, unknown> = {};
  let plain = '';
  try {
    const parsed = raw && JSON.parse(raw);
    if (parsed && typeof parsed === 'object') record = parsed;
    else plain = typeof parsed === 'string' ? parsed : raw;
  } catch {
    plain = raw;
  }

  const text = (value: unknown) => (typeof value === 'string' ? value : '');
  const error = record.error && typeof record.error === 'object' ? (record.error as Record<string, unknown>) : {};
  const tools = Array.isArray(record.tools)
    ? record.tools
        .filter((item) => item && typeof item.name === 'string')
        .map((item) => ({
          name: text(item.name),
          status: text(item.status),
          durationMs: typeof item.durationMs === 'number' ? item.durationMs : undefined,
        }))
    : [];
  return {
    tools,
    toolIssueCount:
      typeof record.toolIssueCount === 'number'
        ? record.toolIssueCount
        : tools.filter((tool) => ['FAILED', 'PARTIAL', 'PENDING', 'UNKNOWN', 'CANCELLED'].includes(tool.status)).length,
    toolCount: typeof record.toolCount === 'number' ? record.toolCount : tools.length,
    durationMs: typeof record.durationMs === 'number' ? record.durationMs : undefined,
    modelId: text(record.modelId),
    plain,
    answer: text(record.answer),
    error: text(record.error) || text(error.message),
    errorCode: text(record.errorCode) || text(error.code),
    promptTruncated: record.promptTruncated === true,
    promptLength: typeof record.promptLength === 'number' ? record.promptLength : undefined,
    truncated: ['truncated', 'answerTruncated', 'modelIdTruncated', 'errorTruncated', 'errorCodeTruncated'].some(
      (key) => record[key] === true
    ),
    answerLength: record.answerTruncated && typeof record.answerLength === 'number' ? record.answerLength : undefined,
  };
}
