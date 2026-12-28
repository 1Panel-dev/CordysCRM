<template>
  <div class="log-answer" v-html="html" />
</template>

<script setup lang="ts">
  import DOMPurify from 'dompurify';
  import MarkdownIt from 'markdown-it';

  const props = defineProps<{ text: string }>();

  // 日志只保留排版和链接文字，不加载外部资源，也不触发对话操作。
  const markdown = new MarkdownIt({ html: false, breaks: true }).disable('image');
  const html = computed(() =>
    DOMPurify.sanitize(markdown.render(props.text), {
      ALLOWED_TAGS:
        'p br strong em s h1 h2 h3 h4 h5 h6 ol ul li blockquote hr pre code table thead tbody tr th td'.split(' '),
      ALLOWED_ATTR: ['start'],
    })
  );
</script>

<style scoped lang="less">
  .log-answer {
    display: flex;
    flex-direction: column;
    gap: 12px;
    min-width: 0;
    :deep(:is(p, li)) {
      text-wrap: pretty;
    }
    :deep(:is(h1, h2, h3, h4, h5, h6, strong)) {
      font-weight: 500;
    }
    :deep(:is(h1, h2, h3)) {
      font-size: 15px;
    }
    :deep(ul) {
      padding-left: 1.5em;
      list-style: disc;
    }
    :deep(ol) {
      padding-left: 1.8em;
      list-style: decimal;
    }
    :deep(li + li) {
      margin-top: 6px;
    }
    :deep(li::marker) {
      color: var(--primary-0);
    }
    :deep(blockquote) {
      padding-left: 12px;
      border-left: 3px solid var(--primary-4);
      color: var(--text-n2);
    }
    :deep(:is(pre, code)) {
      font: inherit;
      white-space: pre-wrap;
    }
    :deep(code) {
      padding: 2px 4px;
      border-radius: var(--border-radius-small);
      background: var(--text-n9);
    }
    :deep(pre) {
      overflow-x: auto;
      padding: 10px 12px;
      border-radius: var(--border-radius-medium);
      background: var(--text-n9);
    }
    :deep(pre code) {
      padding: 0;
    }
    :deep(table) {
      display: block;
      overflow-x: auto;
      border-collapse: collapse;
    }
    :deep(th),
    :deep(td) {
      padding: 6px 10px;
      min-width: 6em;
      border: 1px solid var(--text-n8);
      text-align: left;
    }
    :deep(th) {
      font-weight: 500;
      background: var(--text-n9);
    }
  }
</style>
