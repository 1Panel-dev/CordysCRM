<template>
  <van-form ref="formRef" required class="crm-form">
    <van-cell-group inset>
      <van-field
        v-model="form.originPassword"
        name="originPassword"
        type="password"
        :label="t('mine.currentPassword')"
        :placeholder="t('common.pleaseInput')"
        :rules="[{ required: true, message: t('common.notNull', { value: `${t('mine.currentPassword')}` }) }]"
        class="!text-[16px]"
      />
    </van-cell-group>
    <van-cell-group inset>
      <CrmPasswordInput
        v-model:value="form.password"
        name="password"
        :label="t('mine.newPassWord')"
        :placeholder="t('mine.pleaseInputPassWord')"
        :rules="[{ required: true, message: t('mine.pleaseInputPassWord') }]"
        class="!text-[16px]"
      />
    </van-cell-group>
    <van-cell-group inset>
      <CrmPasswordInput
        v-model:value="form.confirmPassword"
        name="confirmPassword"
        :label="t('mine.repeatPassWord')"
        :placeholder="t('mine.pleaseInputConfirmPassWord')"
        :rules="[
          { required: true, message: t('mine.pleaseInputConfirmPassWord') },
          { validator: validatePasswordStartWith, message: t('mine.passwordDiff'), trigger: 'input' },
          { validator: validatePasswordSame, message: t('mine.passwordDiff'), trigger: ['blur', 'password-input'] },
        ]"
        class="!text-[16px]"
      />
    </van-cell-group>
  </van-form>
</template>

<script setup lang="ts">
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { PersonalPassword } from '@lib/shared/models/system/business';

  import CrmPasswordInput from '@/components/pure/crm-password-input/index.vue';

  import { updateUserPassword } from '@/api/modules';

  import type { FormInstance } from 'vant';

  const { t } = useI18n();
  const formRef = ref<FormInstance>();
  const form = ref<PersonalPassword>({ originPassword: '', password: '', confirmPassword: '' });

  function validatePasswordStartWith(value: string) {
    return form.value.password.startsWith(value);
  }

  function validatePasswordSame(value: string) {
    return value === form.value.password;
  }

  async function submit() {
    await formRef.value?.validate();
    await updateUserPassword(form.value);
  }

  defineExpose({ submit });
</script>
