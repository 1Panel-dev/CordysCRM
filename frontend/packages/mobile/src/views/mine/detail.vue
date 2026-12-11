<template>
  <CrmPageWrapper :title="detailTitle">
    <van-form v-if="isEditPersonalInfo" ref="formRef" required class="crm-form">
      <van-cell-group v-if="route.query.type === 'phone'" inset>
        <van-field
          v-model="form.phone"
          name="phone"
          :label="t('common.phoneNumber')"
          :placeholder="t('common.pleaseInput')"
          :rules="[
            { required: true, message: t('common.notNull', { value: `${t('common.phoneNumber')}` }) },
            { validator: validateUserPhone },
          ]"
          class="!text-[16px]"
        />
      </van-cell-group>
      <van-cell-group v-else-if="route.query.type === 'email'" inset>
        <van-field
          v-model="form.email"
          name="email"
          :label="t('mine.email')"
          :placeholder="t('common.pleaseInput')"
          :rules="[
            { required: true, message: t('common.notNull', { value: `${t('mine.email')}` }) },
            { validator: validateUserEmail },
          ]"
          class="!text-[16px]"
        />
      </van-cell-group>
    </van-form>
    <PasswordForm v-else-if="route.query.type === 'resetPassWord'" ref="passwordFormRef" />

    <template #footer>
      <div class="flex items-center gap-[16px]">
        <van-button
          type="default"
          class="crm-button-primary--secondary !rounded-[var(--border-radius-small)] !text-[16px]"
          block
          :disabled="loading"
          @click="router.back"
        >
          {{ t('common.cancel') }}
        </van-button>
        <van-button
          type="primary"
          class="!rounded-[var(--border-radius-small)] !text-[16px]"
          :loading="loading"
          block
          @click="save"
        >
          {{ t('common.update') }}
        </van-button>
      </div>
    </template>
  </CrmPageWrapper>
</template>

<script setup lang="ts">
  import { useRoute, useRouter } from 'vue-router';
  import { FormInstance, showToast } from 'vant';

  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { validateEmail, validatePhone } from '@lib/shared/method/validate';
  import { OrgUserInfo } from '@lib/shared/models/system/org';

  import CrmPageWrapper from '@/components/pure/crm-page-wrapper/index.vue';
  import PasswordForm from './components/passwordForm.vue';

  import { getPersonalInfo, updatePersonalInfo } from '@/api/modules/index';
  import { defaultUserInfo } from '@/config/mine';
  import useUserStore from '@/store/modules/user';

  const { t } = useI18n();

  const route = useRoute();
  const router = useRouter();
  const useStore = useUserStore();

  const detailTitle = computed(() => {
    switch (route.query.type) {
      case 'phone':
        return t('common.phoneNumber');
      case 'email':
        return t('mine.email');
      default:
        return t('mine.resetPassWord');
    }
  });

  const form = ref<OrgUserInfo>({ ...defaultUserInfo });

  const validateUserPhone = (value: string) => (!validatePhone(value) ? t('mine.userPhoneErrTip') : true);

  const validateUserEmail = (value: string) => (!validateEmail(value) ? t('mine.emailErrTip') : true);

  const loading = ref(false);
  const formRef = ref<FormInstance>();
  const passwordFormRef = ref<InstanceType<typeof PasswordForm>>();

  const isEditPersonalInfo = computed(() => ['phone', 'email'].includes(route.query.type as string));

  // 更新个人信息
  async function handleUpdatePersonalInfo() {
    try {
      loading.value = true;
      const { email, phone } = form.value;
      await updatePersonalInfo({
        email,
        phone,
      });
      showToast(t('common.updateSuccess'));
      router.back();
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    } finally {
      loading.value = false;
    }
  }

  // 重置密码
  async function handleResetPassword() {
    if (!passwordFormRef.value) return;
    try {
      loading.value = true;
      await passwordFormRef.value.submit();
      showToast(t('common.updateSuccess'));
      try {
        await useStore.logout(true);
      } finally {
        await router.replace({ name: 'login' });
      }
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    } finally {
      loading.value = false;
    }
  }

  async function save() {
    try {
      if (isEditPersonalInfo.value) {
        await formRef.value?.validate();
        await handleUpdatePersonalInfo();
      } else {
        await handleResetPassword();
      }
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  const personalInfo = ref<OrgUserInfo>({
    ...defaultUserInfo,
  });

  async function initPersonInfo() {
    try {
      personalInfo.value = await getPersonalInfo();
      form.value = { ...form.value, ...personalInfo.value };
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  onBeforeMount(() => {
    initPersonInfo();
  });
</script>

<style lang="less" scoped></style>
