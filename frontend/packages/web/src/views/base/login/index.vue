<template>
  <NScrollbar
    :style="{
      overflow: 'auto',
      width: props.isPreview ? '100%' : '100vw',
      height: props.isPreview ? '100%' : '100vh',
    }"
  >
    <div class="login-page" :style="props.isPreview ? '' : 'min-width: 1200px;'">
      <banner />
      <n-spin :show="appStore.getLoginLoadingStatus" class="flex-1">
        <EditPasswordModal
          v-if="!props.isPreview && userStore.userInfo.defaultPwd && hasToken()"
          :show="true"
          force-change
        />
        <loginForm v-else :is-preview="props.isPreview" />
      </n-spin>
    </div>
  </NScrollbar>
</template>

<script lang="ts" setup>
  import { NScrollbar, NSpin } from 'naive-ui';

  import { hasToken } from '@lib/shared/method/auth';

  import banner from './components/banner.vue';
  import loginForm from './components/login-form.vue';
  import EditPasswordModal from '@/views/system/business/components/editPasswordModal.vue';

  import useAppStore from '@/store/modules/app';
  import useUserStore from '@/store/modules/user';

  const appStore = useAppStore();
  const userStore = useUserStore();

  const props = defineProps<{
    isPreview?: boolean;
  }>();
</script>

<style lang="less" scoped>
  .login-page {
    @apply flex items-center;
  }
</style>
