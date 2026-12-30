import Token from 'markdown-it/lib/token.mjs';

export interface SourceLabel {
  citation: string;
  record: string;
}

// 只标记明确写出的状态，不从金额、日期或动作描述推断业务结果。
function statusClass(value: string) {
  if (/^(?:已逾期|逾期|未完成（已逾期\s*\d+\s*天）|失败|已驳回|overdue|failed)$/i.test(value)) return 'ai-state-danger';
  if (/^(?:待确认|待提审|待审批|审批中|未完成|部分完成|待核实|已提交待确认|pending)$/i.test(value))
    return 'ai-state-pending';
  if (/^(?:已完成|已回款|已签约|已通过|已成交|completed|paid)$/i.test(value)) return 'ai-state-done';
  return '';
}

function text(content: string) {
  const token = new Token('text', '', 0);
  token.content = content;
  return token;
}

function span(className: string, children: Token[]) {
  const open = new Token('span_open', 'span', 1);
  open.attrSet('class', className);
  return [open, ...children, new Token('span_close', 'span', -1)];
}

function plainText(token: Token) {
  const children = token.children ?? [];
  if (children.some((part) => !['text', 'strong_open', 'strong_close'].includes(part.type))) return '';
  return children
    .map((part) => part.content)
    .join('')
    .trim();
}

const statusHeader = /(?:状态|进度|处理结果|审批结果|\bstatus)$/i;
const metricHeader =
  /(?:金额|总额|余额|应收款|回款额|数量|笔数|个数|客户数|商机数|次数|合同数|占比|百分比|比例|比率|转化率|\b(?:amount|count|share|percentage|ratio))\s*(?:[（(](?:元|万元|亿元|笔|个|条|万|亿|CNY|USD|%)[）)])?$/i;
const totalLabel = /^(?:总计|合计|小计|总数|(?:grand )?total|subtotal)$/i;
const numericValue = /^[+-]?(?:\d+|\d{1,3}(?:,\d{3})+)(?:\.\d+)?[%％]?$/u;

interface Cell {
  open: Token;
  inline: Token;
  value: string;
}

function decorateColumn(header: Cell, cells: Cell[], index: number) {
  if (statusHeader.test(header.value)) {
    cells.forEach(({ inline, value }) => {
      const tone = statusClass(value);
      if (tone && inline.children) {
        inline.children = span(`ai-state ${tone}`, inline.children);
      } else if (inline.children?.length === 1 && inline.children[0].type === 'text') {
        // 状态后的补充说明原样保留，不把整段话标成某种状态。
        const [prefix] = value.split(/[，,；;]/, 1);
        const prefixTone = statusClass(prefix);
        if (prefixTone)
          inline.children = [...span(`ai-state ${prefixTone}`, [text(prefix)]), text(value.slice(prefix.length))];
      }
    });
    return;
  }

  // “有最近跟进时间”等表头也可能整列都是统计值。首列保留行名，混有说明的列不推断。
  const numeric = index > 0 && cells.length > 1 && cells.every(({ value }) => numericValue.test(value));
  if (!metricHeader.test(header.value) && !numeric) return;
  header.open.attrJoin('class', 'ai-amount');
  cells.forEach(({ open }) => open.attrJoin('class', 'ai-amount'));
}

function sourceButton(index: string, label: SourceLabel, name?: string) {
  const button = new Token('button_open', 'button', 1);
  button.attrSet('type', 'button');
  button.attrSet('class', name ? 'ai-source-name' : 'ai-source');
  button.attrSet('data-ai-source', index);
  button.attrSet('aria-haspopup', 'dialog');
  button.attrSet('title', name ? label.record : label.citation);
  button.attrSet('aria-label', name ? `${name} · ${label.record}` : label.citation);
  return [button, ...(name ? [text(name)] : []), new Token('button_close', 'button', -1)];
}

function decorateTable(table: Token, body: Token[], labels?: SourceLabel[]) {
  const headers: Cell[] = [];
  const columns: Cell[][] = [];
  let column = 0;
  let row: Token;
  body.forEach((open, i) => {
    if (open.type === 'tr_open') {
      row = open;
      column = 0;
    }
    if (open.type !== 'th_open' && open.type !== 'td_open') return;
    const inline = body[i + 1];
    const cell = { open, inline, value: plainText(inline) };
    if (open.type === 'th_open') {
      headers.push(cell);
      columns.push([]);
    } else {
      if (column === 0 && totalLabel.test(cell.value)) row.attrJoin('class', 'ai-total');
      // 一个名称明确对应一条来源时，直接点击名称。多来源、链接或代码不合并，避免误指向。
      const header = headers[column]?.value ?? '';
      const match = /^([^〔〕]+)〔([1-9]\d*)〕$/.exec(cell.value);
      if (labels && match && !statusHeader.test(header) && !metricHeader.test(header)) {
        const name = match[1].trim();
        const label = labels[Number(match[2]) - 1];
        if (name && label) {
          cell.value = name;
          inline.children = sourceButton(match[2], label, name);
        }
      }
      columns[column]?.push(cell);
      column += 1;
    }
  });

  const compact =
    headers.length >= 2 &&
    headers.length <= 4 &&
    headers.every(({ value }) => value && value.length <= 18) &&
    columns.every((cells) => cells.length === 1 && cells[0].value && cells[0].value.length <= 26);
  if (compact) table.attrJoin('class', 'ai-snapshot');
  columns.forEach((cells, i) => {
    decorateColumn(headers[i], cells, i);
    if (compact) {
      cells[0].open.attrSet('data-label', headers[i].value);
      cells[0].inline.children = span('ai-snapshot-value', cells[0].inline.children ?? []);
    }
  });

  // 窄屏只让短数值等宽滚动。长金额优先按原始数字的宽度分配空间。
  if (!compact && headers.length >= 4 && headers.slice(1).every(({ open }) => open.attrGet('class') === 'ai-amount')) {
    const short = columns.slice(1).every((cells) => cells.every(({ value }) => value && value.length <= 8));
    table.attrJoin('class', short ? 'ai-metrics' : 'ai-wide-metrics');
  }
}

const notice = /^(?:需要?(?:核实|确认|注意|留意)|待核实|风险提示|注意事项|注意|待确认|警告|warning|caution)\s*[:：]/i;

// 常见的长回复只有“客户：…”一类的行首标签。只强调短标签，保留后面的链接、引用和用户原文。
function emphasizeLabel(inline: Token) {
  const first = inline.children?.[0];
  if (first?.type !== 'text') return;
  const label = first.content.match(/^[\p{L}][\p{L}\d ]{0,11}(?:（[^（）\n]{1,12}）)?(?:：|:\s)/u)?.[0];
  if (!label) return;
  first.content = first.content.slice(label.length);
  inline.children?.unshift(...span('ai-label', [text(label)]));
}

// 只将整组紧凑的“字段：值”列表排成摘要。嵌套列表、富文本和长叙述保留 Markdown。
function decorateFields(list: Token, items: Token[]) {
  const fields = items.filter((token) => token.type === 'inline');
  if (fields.length < 2 || fields.length > 8 || items.length !== fields.length * 5) return;
  const pairs = fields
    .map(plainText)
    .map((line) => line.match(/^([\p{L}][\p{L}\d ()（）/_-]{0,15})([：:]\s*)(.{1,32})$/u));
  if (pairs.some((match) => !match || notice.test(match[0]) || /[。！？；;!?]/.test(match[3]))) return;

  list.attrJoin('class', 'ai-fields');
  fields.forEach((field, i) => {
    const [, label, separator, value] = pairs[i]!;
    const tone = statusHeader.test(label) ? statusClass(value) : '';
    field.children = [
      ...span('ai-field-label', [text(label + separator)]),
      ...span(tone ? `ai-state ${tone}` : 'ai-field-value', [text(value)]),
    ];
  });
}

function decorateRelation(inline: Token) {
  if (inline.children?.length !== 1 || inline.children[0].type !== 'text') return;
  const { content } = inline.children[0];
  if (!/^(客户|商机|合同|联系人|线索)/.test(content) || !content.includes('→')) return;
  const [path] = content.split(/[。；\n]/, 1);
  if (path.length > 240) return;
  const steps = path.split(/(\s*→\s*)/);
  if (steps.length < 5 || steps.length > 11) return;
  if (steps.some((step) => !step.trim() || step.length > 32)) return;
  inline.children = [
    ...span(
      'ai-relation',
      steps.flatMap((step, i) => span(i % 2 ? 'ai-arrow' : 'ai-node', [text(step)]))
    ),
    text(content.slice(path.length)),
  ];
}

// 按钮只携带顺序号。编号由 CSS 显示，避免复制表格时把它混进业务数据。
function decorateSources(inline: Token, labels: SourceLabel[]) {
  let inLink = false;
  inline.children = (inline.children ?? []).flatMap((part) => {
    if (part.type === 'link_open') inLink = true;
    if (part.type === 'link_close') inLink = false;
    if (inLink || part.type !== 'text' || !part.content.includes('〔')) return [part];
    const pieces: Token[] = [];
    let start = 0;
    Array.from(part.content.matchAll(/〔([1-9]\d*)〕/g)).forEach((match) => {
      const label = labels[Number(match[1]) - 1];
      if (!label) return;
      pieces.push(text(part.content.slice(start, match.index)), ...sourceButton(match[1], label));
      start = match.index + match[0].length;
    });
    return [...pieces, text(part.content.slice(start))];
  });
}

export default function decorateAnswer(tokens: Token[], sourceLabels?: SourceLabel[]) {
  // 多组并列建议保持同一种列表布局，避免某一组因文字较短被单独排成字段卡片。
  const singleList = tokens.filter((token) => token.level === 0 && token.type === 'bullet_list_open').length === 1;
  let start = 0;
  tokens.forEach((token, i) => {
    if (token.level !== 0) return;
    if (token.type === 'table_open' || token.type === 'bullet_list_open') start = i;
    if (token.type === 'table_close') decorateTable(tokens[start], tokens.slice(start + 1, i), sourceLabels);
    if (singleList && token.type === 'bullet_list_close') decorateFields(tokens[start], tokens.slice(start + 1, i));
    if (token.type === 'paragraph_open') {
      const inline = tokens[i + 1];
      // 只突出有后文的简短首段，单句回答保持对话原貌。
      if (i === 0 && tokens.length > 3 && inline.content.length <= 150 && !inline.content.includes('\n')) {
        token.attrJoin('class', 'ai-lead');
      }
      decorateRelation(inline);
    }
  });

  tokens.forEach((token, i) => {
    if (token.type !== 'paragraph_open' || token.level > 2) return;
    const block = tokens[i - 1]?.type === 'list_item_open' ? tokens[i - 1] : token;
    if (notice.test(plainText(tokens[i + 1]))) block.attrJoin('class', 'ai-notice');
    if (token.level === 0 || block.type === 'list_item_open') emphasizeLabel(tokens[i + 1]);
  });

  if (sourceLabels?.length) {
    tokens.forEach((token) => {
      if (token.type === 'inline') decorateSources(token, sourceLabels);
    });
  }
}
