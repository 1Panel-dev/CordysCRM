<template>
  <div class="crm-rich-text"><RichTextContent /></div>
</template>

<script setup lang="ts">
  import { readRichText } from '@lib/shared/method/richText';
  import type { RichTextMark, RichTextNode } from '@lib/shared/models/richText';

  import RichTextImage from './richTextImage.vue';

  import type { VNodeChild } from 'vue';

  const props = defineProps<{ value?: unknown; approvalTaskId?: string }>();
  const doc = computed(() => readRichText(props.value));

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
      case 'mention':
        return node.attrs?.label ? h('span', { class: 'crm-rich-text-mention' }, `@${node.attrs.label}`) : null;
      case 'paragraph':
      case 'heading': {
        const { textAlign, indent, lineHeight } = node.attrs ?? {};
        const level = node.type === 'heading' ? Number(node.attrs?.level) : 0;
        const tag = level >= 1 && level <= 6 && Number.isInteger(level) ? `h${level}` : 'p';
        return h(
          tag,
          {
            style: {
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
        return h('ul', { class: 'task-list' }, children);
      case 'taskItem':
        return h('li', [
          h('input', { type: 'checkbox', disabled: true, checked: node.attrs?.checked === true }),
          h('div', children),
        ]);
      case 'image': {
        const { src, width, alt } = node.attrs ?? {};
        return src ? h(RichTextImage, { src, width, alt, approvalTaskId: props.approvalTaskId }) : null;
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
    :deep(.crm-rich-text-mention) {
      display: inline;
      margin: 0 2px;
      padding: 0 4px;
      border-radius: 4px;
      color: var(--text-n1);
      background: var(--text-n8);
      box-decoration-break: clone;
      word-break: break-all;
    }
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
    :deep(.task-list) {
      padding-inline-start: 0;
      list-style: none;
    }
    :deep(.task-list > li) {
      display: flex;
      align-items: baseline;
      gap: 8px;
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
