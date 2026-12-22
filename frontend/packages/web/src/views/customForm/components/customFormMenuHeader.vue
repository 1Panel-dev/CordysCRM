<template>
  <div ref="headerRef" class="custom-form-menu-header">
    <CustomFormMenuTitle v-if="collapsed" />
  </div>
</template>

<script setup lang="ts">
  import { useDraggable } from 'vue-draggable-plus';

  import CustomFormMenuTitle from './customFormMenuTitle.vue';

  import useCustomFormMenu from '../useCustomFormMenu';

  defineProps<{ collapsed: boolean }>();
  const { forms, saveOrder, menuOpen } = useCustomFormMenu();
  const headerRef = ref<HTMLElement>();
  const draggable = useDraggable(null, forms, {
    immediate: false,
    animation: 150,
    handle: '.custom-form-drag',
    onUpdate: saveOrder,
  });

  onMounted(() => {
    menuOpen.value = true;
    // NMenu 将分组标题与选项列表渲染为相邻节点，折叠后的浮层不参与排序。
    const list = headerRef.value?.closest('.n-menu-item-group-title')?.nextElementSibling;
    if (list instanceof HTMLElement) draggable.start(list);
  });

  onBeforeUnmount(() => {
    menuOpen.value = false;
  });
</script>

<style scoped lang="less">
  .custom-form-menu-header {
    width: 220px;
  }
</style>
