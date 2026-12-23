<template>
  <CrmPageWrapper :title="sourceName || ''" :footer-visible="approvalActionPermission.showActions">
    <van-tabs v-model:active="activeName" border class="approval-tabs">
      <van-tab v-for="tab of tabList" :key="tab.name" :name="tab.name">
        <template #title>
          <div class="text-[16px]" :class="activeName === tab.name ? 'text-[var(--primary-8)]' : ''">
            {{ tab.title }}
          </div>
        </template>
        <div v-if="tab.name === 'detail'" class="relative h-full overflow-auto bg-[var(--text-n9)] py-[16px]">
          <CrmDescription
            :description="renderDescriptions"
            :source-id="sourceId"
            :approval-task-id="route.query.taskId?.toString()"
            readonly
          >
            <template #approvalStatus>
              <ApprovalStatus v-if="approvalInfo" :status="approvalInfo?.approvalStatus" />
            </template>
            <template #quotationStatus="{ item }">
              <CrmTag :tag="item.value ? t('common.voided') : t('common.normal')" />
            </template>
          </CrmDescription>
        </div>
        <div v-else-if="tab.name === 'record'" class="flex h-full bg-[var(--text-n9)] p-[16px]">
          <div class="flex h-full min-h-0 w-full flex-col gap-[12px]">
            <div class="min-h-0 flex-1">
              <CrmApprovalLine
                :comment-mention-id="route.query.commentMentionId?.toString()"
                :resource-id="sourceId"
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
        </div>
        <CrmChangeRecord
          v-else-if="tab.name === 'changeRecord'"
          :source-id="sourceId"
          :form-key="approvalFormKey"
          :title="tab.title"
          :approval-task-id="route.query.taskId?.toString()"
          :approval-instance-id="route.query.approvalInstanceId?.toString()"
          :comment-mention-id="route.query.commentMentionId?.toString()"
        />
      </van-tab>
    </van-tabs>
    <template #footer>
      <CrmApprovalRecordActions
        :source-id="sourceId"
        :form-key="approvalFormKey"
        :approval-info="approvalInfo"
        :approval-config="approvalConfig"
        :current-approval-node="currentApprovalNode"
        :current-approval-node-index="currentApprovalNodeIndex"
        @refresh="refresh"
        @approval-success="router.back()"
        @delete-approved="router.back()"
        @cancel-success="router.back()"
      />
    </template>
  </CrmPageWrapper>
</template>
<script setup lang="ts">
  import { getApprovalConfigDetail, getApprovalResourceDetail } from '@/api/modules';
  import useUserStore from '@/store/modules/user';
  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { ApprovalFieldPermissionModeEnum, ProcessStatusEnum } from '@lib/shared/enums/process';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { FormConfig } from '@lib/shared/models/system/module';
  import type {
    ApprovalDetail,
    ApprovalFieldPermission,
    ApprovalNode,
    ApprovalProcessDetail,
  } from '@lib/shared/models/system/process';
  import CrmDescription, { type CrmDescriptionItem } from '@/components/pure/crm-description/index.vue';
  import { useRoute } from 'vue-router';
  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import router from '@/router/index.js';
  import ApprovalStatus from '@/components/business/crm-approval/crm-approval-status.vue';
  import CrmApprovalLine from '@/components/business/crm-approval/crm-approval-line.vue';
  import CrmApprovalRecordActions from '@/components/business/crm-approval/crm-approval-record-actions.vue';
  import CrmChangeRecord from '@/components/business/crm-change-record/index.vue';
  import resolveApprovalActionPermission from '@/components/business/crm-approval/approvalActionPermission';

  import { getFormConfigApiMap } from '@cordys/web/src/components/business/crm-form-create/config';

  const { t } = useI18n();
  const userStore = useUserStore();
  const route = useRoute();

  const sourceId = computed(() => route.query.id?.toString() ?? '');
  const routeFormKey = computed(() => route.query.formKey?.toString() as FormDesignKeyEnum);
  const customFormId = computed(() => route.query.customFormId?.toString());
  const approvalFormKey = computed(() => {
    switch (routeFormKey.value) {
      case FormDesignKeyEnum.LEAD_POOL:
        return FormDesignKeyEnum.LEAD;
      case FormDesignKeyEnum.CUSTOMER_OPEN_SEA:
        return FormDesignKeyEnum.CUSTOMER;
      case FormDesignKeyEnum.CUSTOM_FORM:
        return customFormId.value || '';
      default:
        return routeFormKey.value.replace('Snapshot', '');
    }
  });

  const { sourceName, descriptions, detail, formConfig, initFormConfig, initFormDescription } = useFormCreateApi({
    formKey: routeFormKey.value,
    sourceId,
    needInitDetail: true,
    otherSaveParams: {
      approvalTaskId: route.query.taskId,
      commentMentionId: route.query.commentMentionId?.toString(),
    },
    customFormId,
  });

  const detailTabFormConfig = ref<FormConfig>();
  const changeRecordTab = computed(() => {
    // 自定义表单使用动态表单 ID，详情读取成功后复用已加载的标签配置。
    const config =
      routeFormKey.value === FormDesignKeyEnum.CUSTOM_FORM &&
      (route.query.taskId || route.query.commentMentionId || route.query.approvalInstanceId) &&
      detail.value.id === sourceId.value
        ? formConfig.value
        : detailTabFormConfig.value;
    return config?.detailTabs?.find((tab) => tab.internalKey === 'CHANGE_LOG' && tab.enable);
  });
  const tabList = computed(() => [
    {
      name: 'detail',
      title: t('common.detail'),
    },
    {
      name: 'record',
      title: t('workbench.approval.record'),
    },
    ...(changeRecordTab.value
      ? [
          {
            name: 'changeRecord',
            title: changeRecordTab.value.name || t('common.changeRecord'),
          },
        ]
      : []),
  ]);
  const activeName = ref('detail');

  const approvalInfo = ref<ApprovalDetail>();
  const approvalConfig = ref<ApprovalProcessDetail>(); // 审批配置详情

  async function initApprovalConfig() {
    try {
      if (approvalFormKey.value) {
        approvalConfig.value = await getApprovalConfigDetail(approvalFormKey.value);
      }
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  async function initDetailTabConfig() {
    const api = getFormConfigApiMap[approvalFormKey.value as FormDesignKeyEnum];
    if (!api) return;
    try {
      const config = await api();
      detailTabFormConfig.value = config.formProp;
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  const currentApprovalNode = ref<ApprovalNode>();
  const currentApprovalNodeIndex = ref(0);
  const approvalActionPermission = computed(() =>
    resolveApprovalActionPermission({
      approvalInfo: approvalInfo.value,
      approvalConfig: approvalConfig.value,
      currentApprovalNode: currentApprovalNode.value,
      currentApprovalNodeIndex: currentApprovalNodeIndex.value,
      userId: userStore.userInfo.id,
    })
  );
  const currentTaskNode = computed(() => {
    if (!currentApprovalNode.value) {
      return undefined;
    }
    return currentApprovalNode.value.taskNodes?.find(
      (e) => e.approvalStatus === ProcessStatusEnum.APPROVING && e.approverId === userStore.userInfo.id
    );
  });
  // 只有当前审批中的人才展示编辑权限，其他节点展示只读权限
  const filedPermission = computed(() => {
    if (currentTaskNode.value && approvalInfo.value?.currentNodeFieldPermissions) {
      return (JSON.parse(approvalInfo.value?.currentNodeFieldPermissions || '[]') as ApprovalFieldPermission[]) || [];
    }
    return [];
  });
  const hiddenFieldByPermission = computed(
    () =>
      filedPermission.value
        ?.filter((e) => e.permissionType === ApprovalFieldPermissionModeEnum.HIDDEN)
        .map((e) => e.fieldId) || []
  );

  const renderDescriptions = computed(
    () =>
      [
        {
          label: t('workbench.approvalStatus'),
          value: approvalInfo.value?.approvalStatus,
          valueSlotName: 'approvalStatus',
        },
        route.query.formKey === FormDesignKeyEnum.OPPORTUNITY_QUOTATION_SNAPSHOT
          ? {
              label: t('workbench.quotationStatus'),
              value: detail.value.invalid,
              valueSlotName: 'quotationStatus',
            }
          : null,
        ...descriptions.value.filter((e) => e.fieldInfo && !hiddenFieldByPermission.value?.includes(e.fieldInfo.id)),
      ].filter(Boolean) as CrmDescriptionItem[]
  );

  const noApproval = ref(false);

  async function initApprovalDetail() {
    try {
      approvalInfo.value = await getApprovalResourceDetail(
        route.query.id?.toString() || '',
        route.query.commentMentionId?.toString()
      );
      if (!approvalInfo.value) {
        noApproval.value = true;
      }
      currentApprovalNodeIndex.value = approvalInfo.value?.nodes.findIndex(
        (node) => node.nodeId === approvalInfo.value?.currentNodeId
      );
      currentApprovalNode.value = approvalInfo.value?.nodes[currentApprovalNodeIndex.value];
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  function refresh() {
    initApprovalConfig();
    initDetailTabConfig();
    initFormDescription();
    initApprovalDetail();
  }

  onBeforeMount(async () => {
    initApprovalConfig();
    await initFormConfig();
    await initDetailTabConfig();
    initFormDescription();
    initApprovalDetail();
  });
</script>
<style lang="less" scoped>
  .approval-tabs {
    @apply h-full;
    :deep(.van-tabs__content) {
      height: calc(100% - var(--van-tabs-line-height));
      .van-tab__panel {
        @apply h-full;
      }
    }
  }
</style>
