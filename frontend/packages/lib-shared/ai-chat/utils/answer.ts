import Token from 'markdown-it/lib/token.mjs';

// 只标记明确写出的状态，不从金额、日期或动作描述推断业务结果。
function statusClass(value: string) {
  if (/^(?:已逾期|逾期|未完成（已逾期\s*\d+\s*天）|失败|已驳回|overdue|failed)$/i.test(value)) return 'ai-state-danger';
  if (/^(?:待确认|待审批|未完成|部分完成|待核实|已提交待确认|pending)$/i.test(value)) return 'ai-state-pending';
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

const statusHeader = /(?:状态|进度|\bstatus)$/i;
const metricHeader =
  /(?:金额|总额|余额|应收款|回款额|数量|笔数|个数|客户数|商机数|次数|合同数|\bamount|\bcount)\s*(?:[（(](元|万元|亿元|笔|个|条|万|亿|CNY|USD)[）)])?$/i;
const numericValue = /^((?:\d{1,3}(?:,\d{3})+|\d+)(?:\.\d+)?)(?:\s*(元|万元|亿元|笔|个|条|万|亿|CNY|USD))?$/i;

interface Cell {
  open: Token;
  inline: Token;
  value: string;
}

function decorateColumn(header: Cell, cells: Cell[], hint: string) {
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

  // 仅对同列、同单位、全部为明确非负数的指标作相对比较。保留原文、单位和原有列对齐。
  const metric = header.value.match(metricHeader);
  if (!metric) return;
  header.open.attrJoin('class', 'ai-amount');
  cells.forEach(({ open }) => open.attrJoin('class', 'ai-amount'));
  if (!hint || cells.length < 2 || cells.length > 50) return;
  const amounts = cells.map(({ value }) => value.match(numericValue));
  const unit = amounts[0]?.[2];
  if ((metric[1] && unit && metric[1] !== unit) || amounts.some((amount) => !amount || amount[2] !== unit)) return;
  const values = amounts.map((amount) => Number(amount![1].replaceAll(',', '')));
  const max = Math.max(...values);
  if (max > Number.MAX_SAFE_INTEGER || max === Math.min(...values)) return;
  header.open.attrSet('title', hint);
  cells.forEach(({ open }, index) => {
    open.attrJoin('class', 'ai-compare');
    open.attrSet('style', `${open.attrGet('style') || ''};--ai-bar: ${((values[index] / max) * 100).toFixed(2)}%`);
  });
}

function decorateTable(table: Token, body: Token[], hint: string) {
  const headers: Cell[] = [];
  const columns: Cell[][] = [];
  let column = 0;
  body.forEach((open, i) => {
    if (open.type === 'tr_open') column = 0;
    if (open.type !== 'th_open' && open.type !== 'td_open') return;
    const inline = body[i + 1];
    const cell = { open, inline, value: plainText(inline) };
    if (open.type === 'th_open') {
      headers.push(cell);
      columns.push([]);
    } else {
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
  const mixedUnits = headers.some(
    ({ value }, i) =>
      /币种|货币|单位|\b(?:currency|units?)\b/i.test(value) &&
      columns[i].some((cell) => !cell.value || cell.value !== columns[i][0].value)
  );
  columns.forEach((cells, i) => {
    decorateColumn(headers[i], cells, mixedUnits ? '' : hint);
    if (compact) {
      cells[0].open.attrSet('data-label', headers[i].value);
      cells[0].inline.children = span('ai-snapshot-value', cells[0].inline.children ?? []);
    }
  });
}

const notice = /^(?:需要?(?:核实|确认|注意|留意)|待核实|风险提示|注意事项|注意|待确认|警告|warning|caution)\s*[:：]/i;

// 只将整组紧凑的“字段：值”列表排成摘要。嵌套列表、富文本和长叙述保留 Markdown。
function decorateFields(list: Token, items: Token[]) {
  const fields = items.filter((token) => token.type === 'inline');
  if (fields.length < 2 || fields.length > 8 || items.length !== fields.length * 5) return;
  const pairs = fields
    .map(plainText)
    .map((line) => line.match(/^([\p{L}][\p{L}\d ()（）/_-]{0,15})([：:]\s*)(.{1,32})$/u));
  if (pairs.some((match) => !match || notice.test(match[0]))) return;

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

export default function decorateAnswer(tokens: Token[], comparisonScale: string) {
  let start = 0;
  tokens.forEach((token, i) => {
    if (token.level !== 0) return;
    if (token.type === 'table_open' || token.type === 'bullet_list_open') start = i;
    if (token.type === 'table_close') decorateTable(tokens[start], tokens.slice(start + 1, i), comparisonScale);
    if (token.type === 'bullet_list_close') decorateFields(tokens[start], tokens.slice(start + 1, i));
    if (token.type === 'paragraph_open') {
      const inline = tokens[i + 1];
      if (
        i === 0 &&
        ['heading_open', 'table_open', 'bullet_list_open', 'ordered_list_open'].includes(tokens[3]?.type)
      ) {
        token.attrJoin('class', 'ai-lead');
      }
      decorateRelation(inline);
    }
  });

  tokens.forEach((token, i) => {
    if (token.type !== 'paragraph_open' || token.level > 2) return;
    const block = tokens[i - 1]?.type === 'list_item_open' ? tokens[i - 1] : token;
    if (notice.test(plainText(tokens[i + 1]))) block.attrJoin('class', 'ai-notice');
  });
}
