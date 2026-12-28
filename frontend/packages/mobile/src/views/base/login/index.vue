<template>
  <div class="flex h-full flex-col overflow-hidden">
    <div class="login-wrapper w-full">
      <div class="login-title text-[28px] font-semibold text-[var(--text-n1)]">{{ t('login.form.title') }}</div>
    </div>
    <div v-if="!passwordChangeRequired" class="flex-1">
      <van-form ref="formRef" required class="crm-form">
        <van-cell-group inset>
          <van-field
            v-model="userInfo.username"
            :required="false"
            name="username"
            :label="t('login.form.username')"
            :placeholder="t('login.form.userName.placeholderOther')"
            :rules="[{ required: true, message: t('login.form.userName.errMsg') }]"
            class="!p-[16px] !text-[16px]"
          />
          <van-field
            v-model="userInfo.password"
            name="password"
            :required="false"
            :type="visible ? undefined : 'password'"
            :label="t('login.form.password')"
            :placeholder="t('login.form.password.placeholder')"
            :rules="[{ required: true, message: t('login.form.password.errMsg') }]"
            class="!p-[16px] !text-[16px]"
          >
            <template #button>
              <CrmIcon
                :name="visible ? 'iconicon_browse' : 'iconicon_browse_off'"
                width="24px"
                height="24px"
                color="var(--text-n4)"
                @click="handleToggleVisible"
              />
            </template>
          </van-field>
        </van-cell-group>
      </van-form>
      <div class="p-[16px]">
        <van-button block type="primary" :loading="loading" native-type="submit" @click="login">
          {{ t('login.form.login') }}
        </van-button>
      </div>
    </div>
    <van-dialog
      v-else
      :show="true"
      :title="t('mine.changePassword')"
      :close-on-popstate="false"
      show-cancel-button
      :cancel-button-text="t('login.form.logout')"
      :confirm-button-text="t('common.save')"
      :before-close="closePasswordDialog"
    >
      <p class="px-[16px] pb-[8px] pt-[12px]">{{ t('mine.changePasswordTip') }}</p>
      <PasswordForm ref="passwordFormRef" />
    </van-dialog>
  </div>
</template>

<script setup lang="ts">
  import { ref } from 'vue';
  import { useRouter } from 'vue-router';
  import { FormInstance, showToast } from 'vant';

  import { useI18n } from '@lib/shared/hooks/useI18n';
  import {
    clearToken,
    getLoginType,
    hasToken,
    isLoginExpires,
    setLoginExpires,
    setLoginType,
  } from '@lib/shared/method/auth';
  import { encrypted } from '@lib/shared/method/index';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import PasswordForm from '@/views/mine/components/passwordForm.vue';

  import useAppStore from '@/store/modules/app';
  import useLicenseStore from '@/store/modules/setting/license';
  import useUserStore from '@/store/modules/user';

  import { AppRouteEnum } from '@/enums/routeEnum';

  const router = useRouter();

  const appStore = useAppStore();
  const licenseStore = useLicenseStore();
  const userStore = useUserStore();
  const passwordChangeRequired = computed(() => userStore.userInfo.defaultPwd && hasToken());

  const { t } = useI18n();

  const userInfo = ref<{
    authenticate: string;
    username: string;
    password: string;
  }>({
    authenticate: getLoginType() || 'LOCAL',
    username: '',
    password: '',
  });

  const visible = ref(false);
  function handleToggleVisible() {
    visible.value = !visible.value;
  }
  const formRef = ref<FormInstance>();
  const passwordFormRef = ref<InstanceType<typeof PasswordForm>>();
  const loading = ref(false);
  const closingPasswordDialog = ref(false);

  async function logout() {
    try {
      await userStore.logout(true);
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log('logout error', error);
    }
  }

  async function closePasswordDialog(action: string) {
    if (closingPasswordDialog.value) return false;
    closingPasswordDialog.value = true;
    try {
      if (action === 'confirm') {
        if (!passwordFormRef.value) return false;
        await passwordFormRef.value.submit();
        showToast(t('common.updateSuccess'));
      }
      await logout();
      return true;
    } catch {
      return false;
    } finally {
      closingPasswordDialog.value = false;
    }
  }

  async function login() {
    try {
      await formRef.value?.validate();
      loading.value = true;
      await logout();

      await userStore.login({
        username: encrypted(userInfo.value.username) || '',
        password: encrypted(userInfo.value.password) || '',
        authenticate: userInfo.value.authenticate,
        platform: 'MOBILE',
      });
      setLoginExpires();
      setLoginType(userInfo.value.authenticate);
      userInfo.value.password = '';
      if (userStore.userInfo.defaultPwd) return;

      await licenseStore.getValidateLicense();
      router.replace({
        name: AppRouteEnum.WORKBENCH,
      });
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    } finally {
      loading.value = false;
    }
  }

  onMounted(() => {
    appStore.initPublicKey();
    try {
      if (isLoginExpires()) {
        clearToken();
      }
    } catch (e) {
      // eslint-disable-next-line no-console
      console.log(e);
    }
  });
</script>

<style scoped lang="less">
  .login-wrapper {
    padding: 16px 16px 0 20px;
    height: 150px;
    background-image: url('/images/login_bg.png');
    @apply relative w-full bg-cover bg-no-repeat;
    .login-title {
      bottom: 16px;
      @apply absolute;
    }
  }
</style>
