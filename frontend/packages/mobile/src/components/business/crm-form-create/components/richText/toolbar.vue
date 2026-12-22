<template>
  <div class="rich-toolbar" @mousedown.prevent>
    <div class="toolbar-row" role="toolbar" :aria-label="label('toolbar')">
      <button type="button" :aria-label="label('text')" :aria-pressed="panel === 'text'" @click="toggle('text')"
        >A</button
      >
      <button
        type="button"
        :aria-label="label('paragraph')"
        :aria-pressed="panel === 'paragraph'"
        @click="toggle('paragraph')"
      >
        <CrmIcon name="iconicon_align_text_left" width="24px" height="24px" color="currentColor" />
      </button>
      <button type="button" :aria-label="label('image')" :disabled="!canUpload" @click="emit('image')">
        <CrmIcon name="iconicon_add_pic" width="23px" height="23px" color="currentColor" />
      </button>
      <button
        v-for="action in historyActions"
        :key="action.id"
        type="button"
        :aria-label="label(action.id)"
        :disabled="!editor.can()[action.id]()"
        @click="editor.commands[action.id]()"
      >
        <CrmIcon :name="action.icon" width="23px" height="23px" color="currentColor" />
      </button>
      <button type="button" class="collapse-button" :aria-label="label('collapse')" @click="emit('collapse')">
        <CrmIcon name="iconicon_check" width="24px" height="24px" color="currentColor" />
      </button>
    </div>

    <div v-if="panel === 'text'" class="panel">
      <div class="row">
        <button type="button" :aria-pressed="editor.isActive('paragraph')" @click="editor.commands.setParagraph()">{{
          label('body')
        }}</button>
        <button
          v-for="level in levels"
          :key="level"
          type="button"
          :aria-pressed="editor.isActive('heading', { level })"
          @click="editor.commands.setHeading({ level })"
          >{{ t('formCreate.richText.heading', { level }) }}</button
        >
      </div>
      <div class="row">
        <button
          v-for="mark in marks"
          :key="mark.id"
          type="button"
          :aria-label="label(mark.id)"
          :aria-pressed="editor.isActive(mark.id)"
          @click="editor.commands.toggleMark(mark.id)"
        >
          <CrmIcon v-if="mark.icon" :name="mark.icon" width="21px" height="21px" color="currentColor" />
          <svg v-else class="mark-symbol" viewBox="0 0 24 24" width="21" height="21" aria-hidden="true">
            <path
              d="M18 6.5C17.5 3.8 15.3 2 12 2C8.4 2 6 4 6 7C6 14 18 10 18 17C18 20 15.6 22 12 22C8.7 22 6.5 20.2 6 17.5M3 12H21"
            />
          </svg>
        </button>
        <button type="button" :aria-label="label('clear')" @click="clearFormatting">
          <svg class="mark-symbol" viewBox="0 0 24 24" width="21" height="21" aria-hidden="true">
            <path d="M2 2.5H17M9.5 2.5V21.5M15 15L21.5 21.5M21.5 15L15 21.5" />
          </svg>
        </button>
      </div>
      <div v-for="kind in colorKinds" :key="kind">
        <div class="caption">{{ label(kind) }}</div>
        <div class="row palette">
          <button
            v-for="color in colors[kind]"
            :key="color"
            type="button"
            :aria-label="color || label('reset')"
            :aria-pressed="activeColor(kind) === color.toLowerCase()"
            @click="applyColor(kind, color)"
          >
            <span v-if="color" :style="{ backgroundColor: color }"></span>
            <van-icon v-else name="clear" size="21" />
          </button>
        </div>
      </div>
    </div>
    <div v-else-if="panel === 'paragraph'" class="panel">
      <div v-for="section in paragraphSections" :key="section.id">
        <div class="caption">{{ label(section.id) }}</div>
        <div class="row">
          <button
            v-for="action in section.actions"
            :key="action.id"
            type="button"
            :disabled="action.disabled"
            :aria-pressed="action.active"
            @click="action.run()"
          >
            <CrmIcon v-if="action.icon" :name="action.icon" width="21px" height="21px" color="currentColor" />
            <span v-else-if="action.symbol" class="font-sans text-[21px] font-light leading-none" aria-hidden="true">
              {{ action.symbol }}
            </span>
            <span v-else class="justify-icon" aria-hidden="true"></span>
            <span>{{ label(action.id) }}</span>
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { changeIndent } from '@lib/shared/hooks/useRichTextContent';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';

  import type { Editor } from '@tiptap/core';

  type Panel = 'text' | 'paragraph';
  const props = defineProps<{ editor: Editor; canUpload: boolean }>();
  const emit = defineEmits(['image', 'collapse']);

  const { t } = useI18n();

  const panel = defineModel<Panel | undefined>('panel');
  const label = (id: string) => t(`formCreate.richText.${id}`);
  const historyActions = [
    { id: 'undo', icon: 'iconicon_rollback' },
    { id: 'redo', icon: 'iconicon_rollfront' },
  ] as const;
  const levels = [1, 2, 3] as const;
  const marks = [
    { id: 'bold', icon: 'iconicon_text_bold' },
    { id: 'italic', icon: 'iconicon_text_italic' },
    { id: 'underline', icon: 'iconicon_text_underline' },
    { id: 'strike' },
  ];

  function toggle(next: Panel) {
    if (panel.value === next) {
      panel.value = undefined;
      props.editor.commands.focus();
    } else {
      // 收起软键盘后仍使用编辑器保存的选区应用格式，切换面板期间保持失焦。
      props.editor.view.dom.blur();
      panel.value = next;
    }
  }

  function clearFormatting() {
    props.editor
      .chain()
      .unsetBold()
      .unsetItalic()
      .unsetUnderline()
      .unsetStrike()
      .unsetHighlight()
      .unsetMark('textStyle')
      .run();
  }

  const colorKinds = ['textColor', 'highlight'] as const;
  type ColorKind = (typeof colorKinds)[number];
  const theme = getComputedStyle(document.documentElement);
  const palette = (tokens: string[]) => ['', ...tokens.map((token) => theme.getPropertyValue(`--${token}`).trim())];
  const colors = {
    textColor: palette([
      'text-n0',
      'text-n3',
      'error-red',
      'warning-yellow',
      'success-green',
      'primary-8',
      'info-blue',
    ]),
    highlight: palette(['text-n8', 'error-4', 'warning-4', 'success-4', 'primary-4', 'info-4', 'info-2']),
  };

  function activeColor(kind: ColorKind) {
    const mark = kind === 'highlight' ? 'highlight' : 'textStyle';
    const { selection, storedMarks } = props.editor.state;
    // 光标处清除颜色后，空的 storedMarks 也有效，不能回退到相邻文字的颜色。
    const attrs =
      selection.empty && storedMarks
        ? storedMarks.find((item) => item.type.name === mark)?.attrs
        : props.editor.getAttributes(mark);
    return attrs?.color?.toLowerCase() || '';
  }

  function applyColor(kind: ColorKind, color: string) {
    const { commands } = props.editor;
    if (kind === 'highlight') {
      if (color) commands.setHighlight({ color });
      else commands.unsetHighlight();
    } else if (color) commands.setColor(color);
    else commands.unsetColor();
  }

  interface Action {
    id: string;
    icon?: string;
    symbol?: string;
    disabled?: boolean;
    active?: boolean;
    run: () => void;
  }
  const paragraphSections = computed<{ id: string; actions: Action[] }[]>(() => {
    const { editor } = props;
    const alignment =
      editor.getAttributes('heading').textAlign ?? editor.getAttributes('paragraph').textAlign ?? 'left';
    return [
      {
        id: 'list',
        actions: [
          {
            id: 'bulletList',
            icon: 'iconicon_bulletpoint',
            active: editor.isActive('bulletList'),
            run: () => editor.commands.toggleBulletList(),
          },
          {
            id: 'orderedList',
            symbol: '1≡',
            active: editor.isActive('orderedList'),
            run: () => editor.commands.toggleOrderedList(),
          },
          {
            id: 'taskList',
            icon: 'iconicon_check_rectangle',
            active: editor.isActive('taskList'),
            run: () => editor.commands.toggleTaskList(),
          },
        ],
      },
      {
        id: 'align',
        actions: ['left', 'center', 'right', 'justify'].map((id) => ({
          id,
          icon: id === 'justify' ? undefined : `iconicon_align_text_${id}`,
          active: alignment === id,
          run: () => editor.commands.setTextAlign(id),
        })),
      },
      {
        id: 'indentation',
        actions: [-1, 1].map((delta) => ({
          id: delta === 1 ? 'indent' : 'outdent',
          icon: delta === 1 ? 'iconicon_arrow_right' : 'iconicon_arrow_left',
          disabled: !changeIndent(editor, editor.can().chain(), delta).run(),
          run: () => changeIndent(editor, editor.chain(), delta).run(),
        })),
      },
    ];
  });
</script>

<style scoped lang="less">
  .rich-toolbar {
    border-top: 1px solid var(--text-n8);
    color: var(--text-n2);
    flex: none;
    button :deep(.c-icon) {
      color: inherit;
    }
    button {
      display: flex;
      flex: 1;
      flex-direction: column;
      justify-content: center;
      align-items: center;
      min-width: 0;
      min-height: 38px;
      border-radius: var(--border-radius-small);
      color: inherit;
      background: transparent;
      gap: 3px;
      &[aria-pressed='true'] {
        color: var(--primary-8);
        background: var(--primary-6);
      }
      &:disabled {
        color: var(--text-n6);
      }
    }
  }
  .toolbar-row {
    display: flex;
    align-items: center;
    padding: 0 8px;
    height: 48px;
    font-size: 22px;
    .collapse-button {
      border-left: 1px solid var(--text-n8);
      border-radius: 0;
    }
  }
  .panel {
    display: flex;
    overflow-y: auto;
    flex-direction: column;
    padding: 8px 16px 12px;
    height: min(284px, 44dvh);
    font-size: 13px;
    border-top: 1px solid var(--text-n8);
    gap: 6px;
  }
  .row {
    display: flex;
    gap: 4px;
    button {
      padding: 6px 0;
      color: var(--text-n1);
      background: var(--text-n9);
    }
  }
  .mark-symbol {
    fill: none;
    stroke: currentcolor;
    stroke-width: 1.5;
    stroke-linecap: round;
  }
  .caption {
    margin: 4px 0;
    font-size: 12px;
    color: var(--text-n3);
  }
  .palette button {
    background: transparent;
    span {
      width: 23px;
      height: 23px;
      border: 1px solid var(--text-n7);
      border-radius: 50%;
    }
    &[aria-pressed='true'] {
      outline: 1px solid var(--primary-8);
    }
  }
  .justify-icon {
    margin: 4px 0;
    width: 17px;
    height: 13px;
    border-block: 1.5px solid currentcolor;
    &::after {
      display: block;
      margin-top: 4px;
      border-top: 1.5px solid currentcolor;
      content: '';
    }
  }
</style>
