<template>
  <van-image
    v-if="avatarSrc && !loadFailed"
    round
    :width="props.size"
    :height="props.size"
    :src="avatarSrc"
    @error="loadFailed = true"
  />
  <span
    v-else
    class="crm-avatar-placeholder inline-flex items-center justify-center overflow-hidden rounded-full"
    :style="{ width: `${props.size}px`, height: `${props.size}px` }"
  >
    <slot>
      <span v-if="avatarText" :style="{ fontSize: `${fontSize}px` }">{{ avatarText.substring(0, 1) }}</span>
      <CrmIcon
        v-else
        name="iconicon_user"
        :width="`${defaultUserAvatarSize}px`"
        :height="`${defaultUserAvatarSize}px`"
        color="var(--text-n2)"
      />
    </slot>
  </span>
</template>

<script setup lang="ts">
  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';

  import useUserStore from '@/store/modules/user';

  const props = withDefaults(
    defineProps<{
      avatar?: string;
      isWord?: boolean;
      size?: number;
      text?: string;
      isUser?: boolean;
    }>(),
    {
      isWord: true,
      size: 40,
      isUser: false,
    }
  );

  const userStore = useUserStore();

  const avatarSrc = computed(() => {
    const userAvatar = userStore.userInfo?.avatar?.trim();
    if (props.isUser) return userAvatar;
    return props.avatar?.trim() || (props.isWord ? undefined : userAvatar);
  });
  const loadFailed = ref(false);
  watch(avatarSrc, () => {
    loadFailed.value = false;
  });

  const fontSize = computed(() => Math.floor(props.size * 0.42)); // 比例调节
  const defaultUserAvatarSize = computed(() => Math.floor(props.size * 0.5)); // 比例调节

  const avatarText = computed(() => (props.isWord ? props.text : userStore.userInfo?.name));
</script>

<style scoped>
  .crm-avatar-placeholder {
    color: var(--van-image-placeholder-text-color);
    background-color: var(--van-image-placeholder-background);
  }
</style>
