interface AiChartDataItem {
  name: string;
  value: number;
}

export interface AiXyChartSeries {
  name: string;
  type: 'bar' | 'line';
  data: number[];
}

interface ParsedMermaidXyChart {
  kind: 'xy';
  title: string;
  indicatorName: string;
  xData: string[];
  series: AiXyChartSeries[];
}

interface ParsedMermaidPieChart {
  kind: 'pie';
  title: string;
  data: AiChartDataItem[];
}

export type ParsedAiChart = ParsedMermaidXyChart | ParsedMermaidPieChart;

const MAX_ITEMS = 60;

// 转换前后比较十进制有效位及小数点位置，避免 JSON.parse 先将超精度数字四舍五入。
function decimalKey(text: string) {
  const [base, exponent = '0'] = text.toLowerCase().split('e');
  const [whole, fraction = ''] = base.replace(/^[+-]/, '').split('.');
  const digits = (whole + fraction).replace(/^0+/, '');
  return digits ? [digits.replace(/0+$/, ''), digits.length - fraction.length + Number(exponent)].join('e') : '0';
}

function parseValue(raw: string): number | undefined {
  const text = raw.trim();
  if (text.length > 64 || !/^[+-]?(?:\d+(?:\.\d+)?|\.\d+)(?:[eE][+-]?\d{1,3})?$/.test(text)) return;
  const value = Number(text);
  if (!Number.isFinite(value) || Math.abs(value) > Number.MAX_SAFE_INTEGER) return;
  if (decimalKey(text) !== decimalKey(String(value))) return;
  return value;
}

function parseLabel(raw: string): string | undefined {
  let label = raw.trim();
  if (label.startsWith('"')) {
    try {
      label = JSON.parse(label).trim();
    } catch {
      return;
    }
  } else if (label.includes('"')) {
    return;
  }
  if (!label || label.length > 160 || /[<>\p{C}\p{Zl}\p{Zp}]/u.test(label)) return;
  return label;
}

// 标签可含逗号，也兼容未加引号的月份等分类。遇到空项或重复项，整张图回退到原文。
function parseCategories(text: string): string[] | undefined {
  const labels: string[] = [];
  const token = /\s*("(?:\\.|[^"\\])*"|[^\s",[\]][^",[\]]{0,159})\s*(,|$)/y;
  for (let i = 0; i < MAX_ITEMS; i++) {
    const match = token.exec(text);
    if (!match || /^(?:null|undefined|true|false|NaN|Infinity)$/i.test(match[1].trim())) return;
    const label = parseLabel(match[1]);
    if (!label || labels.includes(label)) return;
    labels.push(label);
    if (!match[2]) return labels;
  }
}

function parseSeries(text: string) {
  const values = text.split(',');
  if (values.length > MAX_ITEMS) return;
  const data = values.map(parseValue);
  return data.every((value): value is number => value !== undefined) ? data : undefined;
}

function parseXy(lines: string[], defaultIndicatorName: string): ParsedMermaidXyChart | undefined {
  let title = '';
  let xData: string[] | undefined;
  let indicatorName: string | undefined;
  const series: AiXyChartSeries[] = [];
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];
    const heading = line.match(/^title\s+(.+)$/i);
    const xAxis = line.match(/^x-axis\s+(?:("(?:\\.|[^"\\])*")\s+)?\[(.*)\]$/i);
    const yAxis = line.match(/^y-axis\s+(?:("(?:\\.|[^"\\])*")\s*)?(?:(\S+?)\s*-->\s*(\S+))?$/i);
    const row = line.match(/^(bar|line)\s+(?:("(?:\\.|[^"\\])*")\s+)?\[(.*)\]$/i);
    if (heading && !title) {
      const name = parseLabel(heading[1]);
      if (!name) return;
      title = name;
    } else if (xAxis && !xData) {
      if (xAxis[1] && !parseLabel(xAxis[1])) return;
      xData = parseCategories(xAxis[2]);
      if (!xData) return;
    } else if (yAxis && indicatorName === undefined && !series.length) {
      if (yAxis[2]) {
        const start = parseValue(yAxis[2]);
        const end = parseValue(yAxis[3]);
        if (start === undefined || end === undefined || start >= end) return;
      }
      indicatorName = yAxis[1] ? parseLabel(yAxis[1]) : defaultIndicatorName;
      if (indicatorName === undefined) return;
    } else if (row && series.length < MAX_ITEMS) {
      const data = parseSeries(row[3]);
      const indicator = indicatorName ?? defaultIndicatorName;
      const defaultName = series.length ? `${indicator}${series.length + 1}` : indicator;
      const name = row[2] ? parseLabel(row[2]) : defaultName;
      if (!data || name === undefined || series.some((item) => item.name === name)) return;
      series.push({ type: row[1].toLowerCase() === 'bar' ? 'bar' : 'line', name, data });
    } else {
      return;
    }
  }
  const length = xData?.length;
  if (!xData || !series.length || series.some((item) => item.data.length !== length)) return;
  return { kind: 'xy', title, indicatorName: indicatorName ?? defaultIndicatorName, xData, series };
}

function parsePie(lines: string[], headerTitle?: string): ParsedMermaidPieChart | undefined {
  let title = headerTitle;
  const data: AiChartDataItem[] = [];
  for (let i = 0; i < lines.length; i++) {
    const heading = lines[i].match(/^title\s+(.+)$/i);
    if (heading && !title) {
      [, title] = heading;
    } else {
      const row = lines[i].match(/^("(?:\\.|[^"\\])*")\s*:\s*(.+)$/);
      if (!row || data.length >= MAX_ITEMS) return;
      const name = parseLabel(row[1]);
      const value = parseValue(row[2]);
      if (!name || data.some((item) => item.name === name) || value === undefined || value < 0) return;
      data.push({ name, value });
    }
  }
  const label = title ? parseLabel(title) : '';
  if (label === undefined || !data.some((item) => item.value > 0)) return;
  return { kind: 'pie', title: label, data };
}

// 只识别完整的受限 Mermaid 图表语法；两端均不得跳过无效数据后继续成图。
export function parseAiChart(source: string, defaultIndicatorName = ''): ParsedAiChart | undefined {
  if (source.length > 32768) return;
  const [header, ...lines] = source
    .split(/\r\n?|\n/)
    .map((line) => line.trim())
    .filter((line) => line && !/^%%(?!\{)/.test(line));
  if (!header || lines.length > MAX_ITEMS + 3) return;
  if (/^xychart-beta(?:\s+vertical)?$/i.test(header)) return parseXy(lines, defaultIndicatorName);
  const pie = header.match(/^pie(?:\s+showData)?(?:\s+title\s+(.+))?$/i);
  if (pie) return parsePie(lines, pie[1]);
}
