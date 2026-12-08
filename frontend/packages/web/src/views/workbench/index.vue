<template>
  <!-- 先不上 -->
  <!-- <CrmCard hide-footer auto-height class="mb-[16px]">
    <div class="flex gap-[16px]">
      <CrmTab v-model:active-tab="activeTab" no-content :tab-list="tabList" type="segment" class="w-fit" />
      <n-date-picker v-if="activeTab === 'custom'" v-model:value="rangeTime" type="datetimerange" class="w-[360px]" />
    </div>
  </CrmCard> -->
  <div class="flex h-full flex-col overflow-hidden">
    <n-alert
      v-if="useStore.userInfo.defaultPwd"
      type="warning"
      closable
      class="mb-[16px]"
      @after-leave="showAlert = false"
    >
      <span>{{ t('system.personal.changePasswordTip') }}</span>
      <n-button class="ml-[8px]" text type="primary" size="small" @click="changePassword">
        <div class="text-[14px]"> {{ t('system.personal.changePassword') }}</div>
      </n-button>
    </n-alert>
    <n-scrollbar x-scrollable content-style="min-width: 1000px;height: 100%;width: 100%">
      <div class="workbench-card" :style="{ height: `calc(100vh - ${!showAlert ? 88 : 154}px)` }">
        <dataOverviewIndex />
        <div class="flex h-full w-full">
          <div class="flex h-full w-[calc(100%-416px)] flex-col gap-[16px] overflow-hidden">
            <QuickAccess @refresh="refresh" />
            <CrmCard hide-footer no-content-padding class="calc(100%-80px) overflow-hidden">
              <div class="title p-[24px_24px_0] pb-[16px]">
                <div class="title-name">{{ t('system.personal.plan') }}</div>
                <div class="title-right" @click="showPersonalInfo = true">{{ t('common.ViewMore') }}</div>
              </div>
              <FollowDetail
                :refresh-key="refreshKey"
                active-type="followPlan"
                wrapper-class="h-[calc(100%-63px)] !p-[0_24px_24px] !pr-[20px] workbench-follow-up-list overflow-hidden"
                virtual-scroll-height="100%"
                follow-api-key="myPlan"
                source-id="NULL"
                :any-permission="['CUSTOMER_MANAGEMENT:READ', 'OPPORTUNITY_MANAGEMENT:READ', 'CLUE_MANAGEMENT:READ']"
              />
            </CrmCard>
          </div>
          <div class="ml-[16px] flex h-full w-[400px] flex-col justify-between overflow-hidden">
            <CrmCard hide-footer no-content-padding auto-height class="w-full">
              <div class="max-h-[352px] p-[24px]">
                <div class="title !mb-[16px]">
                  <div class="title-name">{{ t('workbench.dataOverview.myTasks') }}</div>
                </div>
                <div class="grid grid-cols-2 gap-[8px_16px]">
                  <div class="task-item" @click="openTaskDrawer(ApprovalListTypeEnum.PENDING)">
                    <div class="task-icon bg-[var(--info-blue)]">
                      <CrmIcon type="iconicon_contract" :size="16" color="var(--text-n10)" />
                    </div>
                    <div class="flex flex-1 items-center justify-between">
                      {{ t('workbench.dataOverview.pendingApproval') }}
                      <div class="font-semibold text-[var(--primary-8)]">{{ pendingApprovalCount }}</div>
                    </div>
                  </div>
                  <div class="task-item" @click="openTaskDrawer(ApprovalListTypeEnum.MENTIONED)">
                    <div class="task-icon bg-[var(--success-green)]">
                      <CrmIcon type="iconicon_at_outlined" :size="16" color="var(--text-n10)" />
                    </div>
                    {{ t('workbench.dataOverview.mentionedMe') }}
                  </div>
                  <div class="task-item" @click="openTaskDrawer(ApprovalListTypeEnum.INITIATED)">
                    <div class="task-icon bg-[var(--primary-8)]">
                      <CrmIcon type="iconicon_add" :size="16" color="var(--text-n10)" />
                    </div>
                    {{ t('workbench.dataOverview.initiatedByMe') }}
                  </div>
                  <div class="task-item" @click="openTaskDrawer(ApprovalListTypeEnum.COPIED)">
                    <div class="task-icon bg-[var(--warning-yellow)]">
                      <CrmIcon type="iconicon_send" :size="16" color="var(--text-n10)" />
                    </div>
                    <div class="flex flex-1 items-center justify-between">
                      {{ t('workbench.dataOverview.copiedToMe') }}
                    </div>
                  </div>
                </div>
              </div>
            </CrmCard>
            <CrmCard hide-footer no-content-padding class="mt-[16px] flex-1 overflow-hidden">
              <div class="h-full overflow-hidden p-[24px_20px_24px_24px]">
                <div class="title !mb-[8px]">
                  <div class="title-name">{{ t('system.message.notify') }}</div>
                  <div class="title-right" @click="showMessageDrawer = true">
                    {{ t('common.ViewMore') }}
                  </div>
                </div>
                <CrmMessageList
                  ref="messageListRef"
                  :message-list="messageList"
                  virtual-scroll-height="calc(100% - 30px)"
                  key-field="id"
                />
              </div>
            </CrmCard>
          </div>
          <PersonalInfoDrawer v-model:visible="showPersonalInfo" v-model:active-tab-value="personalTab" />
          <MessageDrawer v-model:show="showMessageDrawer" />
        </div>
      </div>
    </n-scrollbar>

    <EditPasswordModal v-model:show="showEditPasswordModal" />
  </div>
  <CrmTaskDrawer v-model:show="showTaskDrawer" :type="activeTaskType" :resource-type="activeTaskResourceType" />
</template>

<script setup lang="ts">
  // import { NDatePicker } from 'naive-ui';
  import { useRoute } from 'vue-router';
  import { NAlert, NButton, NScrollbar } from 'naive-ui';

  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { ApprovalListTypeEnum } from '@lib/shared/enums/process';
  import { PersonalEnum } from '@lib/shared/enums/systemEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmCard from '@/components/pure/crm-card/index.vue';
  // import CrmTab from '@/components/pure/crm-tab/index.vue';
  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import FollowDetail from '@/components/business/crm-follow-detail/index.vue';
  import CrmMessageList from '@/components/business/crm-message-list/index.vue';
  import CrmTaskDrawer from '@/components/business/crm-task-drawer/index.vue';
  import dataOverviewIndex from './components/dataOverviewIndex.vue';
  import QuickAccess from './components/quickAccess.vue';
  import EditPasswordModal from '@/views/system/business/components/editPasswordModal.vue';
  import PersonalInfoDrawer from '@/views/system/business/components/personalInfoDrawer.vue';
  import MessageDrawer from '@/views/system/message/components/messageDrawer.vue';

  import { quickAccessList } from '@/config/workbench';
  import { useAppStore, useUserStore } from '@/store';
  import { hasAnyPermission } from '@/utils/permission';

  const { t } = useI18n();
  const route = useRoute();
  const appStore = useAppStore();
  const useStore = useUserStore();

  const showAlert = ref(useStore.userInfo.defaultPwd);
  const showEditPasswordModal = ref<boolean>(false);
  function changePassword() {
    showEditPasswordModal.value = true;
  }

  // 先不上
  // const activeTab = ref('3');
  // const tabList = [
  //   {
  //     name: '3',
  //     tab: t('workbench.nearlyThreeDays'),
  //   },
  //   {
  //     name: '7',
  //     tab: t('workbench.nearlySevenDays'),
  //   },
  //   {
  //     name: '30',
  //     tab: t('workbench.lastOneMonth'),
  //   },
  //   {
  //     name: 'custom',
  //     tab: t('common.custom'),
  //   },
  // ];
  // const rangeTime = ref<[number, number]>();

  const quickAccessPermissionList = computed(() => quickAccessList.flatMap((item) => item.permission));

  // 计划
  const showPersonalInfo = ref<boolean>(false);
  const personalTab = ref(PersonalEnum.MY_PLAN);

  const refreshKey = ref(0);

  watch(
    () => showPersonalInfo.value,
    (val) => {
      if (!val) {
        refreshKey.value += 1;
      }
    }
  );

  function refresh(key: FormDesignKeyEnum) {
    if (key === FormDesignKeyEnum.FOLLOW_PLAN_BUSINESS) {
      refreshKey.value += 1;
    }
  }

  // 待办
  const pendingApprovalCount = computed(() => appStore.todoStatistic.total);
  const showTaskDrawer = ref(false);
  const activeTaskType = ref<ApprovalListTypeEnum>(ApprovalListTypeEnum.PENDING);
  const activeTaskResourceType = ref('');
  function openTaskDrawer(type: ApprovalListTypeEnum, resourceType = '') {
    activeTaskType.value = type;
    activeTaskResourceType.value = resourceType;
    showTaskDrawer.value = true;
  }

  // 消息
  const showMessageDrawer = ref(false);

  const messageList = computed(() => {
    return appStore.messageInfo.notificationDTOList;
  });

  onBeforeMount(() => {
    appStore.initMessage();
    appStore.initTodoStatistic();

    const todoType = Object.values(ApprovalListTypeEnum).find(
      (type) => type === String(route.query.todoType ?? '').toLowerCase()
    );
    if (todoType) {
      openTaskDrawer(todoType, String(route.query.resourceType ?? ''));
    }
  });
</script>

<style lang="less" scoped>
  .title {
    display: flex;
    justify-content: space-between;
    .title-name {
      font-weight: 600;
    }
    .title-right {
      color: var(--text-n4);
      cursor: pointer;
      &:hover {
        color: var(--text-n1);
      }
    }
  }
  .workbench-follow-up-list {
    :deep(.v-vl-visible-items) {
      padding-right: 8px;
    }
  }
  .task-item {
    @apply flex cursor-pointer items-center;

    padding: 8px;
    height: 40px;
    border-radius: var(--border-radius-small);
    background-color: var(--text-n9);
    .task-icon {
      @apply flex items-center justify-center;

      margin-right: 8px;
      width: 24px;
      height: 24px;
      border-radius: 6px;
    }
  }
  :deep(.crm-message-item) {
    padding: 8px 0;
  }
  .workbench-card {
    @apply w-full overflow-auto;
    .crm-scroll-bar();
  }
  :deep(.n-alert__icon) {
    margin-top: 16px;
  }
</style>
