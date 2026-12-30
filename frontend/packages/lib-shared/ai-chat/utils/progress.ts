import type { AgentChatProgressData } from '../../models/ai';

// 同一轮内工具可并行、也可再次使用已结束的调用 ID。只用 actionId 作 SDK 的 part.id
// 会让后一次调用抹掉先前的回执。实时续接和历史回放都按首次出现位置分配独立的展示 ID。
export default function createProgressTracker() {
  const latest = new Map<string, { id: string; sequence: number; running: boolean }>();
  let count = 0;

  function record(data: AgentChatProgressData, cursor?: number) {
    const key = data.actionId && `${data.stage}:${data.actionId}`;
    const previous = key ? latest.get(key) : undefined;
    // 旧版历史可能没有序号，按到达顺序配对。重放的旧帧不能让已结束的操作退回进行中。
    const sequence = cursor ?? data.sequence ?? 0;
    if (previous && previous.sequence > 0 && sequence <= previous.sequence) return undefined;

    const running = data.status === 'RUNNING';
    const id = previous && (previous.running || !running) ? previous.id : `progress_${++count}`;
    if (key) latest.set(key, { id, sequence, running });
    return id;
  }

  function reset() {
    latest.clear();
    count = 0;
  }

  return { record, reset };
}

/** 历史会话和反馈详情按同一规则将起止事件合并为展示步骤。 */
export function mergeProgress(events: AgentChatProgressData[]) {
  const tracker = createProgressTracker();
  const progress = new Map<string, AgentChatProgressData>();
  events.forEach((data) => {
    const id = tracker.record(data);
    if (id) progress.set(id, data);
  });
  return Array.from(progress, ([id, data]) => ({ id, data }));
}
