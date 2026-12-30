import dayjs from 'dayjs';

import type { AgentFeedbackFilter } from '@lib/shared/models/system/agentFeedback';

export const recentDays = 7;

// 使用本地自然日，保证筛选、统计及导出的起止时间一致。
export function feedbackPeriod(days: number): AgentFeedbackFilter {
  if (!days) return {};
  const today = dayjs();
  return {
    startTime: today
      .subtract(days - 1, 'day')
      .startOf('day')
      .valueOf(),
    endTime: today.endOf('day').valueOf(),
  };
}
