<template>
  <div class="crm-workflow-scroll">
    <n-scrollbar x-scrollable>
      <div class="crm-workflow-step">
        <div class="flex flex-1 gap-[16px]">
          <n-tooltip
            v-for="(item, index) of workflowData"
            :key="item.value"
            trigger="hover"
            :disabled="props.readonly || !isDisabledStage(item.value?.toString() || '') || currentStatus === item.value"
          >
            <template #trigger>
              <div :class="`crm-workflow-item`" @click="changeStage(item.value as string)">
                <div class="crm-workflow-item-status" :class="statusClass(index, item)">
                  <CrmIcon
                    v-if="isDone(index, item) || item.value === failureStage"
                    :type="item.value === failureStage ? 'iconicon_close' : 'iconicon_check'"
                    :size="16"
                  />
                  <div v-else class="flex items-center justify-center">{{ index + 1 }} </div>
                </div>
                <div class="crm-workflow-item-name" :class="statusClass(index, item)">
                  {{
                    item.value === failureStage && props.failureReason
                      ? `${item.label}（${props.failureReason}）`
                      : item.label
                  }}
                  <span v-if="isSkipped(index)" class="crm-workflow-item-not-reached"></span>
                </div>
                <div
                  v-if="index !== workflowData.length - 1"
                  class="crm-workflow-item-line"
                  :class="{
                    'in-progress':
                      index < currentStatusIndex &&
                      !isSkipped(index) &&
                      !isSkipped(index + 1) &&
                      !isRolledBack(index) &&
                      !isRolledBack(index + 1),
                    'dashed':
                      isSkipped(index) || isSkipped(index + 1) || isRolledBack(index) || isRolledBack(index + 1),
                  }"
                >
                </div>
              </div>
            </template>
            {{
              t('crmStatusConfigDrawer.flowDisabledTip', {
                f: props.workflowList[currentStatusIndex].label,
                t: item.label,
              })
            }}
          </n-tooltip>
        </div>
        <slot
          v-if="currentStatusIndex !== workflowData.length - 1"
          name="action"
          :current-status-index="currentStatusIndex"
        >
        </slot>
      </div>
      <div v-if="workflowData.length" class="crm-workflow-legend">
        <span class="current">{{ t('crmWorkflowCard.current') }}</span>
        <span class="rollback-current">{{ t('crmWorkflowCard.rollback') }}</span>
        <span class="not-reached">{{ t('crmWorkflowCard.notReached') }}</span>
        <span class="skipped">{{ t('crmWorkflowCard.skipped') }}</span>
        <span class="rolled-back">{{ t('crmWorkflowCard.rolledBack') }}</span>
      </div>
    </n-scrollbar>
  </div>
</template>

<script setup lang="ts">
  import { NScrollbar, NTooltip, SelectOption } from 'naive-ui';

  import { CirculationTypeEnum } from '@lib/shared/enums/opportunityEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { type OpportunityStageConfig } from '@lib/shared/models/opportunity';

  import { hasAllPermission, hasAnyPermission } from '@/utils/permission';

  const props = defineProps<{
    workflowList: SelectOption[];
    stageConfig?: OpportunityStageConfig; // 阶段配置
    operationPermission?: string[];
    readonly?: boolean;
    isLimitBack?: boolean; // 是否限制状态往返
    backStagePermission?: string[];
    failureReason?: string;
    isNoResignFlow?: boolean; // 是否是不区分成功失败、无反签逻辑的流程
    lastStage?: string; // 上一次变更前的阶段，用于识别正向跳转中被跳过的阶段
  }>();

  const emit = defineEmits<{
    (e: 'change', value: string): void;
  }>();

  const { t } = useI18n();

  const currentStatus = defineModel<string>('status', {
    required: true,
  });

  const workflowData = computed(() => props.workflowList || []);
  const currentStatusIndex = computed(() => workflowData.value.findIndex((e) => e.value === currentStatus.value));
  const lastStageIndex = computed(() => workflowData.value.findIndex((e) => e.value === props.lastStage));
  // 仅正向流转时才会出现被跳过的阶段
  const isForwardJump = computed(() => lastStageIndex.value >= 0 && lastStageIndex.value < currentStatusIndex.value);
  // 逆向流转（回退）时，回退前到达过的阶段按「曾到达/已回退」展示
  const isRollbackJump = computed(
    () => currentStatusIndex.value >= 0 && lastStageIndex.value > currentStatusIndex.value
  );
  const readonly = computed(() => props.readonly || !hasAnyPermission(props.operationPermission));
  const successStage = computed(
    () => props.stageConfig?.stageConfigList.find((e) => e.type === 'END' && e.rate === '100')?.id || ''
  );
  const failureStage = computed(
    () => props.stageConfig?.stageConfigList.find((e) => e.type === 'END' && e.rate === '0')?.id || ''
  );
  function isDone(index: number, item: SelectOption) {
    if (item.value === failureStage.value) return false;
    return isForwardJump.value ? index <= lastStageIndex.value : index < currentStatusIndex.value;
  }
  function isSkipped(index: number) {
    return isForwardJump.value && index > lastStageIndex.value && index < currentStatusIndex.value;
  }
  function isRolledBack(index: number) {
    return isRollbackJump.value && index === lastStageIndex.value;
  }
  // 订单没有rate 只判断type
  const endStages = computed(() => props.stageConfig?.stageConfigList.filter((e) => e.type === 'END').map((i) => i.id));
  const currentStageConfig = computed(() =>
    props.stageConfig?.advancedConfigs?.find((e) => e.originId === currentStatus.value)
  );

  const isDisabledStage = (stage: string) => {
    if (currentStatus.value === stage || readonly.value) {
      return true;
    }
    const targetStage = currentStageConfig.value?.targets.find((e) => e.targetId === stage);
    if (props.stageConfig?.circulationType === CirculationTypeEnum.ADVANCED && currentStageConfig) {
      return !targetStage?.enable;
    }
    const isSameStage = currentStatus.value === stage;
    const isFailureStage = stage === failureStage.value;
    const isCurrentEndStage = endStages.value?.includes(currentStatus.value);
    const hasPermission = props.backStagePermission && hasAllPermission(props.backStagePermission);

    // 获取当前阶段和目标阶段在流程中的索引
    const currentIndex = workflowData.value.findIndex((item) => item.value === currentStatus.value);
    const targetIndex = workflowData.value.findIndex((item) => item.value === stage);
    // 限制回退状态
    if (props.isLimitBack) {
      if (!props.isNoResignFlow) {
        // 当前为成功状态，且目标为失败状态，需要返签权限
        if (currentStatus.value === successStage.value && isFailureStage) {
          return isSameStage || readonly.value || !hasPermission;
        }
        // 当前为完结状态，且目标是进行中状态，需要开启完结阶段回退
        if (currentStatus.value === successStage.value || currentStatus.value === failureStage.value) {
          return isSameStage || readonly.value || !props.stageConfig?.endRollBack;
        }
      } else if (isCurrentEndStage) {
        // 这类流程没有反签，完结阶段统一按回退开关控制
        return isSameStage || readonly.value || !props.stageConfig?.endRollBack;
      }

      // 当前处于进行中阶段时的处理逻辑
      if (!isCurrentEndStage) {
        // 开启则不限制
        if (props.stageConfig?.afootRollBack) {
          return isSameStage || readonly.value;
        }
        // 允许前进到当前阶段的后边的任意阶段 无论是进行中、成功或失败）
        return isSameStage || readonly.value || targetIndex < currentIndex;
      }
      // 不限制回退状态
      return isSameStage || readonly.value;
    }
    return false;
  };

  function statusClass(index: number, item: SelectOption) {
    const isCurrent = index === currentStatusIndex.value && item.value !== failureStage.value;
    return {
      'done': isDone(index, item),
      'current': isCurrent && !isRollbackJump.value,
      'rollback-current': isCurrent && isRollbackJump.value,
      'error': currentStatus.value === failureStage.value && item.value === failureStage.value,
      'skipped': isSkipped(index),
      'rolled-back': isRolledBack(index),
      'cursor-pointer': !isDisabledStage(item.value as string),
    };
  }

  function changeStage(stage: string) {
    if (isDisabledStage(stage)) return;
    emit('change', stage);
  }
</script>

<style scoped lang="less">
  .crm-workflow-scroll {
    container-type: inline-size;
    overflow: hidden;
    border-radius: var(--border-radius-medium);
    background: var(--text-n9);
  }

  .crm-workflow-step {
    padding: 12px 24px 6px;
    gap: 24px;
    @apply flex;
    .crm-workflow-item {
      gap: 16px;
      @apply flex flex-nowrap items-center;
      .crm-workflow-item-status {
        width: 24px;
        height: 24px;
        line-height: 24px;
        font-size: 16px;
        border: 1px solid var(--text-n4);
        border-radius: 50%;
        color: var(--text-n4);
        @apply flex flex-shrink-0 items-center justify-center font-semibold;
        &.current {
          border-color: var(--primary-8);
          color: var(--text-n10);
          background: var(--primary-8);
        }
        &.done {
          border-color: var(--primary-8);
          color: var(--primary-8);
        }
        &.error {
          border-color: var(--error-red);
          color: var(--error-red);
        }
        &.skipped {
          border-style: dashed;
          border-color: var(--text-n5);
          color: var(--text-n5);
        }
        &.rollback-current {
          border-color: var(--warning-yellow);
          color: var(--text-n10);
          background: var(--warning-yellow);
        }
        &.rolled-back {
          border-style: dashed;
          border-color: var(--warning-yellow);
          color: var(--warning-0);
        }
      }
      .crm-workflow-item-name {
        font-size: 16px;
        color: var(--text-n4);
        @apply break-keep font-medium;
        &.current {
          color: var(--primary-8);
          @apply font-medium;
        }
        &.done {
          border-color: var(--primary-8);
          color: var(--text-n1);
          @apply font-normal;
        }
        &.error {
          color: var(--error-red);
          @apply font-medium;
        }
        &.skipped {
          color: var(--text-n5);
          @apply font-normal;
        }
        &.rollback-current {
          color: var(--warning-0);
          @apply font-medium;
        }
        &.rolled-back {
          color: var(--warning-0);
          @apply font-normal;
        }
        .crm-workflow-item-not-reached {
          margin-left: 4px;
          font-size: 14px;
          font-weight: 400;
          color: var(--text-n5);
        }
      }
      .crm-workflow-item-line {
        width: auto;
        min-width: 18px;
        height: 2px;
        background: var(--text-n7);

        @apply flex-1;
        &.in-progress {
          background: var(--primary-8);
        }
        &.dashed {
          background: repeating-linear-gradient(
            to right,
            var(--text-n6) 0,
            var(--text-n6) 4px,
            transparent 4px,
            transparent 8px
          );
        }
      }
      &:first-child {
        .crm-workflow-item-line {
          width: 50px;
        }
      }
    }
  }

  .crm-workflow-legend {
    @apply flex flex-wrap items-center justify-start;
    position: sticky;
    left: 0;
    width: 100cqi;
    gap: 4px 16px;
    padding: 0 24px 12px;
    color: var(--text-n4);
    font-size: 12px;
    line-height: 18px;

    span {
      @apply flex items-center;
      gap: 4px;
      &::before {
        content: '';
        width: 8px;
        height: 8px;
        border-radius: 50%;
      }
    }
    .current::before {
      background: var(--primary-8);
    }
    .rollback-current::before {
      background: var(--warning-yellow);
    }
    .not-reached::before {
      background: var(--text-n6);
    }
    .skipped::before {
      border: 1px dashed var(--text-n5);
    }
    .rolled-back::before {
      border: 1px dashed var(--warning-yellow);
    }
  }
</style>
