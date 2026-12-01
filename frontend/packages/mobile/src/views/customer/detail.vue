<template>
  <CrmPageWrapper :title="route.query.name?.toString() || ''">
    <template #headerRight>
      <div
        v-if="collaborators.length"
        class="flex cursor-pointer items-center -space-x-[6px]"
        @click="activeTab = 'collaborator'"
      >
        <div
          class="customer-owner-avatar relative z-[1] flex h-[24px] w-[24px] items-center justify-center rounded-full border border-[var(--primary-8)] bg-[var(--text-n10)]"
          :style="{ zIndex: displayedCollaborators.length + 1 }"
        >
          <CrmAvatar :avatar="detail.ownerAvatar ?? undefined" :size="22" :text="ownerName" />
          <span
            class="absolute -right-[4px] -top-[1px] flex h-[10px] w-[10px] items-center justify-center rounded-full bg-[var(--primary-8)]"
          >
            <CrmIcon name="iconicon_crown1" width="8px" height="8px" color="var(--text-n10)" />
          </span>
        </div>
        <div
          v-for="(person, index) in displayedCollaborators"
          :key="person.id"
          class="relative flex h-[24px] w-[24px] items-center justify-center rounded-full border border-[var(--text-n10)] bg-[var(--text-n10)]"
          :style="{ zIndex: displayedCollaborators.length - index }"
        >
          <CrmAvatar
            :avatar="person.avatar ?? undefined"
            :size="22"
            :text="person.userName"
            class="!bg-[var(--text-n5)] text-white"
          />
        </div>
        <div
          v-if="hiddenCollaboratorCount"
          class="relative flex h-[24px] w-[24px] items-center justify-center rounded-full border border-[var(--text-n10)] bg-[var(--text-n10)]"
          :style="{ zIndex: displayedCollaborators.length + 1 }"
        >
          <van-image round :width="22" :height="22" src="no-res" class="!bg-[var(--text-n5)] text-white">
            <template #error>
              <div class="text-[10px]">+{{ hiddenCollaboratorCount }}</div>
            </template>
          </van-image>
        </div>
      </div>
    </template>
    <van-tabs v-model:active="activeTab" border :ellipsis="false" class="detail-tabs">
      <van-tab v-for="tab of tabList" :key="tab.name" :name="tab.name">
        <template #title>
          <div class="text-[16px]" :class="activeTab === tab.name ? 'text-[var(--primary-8)]' : ''">
            {{ tab.title }}
          </div>
        </template>
        <div v-if="tab.name === 'info'" class="relative h-full overflow-auto bg-[var(--text-n9)] pt-[16px]">
          <CrmDescription
            :description="renderDescriptions"
            :source-id="sourceId"
            :readonly="!showEditButton"
            @delete-file="removeAttachment"
          >
            <template #approvalStatus>
              <ApprovalStatus :status="approvalStatus" />
            </template>
          </CrmDescription>
        </div>
        <CrmContactList
          v-else-if="tab.name === 'contact'"
          :source-id="route.query.id?.toString()"
          :customer-name="route.query.name?.toString()"
          :form-key="FormDesignKeyEnum.CUSTOMER_CONTACT"
          :readonly="!hasAnyPermission(['CUSTOMER_MANAGEMENT:UPDATE'])"
          :hide-create="collaborationReadonly"
          @data-changed="refreshDetail"
        />
        <CrmFollowRecordList
          v-else-if="tab.name === 'record'"
          ref="recordListRef"
          :source-id="sourceId"
          :type="FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER"
          :initial-source-name="sourceName"
          :hide-create="collaborationReadonly"
          @data-changed="refreshDetail"
        />
        <CrmFollowPlanList
          v-else-if="tab.name === 'plan'"
          ref="planListRef"
          :source-id="sourceId"
          :type="FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER"
          :initial-source-name="sourceName"
          :hide-create="collaborationReadonly"
          @data-changed="refreshDetail"
        />
        <relation
          v-else-if="tab.name === 'relation'"
          ref="relationListRef"
          :source-id="sourceId"
          :readonly="!hasAnyPermission(['CUSTOMER_MANAGEMENT:UPDATE']) || customerReadonly"
        />
        <collaborator
          v-else-if="tab.name === 'collaborator'"
          ref="collaboratorListRef"
          :source-id="sourceId"
          :readonly="customerReadonly"
          :owner-id="detail.owner"
        />
        <CrmChangeRecord
          v-else-if="tab.name === 'changeRecord'"
          :source-id="sourceId"
          :form-key="FormDesignKeyEnum.CUSTOMER"
          :title="tab.title"
        />
        <div v-else-if="tab.name === 'approval'" class="flex h-full bg-[var(--text-n9)] p-[16px]">
          <div class="flex h-full min-h-0 w-full flex-col gap-[12px]">
            <CrmApprovalLine
              :resource-id="sourceId"
              :refresh-key="approvalHistoryRefreshKey"
              class="min-h-0 flex-1"
              :nodes="approvalInfo?.nodes || []"
              :submitter="{
                submitAvatar: approvalInfo?.submitAvatar,
                submitter: approvalInfo?.submitter,
                submitTime: approvalInfo?.submitTime,
                submitterId: approvalInfo?.submitterId,
                comment: approvalInfo?.comment,
                resubmitNodeInvalid: approvalInfo?.resubmitNodeInvalid,
              }"
              :currentApprovalNode="currentApprovalNode"
              :currentApprovalNodeIndex="currentApprovalNodeIndex"
              :finally-result="approvalInfo?.approvalStatus"
              :approval-id="approvalInfo?.id"
              :comment-count="approvalInfo?.commentCount"
              :commentable="approvalInfo?.commentable"
            />
          </div>
        </div>
        <CrmHeaderList v-else :source-id="sourceId" :load-list-api="getCustomerHeaderList" />
      </van-tab>
    </van-tabs>
    <template v-if="showFooterActions" #footer>
      <CrmApprovalRecordActions
        v-if="showApprovalActions"
        v-slot="{ actions: approvalActions, handleSelect: handleApprovalAction }"
        hide-actions
        :source-id="sourceId"
        :form-key="FormDesignKeyEnum.CUSTOMER"
        :approval-info="approvalInfo"
        :current-approval-node="currentApprovalNode"
        :current-approval-node-index="currentApprovalNodeIndex"
        @refresh="refreshDetail"
        @delete-approved="router.back()"
      >
        <CrmActionButtons
          :actions="getFooterActions(approvalActions)"
          @select="
            (key) => {
              handleMoreSelect(key);
              handleApprovalAction(key);
            }
          "
        />
      </CrmApprovalRecordActions>
      <CrmActionButtons
        v-else-if="showDetailActions"
        :show-edit-button="showEditButton"
        :actions="operationActions"
        @select="handleMoreSelect"
      />
    </template>
  </CrmPageWrapper>
</template>

<script setup lang="ts">
  import { useRoute, useRouter } from 'vue-router';
  import { showConfirmDialog, showSuccessToast } from 'vant';

  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { ProcessStatusEnum } from '@lib/shared/enums/process';
  import { ReasonTypeEnum } from '@lib/shared/enums/moduleEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { ApprovalDetail, ApprovalNode } from '@lib/shared/models/system/process';

  import CrmDescription from '@/components/pure/crm-description/index.vue';
  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import CrmPageWrapper from '@/components/pure/crm-page-wrapper/index.vue';
  import CrmAvatar from '@/components/business/crm-avatar/index.vue';
  import ApprovalStatus from '@/components/business/crm-approval/crm-approval-status.vue';
  import CrmApprovalLine from '@/components/business/crm-approval/crm-approval-line.vue';
  import CrmApprovalRecordActions from '@/components/business/crm-approval/crm-approval-record-actions.vue';
  import CrmActionButtons, { CrmActionButtonsItem } from '@/components/business/crm-action-buttons/index.vue';
  import CrmContactList from '@/components/business/crm-contact-list/index.vue';
  import CrmFollowPlanList from '@/components/business/crm-follow-list/followPlan.vue';
  import CrmFollowRecordList from '@/components/business/crm-follow-list/followRecord.vue';
  import CrmHeaderList from '@/components/business/crm-header-list/index.vue';
  import CrmChangeRecord from '@/components/business/crm-change-record/index.vue';
  import collaborator from './components/collaborator.vue';
  import relation from './components/relation.vue';

  import { deleteCustomer, getApprovalResourceDetail, getCustomerHeaderList } from '@/api/modules';
  import { clearApprovalConfigCache } from '@/hooks/useApprovalConfigCache';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import useCustomerCollaborators from '@/hooks/useCustomerCollaborators';
  import useUserStore from '@/store/modules/user';
  import { hasAnyPermission } from '@/utils/permission';

  import { ClueRouteEnum, CommonRouteEnum, CustomerRouteEnum } from '@/enums/routeEnum';

  defineOptions({
    name: CustomerRouteEnum.CUSTOMER_DETAIL,
  });
  const route = useRoute();
  const router = useRouter();
  const { t } = useI18n();
  const userStore = useUserStore();

  const sourceId = computed(() => route.query.id?.toString() ?? '');
  const {
    collaborators,
    refresh: refreshCollaborators,
    clear: clearCollaborators,
  } = useCustomerCollaborators(sourceId);
  const {
    sourceName,
    descriptions,
    collaborationType,
    detail,
    formConfig,
    initFormConfig,
    initFormDescription,
    removeAttachment,
  } = useFormCreateApi({
    formKey: FormDesignKeyEnum.CUSTOMER,
    sourceId,
    needInitDetail: true,
  });
  const ownerName = computed(() => (detail.value as { ownerName?: string }).ownerName || '');
  const displayedCollaborators = computed(() => collaborators.value.slice(0, 1));
  const hiddenCollaboratorCount = computed(() => collaborators.value.length - displayedCollaborators.value.length);
  const changeRecordTab = computed(() =>
    formConfig.value.detailTabs?.find((tab) => tab.internalKey === 'CHANGE_LOG' && tab.enable)
  );
  const { reviewByResourceId, revokeByResourceId } = useApprovalResourceAction({
    formKey: FormDesignKeyEnum.CUSTOMER,
  });
  const approvalHistoryRefreshKey = ref(0);
  const refreshDetail = async () => {
    await initFormDescription();
    await initApprovalDetail();
    approvalHistoryRefreshKey.value += 1;
  };
  const { resolveRowActions, hasApprovalScopedPermission, initApprovalPermission, deleteExecute, showApprovalStatus } =
    useApprovalOperation({
      formType: FormDesignKeyEnum.CUSTOMER,
      onReview: (row) => reviewByResourceId(row.id, { onSuccess: refreshDetail }),
      onRevoke: (row) => revokeByResourceId(row.id, { onSuccess: refreshDetail }),
    });

  const activeTab = ref('info');
  const tabList = computed(() => {
    const fullTabList = [
      {
        name: 'info',
        title: t('customer.info'),
      },
      {
        name: 'contact',
        title: t('menu.contact'),
      },
      {
        name: 'record',
        title: t('common.record'),
      },
      {
        name: 'plan',
        title: t('common.plan'),
      },
      {
        name: 'header',
        title: t('customer.headerRecord'),
      },
      {
        name: 'relation',
        title: t('customer.relation'),
      },
      {
        name: 'collaborator',
        title: t('customer.collaborator'),
      },
      ...(approvalInfo.value
        ? [
            {
              name: 'approval',
              title: t('workbench.approval.record'),
            },
          ]
        : []),
      ...(changeRecordTab.value
        ? [
            {
              name: 'changeRecord',
              title: changeRecordTab.value.name || t('common.changeRecord'),
            },
          ]
        : []),
    ];
    if (collaborationType.value) {
      return fullTabList.filter(
        (item) =>
          (item.name !== 'record' || hasAnyPermission(['FOLLOW_RECORD:READ'])) &&
          (item.name !== 'plan' || hasAnyPermission(['FOLLOW_PLAN:READ']))
      );
    }
    return fullTabList.filter(
      (item) =>
        (item.name !== 'record' || hasAnyPermission(['FOLLOW_RECORD:READ'])) &&
        (item.name !== 'plan' || hasAnyPermission(['FOLLOW_PLAN:READ']))
    );
  });

  const actions = ref<CrmActionButtonsItem[]>([
    {
      key: 'moveToPool',
      text: t('customer.moveToOpenSea'),
      permission: ['CUSTOMER_MANAGEMENT:RECYCLE'],
    },
    {
      key: 'transfer',
      text: t('common.transfer'),
      permission: ['CUSTOMER_MANAGEMENT:TRANSFER'],
    },
    {
      key: 'delete',
      text: t('common.delete'),
      color: 'var(--error-red)',
      permission: ['CUSTOMER_MANAGEMENT:DELETE'],
    },
  ]);
  const approvalStatus = computed(() => approvalInfo.value?.approvalStatus ?? detail.value.approvalStatus);
  const renderDescriptions = computed(() => {
    const approvalStatusDescription = showApprovalStatus.value
      ? [
          {
            label: t('workbench.approvalStatus'),
            value: approvalStatus.value,
            valueSlotName: 'approvalStatus',
          },
        ]
      : [];

    return [...approvalStatusDescription, ...descriptions.value];
  });
  const collaborationReadonly = computed(
    () =>
      collaborationType.value === 'READ_ONLY' ||
      collaborators.value.some(
        (member) => member.userId === userStore.userInfo.id && member.collaborationType === 'READ_ONLY'
      )
  );
  const customerReadonly = computed(
    () =>
      collaborationType.value === 'COLLABORATION' ||
      collaborators.value.some(
        (member) => member.userId === userStore.userInfo.id && member.collaborationType === 'COLLABORATION'
      ) ||
      collaborationReadonly.value
  );
  const showEditButton = computed(
    () => !customerReadonly.value && hasApprovalScopedPermission(detail.value, ['CUSTOMER_MANAGEMENT:UPDATE'])
  );
  const operationActions = computed(() =>
    customerReadonly.value ? [] : resolveRowActions(detail.value, actions.value)
  );
  const showDetailActions = computed(() => Boolean(showEditButton.value || operationActions.value.length));
  const showApprovalActions = computed(
    () => !customerReadonly.value && approvalInfo.value?.approvalStatus === ProcessStatusEnum.APPROVING
  );
  const showFooterActions = computed(
    () => ['info', 'approval'].includes(activeTab.value) && (showDetailActions.value || showApprovalActions.value)
  );

  function getFooterActions(approvalActions: CrmActionButtonsItem[]) {
    const hasCancelApplyAction = approvalActions.some((action) => action.key === 'cancelApply');
    const detailActions = showDetailActions.value
      ? operationActions.value.filter((action) => action.key !== 'revoke' || !hasCancelApplyAction)
      : [];

    return [
      ...approvalActions,
      ...(showEditButton.value ? [{ key: 'edit', text: t('common.edit') }] : []),
      ...detailActions,
    ];
  }

  function handleEdit(id: string) {
    router.push({
      name: CommonRouteEnum.FORM_CREATE,
      query: {
        id,
        formKey: FormDesignKeyEnum.CUSTOMER,
        needInitDetail: 'Y',
      },
    });
  }

  function handleTransfer(id: string) {
    router.push({
      name: CustomerRouteEnum.CUSTOMER_TRANSFER,
      query: {
        id,
        apiKey: FormDesignKeyEnum.CUSTOMER,
        approved: detail.value.approved ? 'Y' : 'N',
      },
    });
  }

  function handleDelete(id: string) {
    showConfirmDialog({
      title: t('customer.deleteTitle'),
      message: t('customer.deleteTip'),
      confirmButtonText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      confirmButtonColor: 'var(--error-red)',
      beforeClose: async (action) => {
        if (action === 'confirm') {
          try {
            await deleteCustomer(id);
            if (!deleteExecute.value) {
              clearApprovalConfigCache(FormDesignKeyEnum.CUSTOMER);
            }
            showSuccessToast(deleteExecute.value ? t('common.reviewSuccess') : t('common.deleteSuccess'));
            router.back();
            return Promise.resolve(true);
          } catch (error) {
            // eslint-disable-next-line no-console
            console.log(error);
            return Promise.resolve(false);
          }
        } else {
          return Promise.resolve(true);
        }
      },
    });
  }

  function handleMoveToPool() {
    router.push({
      name: ClueRouteEnum.MOVE_TO_POOL,
      query: {
        id: sourceId.value,
        name: sourceName.value,
        reasonKey: ReasonTypeEnum.CUSTOMER_POOL_RS,
      },
    });
  }

  function handleMoreSelect(key: string) {
    switch (key) {
      case 'edit':
        handleEdit(sourceId.value);
        break;
      case 'transfer':
        handleTransfer(sourceId.value);
        break;
      case 'delete':
        handleDelete(sourceId.value);
        break;
      case 'moveToPool':
        handleMoveToPool();
        break;
      case 'review':
        reviewByResourceId(sourceId.value, { onSuccess: refreshDetail });
        break;
      case 'revoke':
        revokeByResourceId(sourceId.value, { onSuccess: refreshDetail });
        break;
      default:
        break;
    }
  }

  const recordListRef = ref<InstanceType<typeof CrmFollowRecordList>[]>();
  const planListRef = ref<InstanceType<typeof CrmFollowPlanList>[]>();
  const relationListRef = ref<InstanceType<typeof relation>[]>();
  const collaboratorListRef = ref<InstanceType<typeof collaborator>[]>();
  const approvalInfo = ref<ApprovalDetail>();
  const currentApprovalNode = ref<ApprovalNode>();
  const currentApprovalNodeIndex = ref(0);

  async function initApprovalDetail() {
    if (
      !sourceId.value ||
      !detail.value.approvalStatus ||
      [ProcessStatusEnum.PENDING, ProcessStatusEnum.NONE].includes(detail.value.approvalStatus)
    ) {
      approvalInfo.value = undefined;
      currentApprovalNode.value = undefined;
      return;
    }

    try {
      approvalInfo.value = await getApprovalResourceDetail(sourceId.value);
      currentApprovalNodeIndex.value =
        approvalInfo.value?.nodes.findIndex((node) => node.nodeId === approvalInfo.value?.currentNodeId) ?? 0;
      currentApprovalNode.value = approvalInfo.value?.nodes[currentApprovalNodeIndex.value];
    } catch (error) {
      approvalInfo.value = undefined;
      currentApprovalNode.value = undefined;
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  onBeforeMount(async () => {
    initApprovalPermission();
    await initFormConfig();
    await refreshDetail();
    await refreshCollaborators();
  });

  onBeforeUnmount(() => {
    clearCollaborators();
  });

  onActivated(() => {
    refreshDetail();
    refreshCollaborators();
    if (activeTab.value === 'record') {
      recordListRef.value?.[0].loadList();
    } else if (activeTab.value === 'plan') {
      planListRef.value?.[0].loadList();
    } else if (activeTab.value === 'relation') {
      relationListRef.value?.[0].initList();
    } else if (activeTab.value === 'collaborator') {
      collaboratorListRef.value?.[0].initList();
    }
  });
</script>

<style lang="less" scoped>
  :deep(.crm-page-content) {
    @apply !overflow-hidden;
  }
  .detail-tabs {
    @apply flex-1 overflow-hidden;
    :deep(.van-hairline--top-bottom) {
      margin-top: -0.5px;
    }
    :deep(.van-tabs__content) {
      height: calc(100% - var(--van-tabs-line-height));
      .van-tab__panel {
        @apply h-full;
      }
    }
  }
  :deep(.customer-owner-avatar .van-image__error) {
    color: var(--text-n10);
    background-color: var(--primary-1);
  }
</style>
