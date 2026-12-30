import type { AggregateMethod, AggregateValues } from './type';

interface DecimalValue {
  units: bigint;
  scale: number;
  count?: bigint;
}

type SelectedValues = Partial<Record<AggregateMethod, DecimalValue | null>>;
export type SummaryValues = AggregateValues | Record<string, SelectedValues>;

function parseDecimal(raw: unknown): DecimalValue | undefined {
  if (typeof raw !== 'number' && typeof raw !== 'string') return undefined;
  const text = String(raw).trim();
  const match = /^([+-]?)(\d*|\d{1,3}(?:,\d{3})+)(?:\.(\d+))?(?:e([+-]?\d+))?$/i.exec(text);
  if (!match || (!match[2] && !match[3])) return undefined;
  const [, sign, whole, fraction = '', exponent = '0'] = match;
  // 限制异常指数，避免展开超长字符串。
  if (Math.abs(Number(exponent)) > 1000) return undefined;
  const units = BigInt(sign + whole.replace(/,/g, '') + fraction);
  const scale = fraction.length - Number(exponent);
  return { units: scale < 0 ? units * 10n ** BigInt(-scale) : units, scale: Math.max(0, scale) };
}

function scaledUnits(value: DecimalValue, scale: number) {
  return value.units * 10n ** BigInt(scale - value.scale);
}

// 同一行的字段重复时，与全量汇总一样只取最大有效数值，保留原始精度。
export function maxAggregateSourceValue<T>(current: T | undefined, next: T): T {
  if (current === undefined) return next;
  const a = parseDecimal(current);
  const b = parseDecimal(next);
  if (!a) return next;
  if (!b) return current;
  const scale = Math.max(a.scale, b.scale);
  return scaledUnits(a, scale) > scaledUnits(b, scale) ? current : next;
}

export function formatAggregateValue(raw: number | string | DecimalValue | null | undefined) {
  // 未返回结果时保留占位符，字段全空时显示为 0。
  if (raw === undefined) return '—';
  if (raw === null || raw === '') return '0';
  const value = typeof raw === 'object' ? raw : parseDecimal(raw);
  if (!value) return '—';

  // 先按绝对值四舍五入到百分位，平均值直接用原始总和与条数计算。
  const { units, scale, count = 1n } = value;
  const magnitude = units < 0n ? -units : units;
  const divisor = count * 10n ** BigInt(scale);
  const hundredths = (magnitude * 100n + divisor / 2n) / divisor;
  const sign = units < 0n && hundredths !== 0n ? '-' : '';
  const digits = hundredths.toString().padStart(3, '0');
  const whole = digits.slice(0, -2).replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  const fraction = digits.slice(-2).replace(/0+$/, '');
  return sign + whole + (fraction ? `.${fraction}` : '');
}

export function aggregateSelectedValues(rawValues: unknown[], methods: AggregateMethod[]): SelectedValues {
  const values = rawValues.map(parseDecimal).filter((value) => value !== undefined);
  if (!values.length) return Object.fromEntries(methods.map((method) => [method, null]));

  // 按原始数据的最大小数位对齐，用整数累加和比较。
  const scale = values.reduce((max, value) => Math.max(max, value.scale), 0);
  const units = values.map((value) => scaledUnits(value, scale));
  const result: SelectedValues = {};
  if (methods.includes('SUM') || methods.includes('AVG')) {
    const sum = units.reduce((total, value) => total + value, 0n);
    if (methods.includes('SUM')) result.SUM = { units: sum, scale };
    if (methods.includes('AVG')) result.AVG = { units: sum, scale, count: BigInt(units.length) };
  }
  if (methods.includes('MIN')) result.MIN = { units: units.reduce((a, b) => (a < b ? a : b)), scale };
  if (methods.includes('MAX')) result.MAX = { units: units.reduce((a, b) => (a > b ? a : b)), scale };
  return result;
}
