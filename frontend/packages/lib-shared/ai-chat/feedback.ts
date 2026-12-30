export const feedbackReasons = [
  'UNDERSTANDING',
  'CONTEXT',
  'UNCLEAR',
  'CODE',
  'UNPROFESSIONAL',
  'CODE_FORMAT',
  'OTHER',
] as const;

export type AgentFeedbackReason = (typeof feedbackReasons)[number];

export const feedbackReasonLabels: Record<AgentFeedbackReason, string> = {
  UNDERSTANDING: 'aiChat.feedbackReasonUnderstanding',
  CONTEXT: 'aiChat.feedbackReasonContext',
  UNCLEAR: 'aiChat.feedbackReasonUnclear',
  CODE: 'aiChat.feedbackReasonCode',
  UNPROFESSIONAL: 'aiChat.feedbackReasonUnprofessional',
  CODE_FORMAT: 'aiChat.feedbackReasonCodeFormat',
  OTHER: 'aiChat.feedbackReasonOther',
};

export const feedbackDescriptionLimit = 200;
