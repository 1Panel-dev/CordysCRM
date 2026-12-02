<template>
  <div class="crm-message-item">
    <div class="mb-[4px] flex flex-nowrap items-center justify-between">
      <div class="flex w-[calc(100%-60px)] flex-nowrap items-center gap-[4px]">
        <van-tag
          v-if="messageTag"
          :color="tagColorMap[messageTag.type].background"
          :text-color="tagColorMap[messageTag.type].text"
          class="flex-shrink-0 !p-[2px_8px]"
        >
          {{ messageTag.label }}
        </van-tag>
        <div class="flex max-w-[calc(100%-40px)] items-center">
          <van-badge :dot="item.status === SystemMessageStatusEnum.UNREAD" class="w-full">
            <div
              :class="` one-line-text w-full crm-message-item-title--${
                item.status === SystemMessageStatusEnum.UNREAD ? 'normal' : 'read'
              } font-medium`"
            >
              {{
                item.type === SystemMessageTypeEnum.COMMENT_MENTIONED
                  ? t('common.systemNotification')
                  : item.subject ?? '-'
              }}
            </div>
          </van-badge>
        </div>
      </div>
      <div
        v-if="props.item.status === SystemMessageStatusEnum.UNREAD"
        class="flex-shrink-0 text-[var(--primary-8)]"
        @click="setMessageRead"
      >
        {{ t('common.signRead') }}
      </div>
    </div>
    <div class="flex flex-col gap-[4px] text-[12px]">
      <div :class="`break-words message-title--${item.status === SystemMessageStatusEnum.UNREAD ? 'normal' : 'read'}`">
        {{
          item.type === SystemMessageTypeEnum.COMMENT_MENTIONED ? item.contentText : parseMessageContent?.content ?? '-'
        }}
        <span
          v-if="item.type === SystemMessageTypeEnum.ANNOUNCEMENT_NOTICE"
          class="ml-[8px] cursor-pointer text-[var(--primary-8)]"
          @click="goUrl"
        >
          {{ parseMessageContent?.renameUrl ?? parseMessageContent?.url }}
        </span>
      </div>
      <div class="flex items-center justify-between gap-[8px] text-[var(--text-n2)]">
        <span class="one-line-text">{{ getMessageModuleLabel(item) }}</span>
        <span class="flex-shrink-0">{{ dayjs(item.createTime).format('YYYY-MM-DD HH:mm:ss') }}</span>
      </div>
    </div>
  </div>
</template>

<script lang="ts" setup>
  import dayjs from 'dayjs';

  import { SystemMessageStatusEnum, SystemMessageTypeEnum } from '@lib/shared/enums/systemEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { openDocumentLink } from '@lib/shared/method/index';
  import type { MessageCenterItem } from '@lib/shared/models/system/message';

  import { setNotificationRead } from '@/api/modules';
  import useAppStore from '@/store/modules/app';

  const appStore = useAppStore();
  const { t } = useI18n();

  const props = defineProps<{
    item: MessageCenterItem;
  }>();

  const emit = defineEmits<{
    (e: 'loadList'): void;
  }>();

  type MessageTagType = 'primary' | 'warning' | 'info' | 'success';

  const tagColorMap: Record<MessageTagType, { background: string; text: string }> = {
    primary: { background: 'var(--primary-7)', text: 'var(--primary-8)' },
    warning: { background: 'var(--warning-5)', text: 'var(--warning-yellow)' },
    info: { background: 'var(--info-5)', text: 'var(--info-blue)' },
    success: { background: 'var(--success-5)', text: 'var(--success-green)' },
  };

  const messageModuleLabelMap: Record<string, string> = {
    CLUE: 'system.message.settings.category.lead',
    CLUE_POOL: 'system.message.cluePoolMessage',
    CUSTOMER: 'system.message.settings.category.customer',
    CUSTOMER_POOL: 'system.message.openSeaMessage',
    CUSTOMER_CONTACT: 'system.message.settings.category.contact',
    CUSTOMER_CONTRACT: 'system.message.settings.category.contract',
    OPPORTUNITY: 'system.message.settings.category.opportunity',
    OPPORTUNITY_QUOTATION: 'system.message.settings.category.quotation',
    CONTRACT: 'system.message.settings.category.contract',
    ORDER: 'system.message.settings.category.order',
    APPROVAL: 'system.message.settings.category.todo',
    FOLLOW_UP: 'system.message.settings.category.follow',
    FOLLOW_UP_RECORD: 'system.message.settings.category.followRecord',
    FOLLOW_UP_PLAN: 'system.message.settings.category.followPlan',
    FOLLOW_RECORD: 'system.message.settings.category.followRecord',
    FOLLOW_PLAN: 'system.message.settings.category.followPlan',
    CONTRACT_PAYMENT: 'system.message.settings.category.paymentPlan',
    CONTRACT_RECORD: 'system.message.settings.category.paymentRecord',
    CONTRACT_PAYMENT_PLAN: 'system.message.settings.category.paymentPlan',
    CONTRACT_PAYMENT_RECORD: 'system.message.settings.category.paymentRecord',
    CONTRACT_INVOICE: 'system.message.settings.category.invoice',
    BUSINESS_TITLE: 'system.message.settings.category.quotation',
    CUSTOM_FORM: 'system.message.settings.category.customForm',
  };

  function getMessageModuleLabel(item: MessageCenterItem) {
    const formType = item.formType?.toUpperCase();
    const resourceType = item.resourceType?.toUpperCase();
    const labelKey = (formType && messageModuleLabelMap[formType]) || messageModuleLabelMap[resourceType];
    return labelKey ? t(labelKey) : '';
  }

  function getMessageTag(item: MessageCenterItem) {
    if (item.type === SystemMessageTypeEnum.ANNOUNCEMENT_NOTICE) {
      return { label: t('system.message.announcement'), type: 'warning' as const };
    }
    if (item.operation.toUpperCase().includes('MENTION') || item.triggerType?.toUpperCase() === 'MENTION') {
      return { label: t('system.message.atMe'), type: 'primary' as const };
    }

    const triggerType = item.triggerType?.toUpperCase();
    if (triggerType === 'ACTION') {
      return { label: t('system.message.triggerType.action'), type: 'info' as const };
    }
    if (triggerType === 'SCHEDULE') {
      return { label: t('system.message.triggerType.schedule'), type: 'warning' as const };
    }
    if (triggerType === 'FIELD' || triggerType === 'CONDITION') {
      return { label: t('system.message.triggerType.condition'), type: 'success' as const };
    }
    return undefined;
  }

  const messageTag = computed(() => getMessageTag(props.item));

  const parseMessageContent = computed(() => {
    try {
      return JSON.parse(props.item.contentText || '{}');
    } catch {
      return { content: props.item.contentText || props.item.content || '' };
    }
  });

  // TODO 跳转过去可能回不来要加提示
  function goUrl() {
    const url = parseMessageContent.value?.url;
    if (url) {
      openDocumentLink(url);
    }
  }

  async function setMessageRead() {
    if (props.item.status === SystemMessageStatusEnum.READ) return;
    try {
      await setNotificationRead(props.item.id);
      appStore.initMessage();
      emit('loadList');
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }
</script>

<style lang="less" scoped>
  .crm-message-item {
    padding: 12px 20px;
    .half-px-border-bottom();
  }
  .crm-message-item-title {
    &--normal {
      color: var(--text-n1);
    }
    &--read {
      color: var(--text-n4);
    }
  }
</style>
