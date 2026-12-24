<template>
  <div class="crm-rich-text" @copy="copySelection">
    <slot><RichTextContent /></slot>
  </div>
</template>

<script setup lang="ts">
  import { readRichText } from '@lib/shared/method/richText';
  import type { RichTextMark, RichTextNode } from '@lib/shared/models/richText';

  import RichTextImage from './richTextImage.vue';

  import type { VNodeChild } from 'vue';

  const props = defineProps<{ value?: unknown; approvalTaskId?: string }>();
  const doc = computed(() => readRichText(props.value));

  function copySelection(event: ClipboardEvent) {
    // 编辑器插槽由 Tiptap 自行复制，跨字段选区保留浏览器的默认行为。
    if (!doc.value || event.defaultPrevented || !event.clipboardData) return;
    const root = event.currentTarget as HTMLElement;
    const selection = window.getSelection();
    if (!selection || selection.isCollapsed || selection.rangeCount !== 1) return;
    const range = selection.getRangeAt(0);
    const ancestor = range.commonAncestorContainer;
    if (!root.contains(ancestor)) return;

    // cloneContents 不包含公共祖先，补回选区外层的文字标记、段落和列表。
    const fragment = range.cloneContents();
    let parent = ancestor instanceof Element ? ancestor : ancestor.parentElement;
    while (parent && parent !== root) {
      const wrapper = parent.cloneNode(false);
      wrapper.appendChild(fragment);
      fragment.appendChild(wrapper);
      parent = parent.parentElement;
    }
    const content = document.createElement('div');
    content.appendChild(fragment);
    // 仅保留编辑器识别的图片路径和宽度，不复制临时 blob 地址、加载状态或重试按钮。
    content.querySelectorAll('span[data-rich-text-image-src]').forEach((image) => image.replaceChildren());
    const first = content.firstElementChild;
    if (!first) return;
    // 普通单段可在光标处行内粘贴，带布局的段落和列表按完整块粘贴。
    const inline =
      content.childElementCount === 1 &&
      first instanceof HTMLParagraphElement &&
      !first.dataset.indent &&
      !first.style.textAlign &&
      !first.style.lineHeight;
    first.setAttribute('data-pm-slice', inline ? '1 1 []' : '0 0 []');
    event.clipboardData.setData('text/plain', selection.toString());
    event.clipboardData.setData('text/html', content.innerHTML);
    event.preventDefault();
  }

  function applyMark(content: VNodeChild, mark: RichTextMark): VNodeChild {
    switch (mark?.type) {
      case 'bold':
        return h('strong', [content]);
      case 'italic':
        return h('em', [content]);
      case 'underline':
        return h('u', [content]);
      case 'strike':
        return h('s', [content]);
      case 'link': {
        const href = mark.attrs?.href;
        return typeof href === 'string' && /^https?:\/\//i.test(href)
          ? h('a', { href, target: '_blank', rel: 'noopener noreferrer' }, [content])
          : content;
      }
      case 'highlight':
        return h('mark', { style: { backgroundColor: mark.attrs?.color } }, [content]);
      case 'textStyle': {
        const { color, fontSize, fontFamily } = mark.attrs ?? {};
        return h('span', { style: { color, fontSize, fontFamily } }, [content]);
      }
      default:
        return content;
    }
  }

  function renderNode(node: RichTextNode): VNodeChild {
    if (!node || typeof node !== 'object') return null;
    const children = 'content' in node && Array.isArray(node.content) ? node.content.map(renderNode) : [];
    switch (node.type) {
      case 'text':
        return (Array.isArray(node.marks) ? node.marks : []).reduce<VNodeChild>(applyMark, String(node.text ?? ''));
      case 'paragraph':
      case 'heading': {
        const { textAlign, indent, lineHeight } = node.attrs ?? {};
        const level = node.type === 'heading' ? Number(node.attrs?.level) : 0;
        const tag = level >= 1 && level <= 6 && Number.isInteger(level) ? `h${level}` : 'p';
        return h(
          tag,
          {
            'data-indent': indent || undefined,
            'style': {
              textAlign,
              lineHeight,
              marginInlineStart: `${Math.min(8, Math.max(0, Number(indent) || 0)) * 2}em`,
            },
          },
          children.length ? children : [h('br')]
        );
      }
      case 'hardBreak':
        return h('br');
      case 'horizontalRule':
        return h('hr');
      case 'bulletList':
        return h('ul', children);
      case 'orderedList':
        return h('ol', { start: node.attrs?.start }, children);
      case 'listItem':
        return h('li', children);
      case 'taskList':
        return h('ul', { 'data-type': 'taskList' }, children);
      case 'taskItem':
        return h('li', { 'data-type': 'taskItem', 'data-checked': node.attrs?.checked === true }, [
          h('input', { type: 'checkbox', disabled: true, checked: node.attrs?.checked === true }),
          h('div', children),
        ]);
      case 'image': {
        const { src, width, alt } = node.attrs ?? {};
        if (!src) return null;
        return h('span', { 'data-rich-text-image-src': src, width }, [
          h(RichTextImage, { src, width, alt, approvalTaskId: props.approvalTaskId }),
        ]);
      }
      default:
        return children;
    }
  }

  const RichTextContent = () => (doc.value?.content.length ? doc.value.content.map(renderNode) : '-');
</script>

<style scoped lang="less">
  .crm-rich-text {
    width: 100%;
    min-width: 0;
    text-align: start;
    white-space: pre-wrap;
    overflow-wrap: anywhere;
    :deep(ul),
    :deep(ol) {
      padding-inline-start: 1.5em;
    }
    :deep(ul) {
      list-style: disc;
    }
    :deep(ol) {
      list-style: decimal;
    }
    :deep(ul[data-type='taskList']) {
      padding-inline-start: 0;
      list-style: none;
    }
    :deep(ul[data-type='taskList'] > li) {
      display: flex;
      align-items: baseline;
      gap: 8px;
    }
    :deep(ul[data-type='taskList'] > li > div) {
      flex: 1;
      min-width: 0;
    }
    :deep(h1),
    :deep(h2),
    :deep(h3),
    :deep(h4),
    :deep(h5),
    :deep(h6) {
      margin-block: 0.5em 0.25em;
      font-weight: 600;
      line-height: 1.35;
    }
    :deep(h1) {
      font-size: 1.75em;
    }
    :deep(h2) {
      font-size: 1.5em;
    }
    :deep(h3) {
      font-size: 1.25em;
    }
    :deep(h4) {
      font-size: 1.125em;
    }
    :deep(h6) {
      font-size: 0.875em;
    }
    :deep(hr) {
      margin-block: 12px;
      border-top: 1px solid var(--text-n7);
    }
    :deep(a) {
      text-decoration: underline;
      color: var(--primary-8);
    }
    :deep(.image-preview) {
      padding: 4px 0;
      max-width: 100%;
      vertical-align: bottom;
    }
    :deep(img) {
      display: block;
      max-width: 100%;
      height: auto;
    }
  }
</style>
