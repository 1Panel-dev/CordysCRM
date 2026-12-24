<template>
  <DefineTools>
    <template v-for="group in buttonGroups" :key="group[0].id">
      <span
        v-for="(action, index) in group === formattingActions ? group.slice(quickActions.length) : group"
        :key="action.id"
        class="inline-flex"
        :class="{ 'crm-rich-text-group-end': group !== formattingActions && index === group.length - 1 }"
      >
        <RichTextToolbarButton
          :inline="inlineTools"
          :label="label(action.id)"
          :active="action.active?.()"
          :disabled="action.disabled?.()"
          :icon="action.icon"
          :symbol="action.symbol"
          :symbol-class="action.symbolClass"
          @click="run(action.command)"
        />
      </span>
      <template v-if="group === formattingActions">
        <ColorPalette
          :inline="inlineTools"
          :label="label('textColor')"
          :value="editor.getAttributes('textStyle').color"
          @change="setTextColor"
        />
        <span class="crm-rich-text-group-end inline-flex">
          <ColorPalette
            :inline="inlineTools"
            :label="label('highlight')"
            :value="editor.getAttributes('highlight').color"
            highlight
            @change="setHighlight"
          />
        </span>
      </template>
    </template>
    <n-tooltip v-for="menu in menus" :key="menu.id" :to="inlineTools ? false : undefined" :delay="350" placement="top">
      <template #trigger>
        <span class="inline-flex">
          <n-dropdown
            :to="inlineTools ? false : undefined"
            trigger="click"
            :options="menu.options"
            :value="menu.value"
            @select="menu.select"
          >
            <n-button quaternary size="small" :aria-label="label(menu.id)" aria-haspopup="menu" @mousedown.prevent>
              <span v-if="menu.caption">{{ menu.caption }}</span>
              <CrmIcon v-else type="iconicon_align_text_left" :size="16" />
              <CrmIcon type="iconicon_caret_down_small" :size="12" class="ml-[4px]" aria-hidden="true" />
            </n-button>
          </n-dropdown>
        </span>
      </template>
      {{ label(menu.id) }}
    </n-tooltip>
  </DefineTools>
  <div
    ref="toolbar"
    class="flex flex-wrap items-center gap-x-[2px] gap-y-[4px] border-b border-[var(--text-n7)]"
    :class="compact ? 'justify-between p-[4px]' : 'p-[8px]'"
    role="group"
    :aria-label="label('toolbar')"
  >
    <span class="inline-flex" :class="{ 'crm-rich-text-group-end': !compact }">
      <n-dropdown :to="expanded ? false : undefined" trigger="click" :options="insertOptions" @select="selectInsert">
        <n-button
          quaternary
          size="small"
          :class="{ 'w-[28px] !px-0': compact }"
          :aria-label="label('insert')"
          :title="compact ? label('insert') : undefined"
          aria-haspopup="menu"
          @mousedown.prevent
        >
          <CrmIcon type="iconicon_add_circle" :size="16" />
          <span v-if="!compact" class="ml-[6px]">{{ label('insert') }}</span>
        </n-button>
      </n-dropdown>
    </span>
    <template v-if="compact">
      <RichTextToolbarButton
        v-for="action in quickActions"
        :key="action.id"
        :label="label(action.id)"
        :active="action.active?.()"
        :icon="action.icon"
        :symbol="action.symbol"
        :symbol-class="action.symbolClass"
        @click="run(action.command)"
      />
      <n-popover trigger="click" placement="bottom-start">
        <template #trigger>
          <n-button
            quaternary
            size="small"
            class="w-[28px] !px-0"
            :aria-label="t('common.more')"
            :title="t('common.more')"
            aria-haspopup="dialog"
            @mousedown.prevent
          >
            <CrmIcon type="iconicon_more" :size="16" />
          </n-button>
        </template>
        <div class="flex w-[320px] max-w-[80vw] flex-wrap items-center gap-x-[2px] gap-y-[4px]">
          <Tools />
        </div>
      </n-popover>
    </template>
    <Tools v-else />
    <RichTextToolbarButton
      :inline="expanded"
      :label="label(expanded ? 'exitFullscreen' : 'fullscreen')"
      :icon="expanded ? 'iconicon_fullscreen_exit' : 'iconicon_fullsreen'"
      @click="emit('toggleExpand')"
    />
  </div>

  <BubbleMenu
    :editor="editor"
    :update-delay="0"
    :should-show="shouldShowContext"
    :options="contextOptions"
    class="crm-rich-text-context-menu"
  >
    <div class="flex flex-wrap items-center gap-[2px]" role="group" :aria-label="label('textActions')">
      <RichTextToolbarButton
        v-for="action in textActions"
        :key="action.id"
        :inline="expanded"
        :label="label(action.id)"
        :active="action.active?.()"
        :icon="action.icon"
        :symbol="action.symbol"
        :symbol-class="action.symbolClass"
        @click="run(action.command)"
      />
      <ColorPalette
        :label="label('textColor')"
        :value="editor.getAttributes('textStyle').color"
        inline
        @change="setTextColor"
      />
      <ColorPalette
        :label="label('highlight')"
        :value="editor.getAttributes('highlight').color"
        highlight
        inline
        @change="setHighlight"
      />
      <RichTextToolbarButton
        :inline="expanded"
        :label="label('link')"
        icon="iconicon_link"
        :active="editor.isActive('link')"
        @click="openLink"
      />
    </div>
  </BubbleMenu>

  <n-modal v-model:show="showLink" preset="card" :title="label('link')" class="!w-[360px] max-w-[90vw]">
    <n-input
      v-model:value="linkText"
      class="mb-[8px]"
      :placeholder="label('linkText')"
      :input-props="{ 'aria-label': label('linkText') }"
    />
    <n-input
      v-model:value="linkUrl"
      :placeholder="label('linkPlaceholder')"
      :input-props="{ 'aria-label': label('linkPlaceholder') }"
      @keydown.enter.prevent="applyLink"
    />
    <template #footer>
      <n-space justify="end">
        <n-button v-if="editor.isActive('link')" size="small" @click="removeLink">
          {{ t('common.delete') }}
        </n-button>
        <n-button type="primary" size="small" @click="applyLink">{{ t('common.confirm') }}</n-button>
      </n-space>
    </template>
  </n-modal>
</template>

<script setup lang="ts">
  import { createReusableTemplate, useElementSize } from '@vueuse/core';
  import {
    type DropdownOption,
    NButton,
    NDropdown,
    NInput,
    NModal,
    NPopover,
    NSpace,
    NTooltip,
    useMessage,
  } from 'naive-ui';

  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { changeIndent } from '@lib/shared/hooks/useRichTextContent';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import ColorPalette from './colorPalette.vue';
  import RichTextToolbarButton from './toolbarButton.vue';

  import type { ChainedCommands, Editor } from '@tiptap/core';
  import { TextSelection } from '@tiptap/pm/state';
  import { BubbleMenu } from '@tiptap/vue-3/menus';

  const props = defineProps<{ editor: Editor; expanded: boolean }>();
  const emit = defineEmits<{ (e: 'selectImage' | 'toggleExpand'): void }>();
  const { t } = useI18n();
  const message = useMessage();
  const showLink = ref(false);
  const linkText = ref('');
  const linkUrl = ref('');
  const [DefineTools, Tools] = createReusableTemplate();
  const toolbar = ref<HTMLElement>();
  const { width } = useElementSize(toolbar, undefined, { box: 'border-box' });
  const compact = computed(() => !props.expanded && width.value > 0 && width.value < 280);
  const inlineTools = computed(() => props.expanded || compact.value);

  type Command = (chain: ChainedCommands) => ChainedCommands;
  type ToolbarAction = {
    id: string;
    command: Command;
    active?: () => boolean;
    disabled?: () => boolean;
  } & ({ icon: string; symbol?: never; symbolClass?: never } | { icon?: never; symbol: string; symbolClass?: string });

  const label = (key: string) => t(`crmFormCreate.richText.${key}`);
  const isActive = (name: string) => () => props.editor.isActive(name);

  function run(command: Command) {
    command(props.editor.chain().focus()).run();
  }

  const textActions: ToolbarAction[] = [
    {
      id: 'bold',
      icon: 'iconicon_text_bold',
      active: isActive('bold'),
      command: (chain) => chain.toggleBold(),
    },
    {
      id: 'italic',
      icon: 'iconicon_text_italic',
      active: isActive('italic'),
      command: (chain) => chain.toggleItalic(),
    },
    {
      id: 'underline',
      icon: 'iconicon_text_underline',
      active: isActive('underline'),
      command: (chain) => chain.toggleUnderline(),
    },
    {
      id: 'strike',
      symbol: 'S',
      symbolClass: 'line-through',
      active: isActive('strike'),
      command: (chain) => chain.toggleStrike(),
    },
  ];
  // 每个按钮含间距占 30px，预留插入、更多和全屏三个位置。
  const quickActions = computed(() => {
    if (!compact.value) return [];
    const count = Math.floor((width.value - 8) / 30) - 3;
    return textActions.slice(0, Math.max(0, count));
  });
  const formattingActions: ToolbarAction[] = [
    ...textActions,
    {
      id: 'clearFormatting',
      symbol: 'Tₓ',
      command: (chain) =>
        chain.unsetBold().unsetItalic().unsetUnderline().unsetStrike().unsetHighlight().unsetMark('textStyle'),
    },
  ];

  const buttonGroups: ToolbarAction[][] = [
    [
      {
        id: 'undo',
        icon: 'iconicon_rollback',
        command: (chain) => chain.undo(),
        disabled: () => !props.editor.can().undo(),
      },
      {
        id: 'redo',
        icon: 'iconicon_rollfront',
        command: (chain) => chain.redo(),
        disabled: () => !props.editor.can().redo(),
      },
    ],
    formattingActions,
    [
      {
        id: 'taskList',
        icon: 'iconicon_check_rectangle',
        active: isActive('taskList'),
        command: (chain) => chain.toggleTaskList(),
      },
      {
        id: 'bulletList',
        icon: 'iconicon_bulletpoint',
        active: isActive('bulletList'),
        command: (chain) => chain.toggleBulletList(),
      },
      {
        id: 'orderedList',
        symbol: '1≡',
        active: isActive('orderedList'),
        command: (chain) => chain.toggleOrderedList(),
      },
      {
        id: 'indent',
        icon: 'iconicon_arrow_right',
        command: (chain) => changeIndent(props.editor, chain, 1),
      },
      {
        id: 'outdent',
        icon: 'iconicon_arrow_left',
        command: (chain) => changeIndent(props.editor, chain, -1),
      },
    ],
  ];

  const headingLevels = [1, 2, 3, 4, 5, 6] as const;
  const fontSizes = [12, 14, 16, 18, 20, 24, 28, 32];
  const alignments = ['left', 'center', 'right', 'justify'];
  function selectBlock(key: string) {
    const level = headingLevels.find((value) => String(value) === key);
    if (level) run((chain) => chain.setHeading({ level }));
    else run((chain) => chain.setParagraph());
  }

  const menus = computed(() => {
    const { editor } = props;
    const style = editor.getAttributes('textStyle');
    const currentLevel = headingLevels.find((level) => editor.isActive('heading', { level }));
    const block = currentLevel ? String(currentLevel) : 'paragraph';
    const blockOptions = [
      { key: 'paragraph', label: label('paragraph') },
      ...headingLevels.map((level) => ({ key: String(level), label: t('crmFormCreate.richText.heading', { level }) })),
    ];
    return [
      {
        id: 'blockType',
        caption: currentLevel ? t('crmFormCreate.richText.heading', { level: currentLevel }) : label('paragraph'),
        value: block,
        options: blockOptions,
        select: selectBlock,
      },
      {
        id: 'fontFamily',
        caption: style.fontFamily || label('defaultFont'),
        value: style.fontFamily || '',
        options: [
          { key: '', label: label('defaultFont') },
          ...['PingFang SC', 'Microsoft YaHei', 'Arial', 'Georgia'].map((font) => ({ key: font, label: font })),
        ],
        select: (key: string) => run((chain) => (key ? chain.setFontFamily(key) : chain.unsetFontFamily())),
      },
      {
        id: 'lineHeight',
        caption: label('lineHeight'),
        value: editor.getAttributes(currentLevel ? 'heading' : 'paragraph').lineHeight || '',
        options: [{ key: '', label: label('default') }, ...['1', '1.5', '2'].map((key) => ({ key, label: key }))],
        select: (key: string) =>
          run((chain) =>
            chain
              .updateAttributes('paragraph', { lineHeight: key || null })
              .updateAttributes('heading', { lineHeight: key || null })
          ),
      },
      {
        id: 'fontSize',
        caption: style.fontSize || label('fontSize'),
        value: style.fontSize || '',
        options: [
          { key: '', label: label('default') },
          ...fontSizes.map((size) => ({ key: `${size}px`, label: `${size} px` })),
        ],
        select: (key: string) => run((chain) => (key ? chain.setFontSize(key) : chain.unsetFontSize())),
      },
      {
        id: 'align',
        value: alignments.find((alignment) => editor.isActive({ textAlign: alignment })) ?? 'left',
        options: alignments.map((alignment) => ({ key: alignment, label: label(alignment) })),
        select: (key: string) => run((chain) => chain.setTextAlign(key)),
      },
    ];
  });

  function insertOption(key: string, icon: string): DropdownOption {
    return { key, label: label(key), icon: () => h(CrmIcon, { type: icon, size: 16 }) };
  }

  const insertOptions = computed<DropdownOption[]>(() => [
    insertOption('image', 'iconicon_add_pic'),
    insertOption('link', 'iconicon_link'),
    insertOption('divider', 'iconicon_dividing_line'),
  ]);

  function openLink() {
    const { editor } = props;
    if (editor.isActive('link')) editor.commands.extendMarkRange('link');
    const { from, to } = editor.state.selection;
    linkText.value = editor.state.doc.textBetween(from, to, ' ');
    linkUrl.value = props.editor.getAttributes('link').href ?? '';
    showLink.value = true;
  }

  function selectInsert(key: string) {
    switch (key) {
      case 'image':
        emit('selectImage');
        break;
      case 'link':
        openLink();
        break;
      case 'divider':
        run((chain) => chain.setHorizontalRule());
        break;
      default:
        break;
    }
  }

  const contextOptions = {
    placement: 'top' as const,
    offset: 8,
    shift: { boundary: props.editor.view.dom, padding: 4 },
  };

  function shouldShowContext({
    editor,
    element,
    view,
    state,
  }: Parameters<NonNullable<InstanceType<typeof BubbleMenu>['$props']['shouldShow']>>[0]) {
    return (
      editor.isEditable &&
      (view.hasFocus() || element.contains(document.activeElement)) &&
      state.selection instanceof TextSelection &&
      !state.selection.empty &&
      !!state.doc.textBetween(state.selection.from, state.selection.to)
    );
  }

  function setTextColor(color: string | null) {
    run((chain) => (color ? chain.setColor(color) : chain.unsetColor()));
  }

  function setHighlight(color: string | null) {
    run((chain) => (color ? chain.setHighlight({ color }) : chain.unsetHighlight()));
  }

  function applyLink() {
    const href = linkUrl.value.trim();
    if (!/^https?:\/\/[^\s]+$/i.test(href)) {
      message.warning(label('invalidLink'));
      return;
    }
    const { editor } = props;
    const chain = editor.chain().focus().extendMarkRange('link');
    const { from, to } = editor.state.selection;
    const text = linkText.value.trim() || href;
    if (editor.state.selection.empty || text !== editor.state.doc.textBetween(from, to, ' ')) {
      chain.insertContent({ type: 'text', text, marks: [{ type: 'link', attrs: { href } }] }).run();
    } else {
      chain.setLink({ href }).run();
    }
    showLink.value = false;
  }

  function removeLink() {
    run((chain) => chain.extendMarkRange('link').unsetLink());
    showLink.value = false;
  }
</script>

<style scoped>
  .crm-rich-text-context-menu {
    z-index: 1;
    padding: 4px;
    width: max-content;
    max-width: calc(100% - 8px);
    border: 1px solid var(--text-n7);
    border-radius: var(--border-radius-small);
    background-color: var(--text-n10);
    box-shadow: 0 2px 8px var(--text-n7);
  }
  .crm-rich-text-group-end {
    padding-inline-end: 4px;
    margin-inline-end: 2px;
    border-inline-end: 1px solid var(--text-n7);
  }
</style>
