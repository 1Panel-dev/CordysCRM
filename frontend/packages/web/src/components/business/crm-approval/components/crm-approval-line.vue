<template>
  <n-scrollbar :content-style="{ width: '100%', minWidth: props.isHistorical ? '280px' : '312px' }" x-scrollable>
    <n-timeline
      :icon-size="20"
      class="w-full min-w-[312px] gap-[4px]"
      :class="props.isHistorical ? '!min-w-[280px]' : ''"
    >
      <n-timeline-item :class="{ 'approval-current-round-start-node': !props.isHistorical }">
        <template #icon>
          <div class="timeline-icon-wrapper bg-[var(--primary-8)]">
            <CrmIcon type="iconicon_add" :size="14" color="var(--text-n10)" />
          </div>
        </template>
        <template #header>
          <div class="mb-[16px] flex items-center justify-between">
            <div class="font-semibold leading-[22px]">{{ t('crm.approval.submit') }}</div>
            <span
              v-if="!props.isHistorical"
              class="ml-[8px] mr-auto rounded-[2px] bg-[var(--info-5)] px-[6px] py-[2px] text-[12px] font-normal leading-[18px] text-[var(--info-blue)]"
            >
              {{ t('crm.approval.currentRound') }}
            </span>
            <CrmApprovalStatus
              v-if="!props.isHistorical && isFinished && props.finallyResult"
              :status="props.finallyResult"
              isTag
              scene="approvalRecord"
              class="mr-[8px] font-normal"
            />
            <div class="text-[var(--text-n4)]">
              {{ dayjs(props.submitter.submitTime).format('YYYY-MM-DD HH:mm') }}
            </div>
          </div>
        </template>
        <div class="flex items-center gap-[8px] bg-[var(--text-n9)] p-[8px]">
          <div class="h-[24px] w-[24px]">
            <CrmAvatar
              :avatar="props.submitter.submitAvatar"
              :word="props.submitter.submitter"
              :is-user="false"
              :size="24"
            />
          </div>
          <n-tooltip trigger="hover">
            <template #trigger>
              <div class="one-line-text">{{ props.submitter.submitter }}</div>
            </template>
            {{ props.submitter.submitter }}
          </n-tooltip>
        </div>
        <div v-if="props.submitter.comment" class="mt-[8px] bg-[var(--text-n9)] p-[8px]">
          <div class="text-[var(--text-n4)]">{{ props.submitter.comment }}</div>
        </div>
        <div v-if="props.submitter.resubmitNodeInvalid" class="mt-[8px] break-words text-[var(--text-n4)]">
          {{ t('crm.approval.resubmitNodeMissing') }}
        </div>
      </n-timeline-item>
      <n-timeline-item
        v-for="(node, index) in props.nodes"
        :key="node.nodeId"
        :class="{
          'approval-history-latest-node': props.isHistorical && props.isLatest && index === props.nodes.length - 1,
        }"
      >
        <template #icon>
          <div v-if="node.endNode" class="timeline-icon-wrapper" :class="getIconClass(node)">
            <CrmIcon type="iconicon_end" :size="14" color="var(--text-n10)" />
          </div>
          <div v-else class="timeline-icon-wrapper" :class="getIconClass(node)">
            <CrmIcon type="iconicon_contract" :size="14" color="var(--text-n10)" />
          </div>
        </template>
        <template #header>
          <n-collapse :default-expanded-names="node.taskNodes?.length && !node.endNode ? [node.nodeId] : []">
            <template #arrow>
              <div></div>
            </template>
            <n-collapse-item :name="node.nodeId" :disabled="!node.taskNodes?.length || node.endNode" class="!ml-0">
              <template #header>
                <div class="mb-[8px] flex w-full items-center justify-between gap-[8px]">
                  <div class="flex flex-1 items-center gap-[8px] overflow-hidden">
                    <n-tooltip trigger="hover">
                      <template #trigger>
                        <div class="one-line-text font-semibold !leading-[22px] text-[var(--text-n1)]">
                          {{ node.nodeName }}
                        </div>
                      </template>
                      {{ node.nodeName }}
                    </n-tooltip>
                    <CrmTag v-if="!node.endNode && node.taskNodes?.length > 1" type="info" theme="outline">
                      {{ MultiApproverModeMap[node.multiApproverMode] }}
                    </CrmTag>
                    <CrmApprovalStatus
                      v-if="!node.endNode"
                      :status="
                        !isFinished && index > props.currentApprovalNodeIndex && props.currentApprovalNodeIndex !== -1
                          ? ProcessStatusEnum.PENDING
                          : getDisplayStatus(node.approvalStatus)
                      "
                      isTag
                      scene="approvalRecord"
                      class="font-normal"
                    />
                    <n-popover
                      v-if="node.backNode"
                      :show="backAttachmentPopovers.get(node.nodeId)?.show || false"
                      trigger="click"
                      placement="left-start"
                      class="flex max-h-[70vh]"
                      content-class="relative"
                      @update:show="handleBackAttachmentPopoverShow(node.nodeId, $event)"
                    >
                      <template #trigger>
                        <CrmIcon
                          type="iconicon_info_circle_filled"
                          color="var(--warning-yellow)"
                          :size="16"
                          @click.stop
                        />
                      </template>
                      <div class="flex h-full max-w-[400px] flex-col items-center gap-[8px] overflow-hidden">
                        <div class="mr-auto flex items-center gap-[8px]">
                          <CrmIcon type="iconicon_info_circle_filled" color="var(--warning-yellow)" :size="16" />
                          <div>{{ t('crm.approval.fallbackReason') }}</div>
                        </div>
                        <n-scrollbar class="mb-[8px] h-auto max-h-[20vh]">
                          <div class="w-full text-[var(--text-n4)]">{{ node.backReason }}</div>
                        </n-scrollbar>
                        <n-scrollbar
                          v-if="node.backAttachments?.length > 0"
                          :content-style="{ maxHeight: 'calc(100% - 20vh)' }"
                          class="flex-1"
                        >
                          <CrmFileList
                            :files="node.backAttachments"
                            class="mt-[8px]"
                            readonly
                            @preview-state-change="setBackAttachmentPreviewOpen(node.nodeId, $event)"
                          />
                        </n-scrollbar>
                      </div>
                    </n-popover>
                  </div>
                </div>
              </template>
              <template v-if="node.taskNodes?.length && !node.endNode" #header-extra="{ collapsed }">
                <CrmIcon :type="collapsed ? 'iconicon_chevron_right' : 'iconicon_chevron_down'" :size="16" />
              </template>
              <div class="mb-[16px] mt-[2px] py-[8px] pl-0">
                <n-collapse
                  v-if="node.taskNodes?.length"
                  :default-expanded-names="
                    node.taskNodes.filter((e) => e.comment || e.attachments?.length).map((e) => e.taskId)
                  "
                >
                  <template #arrow>
                    <div></div>
                  </template>
                  <n-collapse-item v-for="task in node.taskNodes" :name="task.taskId" class="!ml-0">
                    <template #header>
                      <div class="flex items-center gap-[8px]">
                        <div class="relative h-[24px] w-[30px]">
                          <CrmApprovalAvatar
                            :size="24"
                            :approver="{
                              avatar: task.approverAvatar,
                              name: task.approver,
                              id: task.approverId,
                              approveResult: getDisplayStatus(task.approvalStatus),
                            } as any"
                            :sign-node="task.signAction"
                          />
                        </div>
                        <n-tooltip trigger="hover">
                          <template #trigger>
                            <div class="one-line-text max-w-[60px]">{{ task.approver }}</div>
                          </template>
                          {{ task.approver }}
                        </n-tooltip>
                        <n-popover
                          v-if="task.sign"
                          :show="signAttachmentPopovers.get(task.taskId)?.show || false"
                          trigger="click"
                          placement="left-start"
                          class="flex max-h-[70vh]"
                          content-class="relative"
                          @update:show="handleSignAttachmentPopoverShow(task.taskId, $event)"
                        >
                          <template #trigger>
                            <CrmTag type="info" theme="outline" tooltipDisabled @click.stop>
                              {{ t('common.COUNTERSIGNATURE') }}
                            </CrmTag>
                          </template>
                          <div class="flex h-full max-w-[400px] flex-col items-center gap-[8px] overflow-hidden">
                            <div class="mr-auto flex items-center gap-[8px]">
                              <CrmIcon type="iconicon_info_circle_filled" color="var(--warning-yellow)" :size="16" />
                              <div>{{ t('crm.approval.addSign') }}</div>
                            </div>
                            <n-scrollbar class="mb-[8px] h-auto max-h-[20vh]">
                              <div class="w-full text-[var(--text-n4)]">{{ task.signComment }}</div>
                            </n-scrollbar>
                            <n-scrollbar
                              v-if="task.signAttachments?.length > 0"
                              :content-style="{ maxHeight: 'calc(100% - 20vh)' }"
                              class="flex-1"
                            >
                              <CrmFileList
                                :files="task.signAttachments"
                                class="mt-[8px]"
                                readonly
                                @preview-state-change="setSignAttachmentPreviewOpen(task.taskId, $event)"
                              />
                            </n-scrollbar>
                          </div>
                        </n-popover>
                      </div>
                    </template>
                    <template #header-extra>
                      <div class="text-[var(--text-n4)]">
                        {{ task.approvalTime ? dayjs(task.approvalTime).format('YYYY-MM-DD HH:mm') : '-' }}
                      </div>
                    </template>
                    <div
                      v-if="
                        [
                          ProcessStatusEnum.APPROVED,
                          ProcessStatusEnum.AUTO_APPROVED,
                          ProcessStatusEnum.UNAPPROVED,
                          ProcessStatusEnum.AUTO_UNAPPROVED,
                        ].includes(task.approvalStatus) && task.comment
                      "
                      class="flex flex-wrap gap-[8px] bg-[var(--text-n9)] p-[8px]"
                    >
                      <div class="w-full whitespace-pre-wrap break-words text-[var(--text-n4)]">{{ task.comment }}</div>
                    </div>
                    <CrmFileList
                      v-if="task.attachments?.length > 0"
                      :files="task.attachments"
                      class="mt-[8px] w-full min-w-[312px]"
                      :class="props.isHistorical ? '!min-w-[280px]' : ''"
                      readonly
                    />
                  </n-collapse-item>
                </n-collapse>
              </div>
              <CrmFileList
                v-if="node.attachments?.length > 0"
                :files="node.attachments"
                class="mt-[8px] w-full min-w-[312px]"
                :class="props.isHistorical ? '!min-w-[280px]' : ''"
                readonly
              />
              <n-collapse v-if="node.ccNodes?.length">
                <template #arrow>
                  <div></div>
                </template>
                <n-collapse-item :title="t('common.copyTo')" name="copyTo" class="!ml-0">
                  <template #header>
                    <div class="flex items-center gap-[8px]">
                      <CrmIcon type="iconicon_send" color="var(--text-n4)" />
                      <div>{{ t('common.copyTo') }}</div>
                    </div>
                  </template>
                  <template #header-extra="{ collapsed }">
                    <div class="flex items-center gap-[16px]">
                      <div class="text-[var(--text-n4)]">
                        {{ t('crm.approval.copyToTip', { count: node.ccNodes.length }) }}
                      </div>
                      <CrmIcon :type="collapsed ? 'iconicon_chevron_right' : 'iconicon_chevron_down'" :size="16" />
                    </div>
                  </template>
                  <div class="flex flex-wrap gap-[8px] bg-[var(--text-n9)] p-[8px]">
                    <div v-for="cc in node.ccNodes" :key="cc.ccUserId" class="flex items-center gap-[8px]">
                      <div class="h-[24px] w-[24px]">
                        <CrmAvatar :avatar="cc.ccUserAvatar" :word="cc.ccUserName" :is-user="false" :size="24" />
                      </div>
                      <n-tooltip trigger="hover">
                        <template #trigger>
                          <div class="one-line-text max-w-[220px] font-normal">{{ cc.ccUserName }}</div>
                        </template>
                        {{ cc.ccUserName }}
                      </n-tooltip>
                    </div>
                  </div>
                </n-collapse-item>
              </n-collapse>
            </n-collapse-item>
          </n-collapse>
        </template>
      </n-timeline-item>
    </n-timeline>
  </n-scrollbar>
</template>

<script setup lang="ts">
  import { NCollapse, NCollapseItem, NPopover, NScrollbar, NTimeline, NTimelineItem, NTooltip } from 'naive-ui';
  import dayjs from 'dayjs';

  import { MultiApproverModeEnum, ProcessStatusEnum } from '@lib/shared/enums/process';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { ApprovalNode } from '@lib/shared/models/system/process';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import CrmTag from '@/components/pure/crm-tag/index.vue';
  import CrmApprovalStatus from '@/components/business/crm-approval/components/crm-approval-status.vue';
  import CrmAvatar from '@/components/business/crm-avatar/index.vue';
  import CrmFileList from '@/components/business/crm-file-list/index.vue';
  import CrmApprovalAvatar from './crm-approval-avatar.vue';

  const props = defineProps<{
    nodes: ApprovalNode[];
    submitter: {
      submitterId?: string;
      submitAvatar?: string;
      submitter?: string;
      submitTime?: number;
      comment?: string;
      resubmitNodeInvalid?: boolean;
    };
    currentApprovalNode?: ApprovalNode;
    currentApprovalNodeIndex: number;
    currentRoundStartIndex?: number;
    finallyResult?: ProcessStatusEnum;
    isHistorical?: boolean;
    isLatest?: boolean;
  }>();

  type AttachmentPopoverState = { show: boolean; previewOpen: boolean };

  const backAttachmentPopovers = reactive(new Map<string, AttachmentPopoverState>());
  const signAttachmentPopovers = reactive(new Map<string, AttachmentPopoverState>());

  function getAttachmentPopoverState(popovers: Map<string, AttachmentPopoverState>, id: string) {
    let state = popovers.get(id);
    if (!state) {
      state = { show: false, previewOpen: false };
      popovers.set(id, state);
    }
    return state;
  }

  function handleBackAttachmentPopoverShow(id: string, show: boolean) {
    const state = getAttachmentPopoverState(backAttachmentPopovers, id);
    if (show || !state.previewOpen) state.show = show;
  }

  function setBackAttachmentPreviewOpen(id: string, open: boolean) {
    getAttachmentPopoverState(backAttachmentPopovers, id).previewOpen = open;
  }

  function handleSignAttachmentPopoverShow(id: string, show: boolean) {
    const state = getAttachmentPopoverState(signAttachmentPopovers, id);
    if (show || !state.previewOpen) state.show = show;
  }

  function setSignAttachmentPreviewOpen(id: string, open: boolean) {
    getAttachmentPopoverState(signAttachmentPopovers, id).previewOpen = open;
  }

  const { t } = useI18n();

  const MultiApproverModeMap = {
    [MultiApproverModeEnum.ALL]: t('process.process.flow.multiApprovalType.all'),
    [MultiApproverModeEnum.ANY]: t('process.process.flow.multiApprovalType.majority'),
    [MultiApproverModeEnum.SEQUENTIAL]: t('process.process.flow.multiApprovalType.sequential'),
  };

  const isFinished = computed(() =>
    Boolean(
      props.finallyResult &&
        ![ProcessStatusEnum.APPROVING, ProcessStatusEnum.PENDING, ProcessStatusEnum.NONE].includes(props.finallyResult)
    )
  );

  function getDisplayStatus(status: ProcessStatusEnum) {
    return isFinished.value && [ProcessStatusEnum.PENDING, ProcessStatusEnum.APPROVING].includes(status)
      ? ProcessStatusEnum.NONE
      : status;
  }

  function getIconClass(node: ApprovalNode) {
    const { endNode, nodeId } = node;
    const approvalStatus = getDisplayStatus(node.approvalStatus);
    if (endNode) {
      if (
        (!isFinished.value && props.currentApprovalNode?.nodeId === nodeId) ||
        (props.finallyResult &&
          [ProcessStatusEnum.APPROVED, ProcessStatusEnum.AUTO_APPROVED].includes(props.finallyResult))
      ) {
        return 'bg-[var(--success-green)]';
      }
      return 'bg-[var(--text-n4)]';
    }
    if (!isFinished.value && !approvalStatus && props.currentApprovalNode?.nodeId === nodeId) {
      return 'bg-[var(--info-blue)]';
    }
    switch (approvalStatus) {
      case ProcessStatusEnum.APPROVED:
      case ProcessStatusEnum.AUTO_APPROVED:
        return 'bg-[var(--success-green)]';
      case ProcessStatusEnum.UNAPPROVED:
      case ProcessStatusEnum.AUTO_UNAPPROVED:
        return 'bg-[var(--error-red)]';
      case ProcessStatusEnum.APPROVING:
        return 'bg-[var(--info-blue)]';
      default:
        return 'bg-[var(--text-n4)]';
    }
  }
</script>

<style lang="less" scoped>
  .timeline-icon-wrapper {
    @apply flex items-center justify-center;

    width: 20px;
    height: 20px;
    border-radius: 4px;
  }
  :deep(.n-timeline-item-timeline__icon) {
    margin-top: 4px;
  }
  :deep(.n-timeline-item-timeline__line) {
    top: calc(var(--n-icon-size) + 10px) !important;
    background-color: var(--text-n8) !important;
  }
  :deep(.n-timeline-item-content__title) {
    margin-bottom: 16px;
  }
</style>
