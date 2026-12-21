import CrmMentionList from '@/components/business/crm-mention-list/index.vue';
import type { MentionUser } from '@/components/business/crm-mention-list/types';
import useMentionUsers from '@/components/business/crm-mention-list/useMentionUsers';

import type { Attributes } from '@tiptap/core';
import Mention from '@tiptap/extension-mention';
import { findSuggestionMatch, type SuggestionProps } from '@tiptap/suggestion';
import { VueRenderer } from '@tiptap/vue-3';

// 允许紧跟中文输入 @，英文单词或邮箱用户名后需要先分隔。
export function needsMentionSpace(text?: string) {
  return /[\w.+-]$/.test(text ?? '');
}

function getSelectionProps({ query, command }: SuggestionProps) {
  return {
    query,
    onSelect: (user: MentionUser) => command({ id: user.id, label: user.name }),
  };
}

export default Mention.extend({
  addAttributes() {
    // 仅支持 @，不保存多触发符扩展的 mentionSuggestionChar 属性。
    const { id, label }: Attributes = this.parent?.() ?? {};
    return { id, label };
  },
  parseHTML() {
    return [{ tag: 'span.crm-rich-text-mention[data-id][data-label]' }];
  },
}).configure({
  HTMLAttributes: { class: 'crm-rich-text-mention' },
  deleteTriggerWithBackspace: true,
  suggestion: {
    allowedPrefixes: null,
    findSuggestionMatch(config) {
      const match = findSuggestionMatch(config);
      if (!match) return null;
      const before = config.$position.doc.resolve(match.range.from).nodeBefore;
      return needsMentionSpace(before?.text) ? null : match;
    },
    // 工具栏插入 @ 时编辑器可能还未获得焦点，外部 setContent 回填则不应打开面板。
    shouldShow: ({ editor, transaction }) =>
      !transaction.getMeta('preventUpdate') && (editor.isFocused || transaction.docChanged),
    render() {
      const loadUsers = useMentionUsers();
      let includeDisabled = false;
      let list: VueRenderer | undefined;
      let unmount: (() => void) | undefined;
      return {
        onStart(props) {
          list = new VueRenderer(CrmMentionList, {
            editor: props.editor,
            props: {
              ...getSelectionProps(props),
              loadUsers,
              includeDisabled,
              'onUpdate:includeDisabled': (value: boolean) => {
                includeDisabled = value;
                list?.updateProps({ includeDisabled });
              },
            },
          });
          if (list.element instanceof HTMLElement) {
            list.element.style.zIndex = '9999';
            unmount = props.mount(list.element, { autoUpdate: { animationFrame: true } });
          }
        },
        onBeforeUpdate(props) {
          list?.updateProps(getSelectionProps(props));
        },
        onKeyDown({ event, view }) {
          if (event.isComposing || view.composing) return false;
          if (event.key === 'Escape') event.stopPropagation();
          return list?.ref?.onKeyDown(event) ?? false;
        },
        onExit() {
          unmount?.();
          list?.destroy();
          list = undefined;
          unmount = undefined;
        },
      };
    },
  },
});
