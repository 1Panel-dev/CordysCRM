import DOMPurify from 'dompurify';

/** 兼容旧版 Base64 概览。仅允许排版标签及工作台识别的操作，禁止外部资源和内联样式。 */
export default function sanitizeWorkbenchOverview(content: string): string {
  if (!content) return '';
  let html = content;
  try {
    const bytes = Uint8Array.from(atob(content), (char) => char.charCodeAt(0));
    html = new TextDecoder('utf-8', { fatal: true }).decode(bytes);
  } catch {
    // 新版接口直接返回 HTML，仍需执行同一套清洗。
  }
  return DOMPurify.sanitize(html, {
    ALLOWED_TAGS: [
      'div',
      'section',
      'article',
      'header',
      'h1',
      'h2',
      'h3',
      'h4',
      'p',
      'span',
      'strong',
      'b',
      'em',
      'small',
      'ul',
      'ol',
      'li',
      'dl',
      'dt',
      'dd',
      'table',
      'thead',
      'tbody',
      'tr',
      'th',
      'td',
      'br',
      'hr',
      'button',
    ],
    ALLOWED_ATTR: ['class', 'data-overview-action', 'data-overview-prompt'],
    ALLOW_DATA_ATTR: false,
  });
}
