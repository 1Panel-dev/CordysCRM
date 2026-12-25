import { parseAiChart, type ParsedAiChart } from './chart';
import MarkdownIt from 'markdown-it';

export interface AnswerChart {
  title: string;
  kind: 'line' | 'bar' | 'pie';
  rows: { name: string; value: number }[];
}

type AnswerPart =
  | { type: 'markdown'; text: string }
  | { type: 'draft' | 'scenario'; text: string; closed: boolean }
  | { type: 'chart'; text: string; chart?: AnswerChart };

// 同一份数据供图形、精确数值和复制使用，不从正文或普通明细表猜测图意。
function answerChart(parsed: ParsedAiChart): AnswerChart {
  if (parsed.kind === 'pie') return { kind: 'pie', title: parsed.title, rows: parsed.data };
  const { title, indicatorName, series, xData } = parsed;
  // 纵轴既可能写“回款金额（万元）”，也可能只写“万元”。图表和复制文本都要保留单位。
  const indicator = indicatorName.match(/[（(]([^()（）]+)[）)]$/)?.[1] ?? indicatorName;
  return {
    kind: series[0].type,
    title: indicator && title && !title.includes(indicator) ? `${title}（${indicator}）` : title || indicatorName,
    rows: xData.map((name, i) => ({ name, value: series[0].data[i] })),
  };
}

// 只识别顶层独立块，跳过引用、列表和其他代码块里的示例。
const parser = new MarkdownIt('zero').enable(['fence', 'blockquote', 'list', 'code']);

export default function splitAnswerParts(content: string): AnswerPart[] {
  if (!/crm-(?:draft|scenario)|mermaid/i.test(content)) return [{ type: 'markdown', text: content }];

  const lines = content.split(/\r\n?|\n/);
  const parts: AnswerPart[] = [];
  let cursor = 0;
  parser.parse(content, {}).forEach((token) => {
    if (token.type !== 'fence' || token.level || !token.map) return;
    const language = token.info.trim().toLowerCase();
    const chart = language === 'mermaid' && /^\s*(?:xychart-beta|pie)\b/i.test(token.content);
    if (!chart && language !== 'crm-draft' && language !== 'crm-scenario') return;
    const [start, end] = token.map;

    // Markdown 会自动闭合未完成的围栏。只有原文真的给出了结束行，才能启用交互。
    const closing = lines[end - 1].match(/^ {0,3}(`{3,}|~{3,})[ \t]*$/)?.[1];
    const closed = Boolean(closing?.startsWith(token.markup));
    const text = token.content.replace(/\n$/, '');
    // 多序列图保留原有 ECharts 渲染路径，不能只展示第一组数据。
    const parsed = chart && closed ? parseAiChart(text) : undefined;
    if (parsed?.kind === 'xy' && parsed.series.length > 1) return;
    if (start > cursor) parts.push({ type: 'markdown', text: lines.slice(cursor, start).join('\n') });
    if (chart) {
      parts.push({ type: 'chart', text, chart: parsed && answerChart(parsed) });
    } else {
      parts.push({ type: language === 'crm-draft' ? 'draft' : 'scenario', text, closed });
    }
    cursor = end;
  });
  if (cursor < lines.length) parts.push({ type: 'markdown', text: lines.slice(cursor).join('\n') });
  return parts;
}
