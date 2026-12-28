import type { TableQueryParams } from '../common';

export interface LoginLogParams extends TableQueryParams {
  operator: string | null;
  startTime?: number;
  endTime?: number;
}

export interface LoginLogItem {
  id: string;
  createTime: number;
  operator: string;
  loginAddress: string;
  platform: 'WEB' | 'MOBILE'; // 平台,WEB\MOBILE
  operatorName: string;
}

export interface OperationLogParams extends LoginLogParams {
  type?: string | null;
  module?: string | null;
}

export interface OperationLogItem {
  id: string;
  operator: string;
  operatorName: string;
  createTime: number;
  module: string;
  type: string;
  resourceName: string;
  detail: string;
}

export interface OperationLogDetailDiffItem {
  column: string;
  oldValue: string;
  newValue: string;
  columnName: string;
  oldValueName: string | number;
  newValueName: string | number;
  type: string;
}

export interface OperationLogDetail extends OperationLogItem {
  diffs?: OperationLogDetailDiffItem[];
}

export type AiExecutionLogOperator = 'auto' | string;
export type AiExecutionLogOperationType = 'data_write' | 'data_read' | 'task_execution' | 'model_call';
export type AiExecutionLogStatus = 'success' | 'failed' | 'partial' | 'cancelled';

export interface AiExecutionLogParams extends LoginLogParams {
  status?: AiExecutionLogStatus | null;
  keyword?: string;
}

export interface AiExecutionLogItem {
  id: string;
  operator: AiExecutionLogOperator;
  operatorName?: string;
  name: string;
  runId: string;
  totalTokens?: number;
  callCount?: number;
  failureCount?: number;
  totalLatencyMs?: number;
  callTime?: number;
  status: AiExecutionLogStatus;
}

export interface AiExecutionModelUsage {
  modelId: string;
  modelName?: string;
  inputTokens?: number;
  outputTokens?: number;
  totalTokens?: number;
  callCount?: number;
  successCount?: number;
  failureCount?: number;
  fallbackCount?: number;
  totalLatencyMs?: number;
}

export interface AiExecutionLogDetail extends AiExecutionLogItem {
  inputTokens?: number;
  outputTokens?: number;
  callIp?: string;
  prompt?: string;
  trace?: string;
  modelUsages?: AiExecutionModelUsage[];
}
