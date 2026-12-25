const targetLabel = /^(?:目标|target|goal)\s*\(([^():：]{1,20})\)$/i;
const actualLabel = /^(?:已完成|actual|completed)$/i;

// 固定六位小数，输入、合计和差额始终按整数处理，不经过浮点数。
export function formatScenarioValue(amount: bigint) {
  const digits = amount.toString().padStart(7, '0');
  const whole = BigInt(digits.slice(0, -6)).toLocaleString('en-US');
  const fraction = digits.slice(-6).replace(/0+$/, '');
  return fraction ? `${whole}.${fraction}` : whole;
}

export function parseScenario(text: string) {
  if (text.length > 2048 || typeof BigInt !== 'function') return;
  const lines = text.trim().split(/\r\n?|\n/);
  if (lines.length < 3 || lines.length > 12) return;

  const rows: { name: string; amount: bigint }[] = [];
  const names = new Set<string>();
  for (let i = 0; i < lines.length; i++) {
    const match = lines[i].trim().match(/^([^:：]{1,80})[:：]\s*(\d{1,24})(?:\.(\d{1,6}))?$/);
    if (!match) return;
    const name = match[1].trim();
    const key = name.normalize('NFKC').toLowerCase().replace(/\s+/g, ' ');
    if (!name || /[\p{C}\p{Zl}\p{Zp}]/u.test(name) || names.has(key)) return;
    if (i >= 2 && (targetLabel.test(key) || actualLabel.test(key) || /^(?:目标|target|goal)$/.test(key))) {
      return;
    }
    names.add(key);
    const amount = BigInt(match[2] + (match[3] ?? '').padEnd(6, '0'));
    if (i !== 1 && !amount) return;
    rows.push({ name, amount });
  }

  const [target, actual, ...items] = rows;
  const unit = target.name.replaceAll('（', '(').replaceAll('）', ')').match(targetLabel)?.[1].trim();
  if (!unit || !actualLabel.test(actual.name)) return;
  return { unit, target: target.amount, actual: actual.amount, items };
}
