import type { AgentFeedbackReason } from '../../ai-chat/feedback';
import type { AgentChatProgressData } from '../ai';
import type { TableQueryParams } from '../common';

export interface AgentFeedbackFilter {
  startTime?: number;
  endTime?: number;
  keyword?: string;
  reason?: AgentFeedbackReason;
}

export type AgentFeedbackQuery = AgentFeedbackFilter & Pick<TableQueryParams, 'current' | 'pageSize'>;

export interface AgentFeedbackItem {
  id: string;
  feedbackTime: number;
  userName?: string;
  reasons: AgentFeedbackReason[];
  description?: string;
  modelName?: string;
  conversationTitle?: string;
}

export interface AgentFeedbackStats {
  total: number;
  counts: Partial<Record<AgentFeedbackReason, number>>;
}

export interface AgentFeedbackDetail {
  question?: string;
  answer?: string;
  progress?: (Omit<AgentChatProgressData, 'title'> & { actionTitle: string })[];
}
