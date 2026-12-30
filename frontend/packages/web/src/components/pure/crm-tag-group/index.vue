<template>
  <div ref="container" class="crm-overflow-tag-list h-full w-full">
    <!-- 测量所有标签宽度 -->
    <div v-if="innerTags.length > 0" ref="measureRef" class="crm-measure-tag-item">
      <template v-for="(item, index) in tags" :key="`crm-measure-tag-item-${index}`">
        <CrmTag :size="props.size" :type="props.type" :theme="props.theme">
          {{ typeof item === 'string' ? item : item?.[props.labelKey] }}
        </CrmTag>
      </template>
    </div>
    <!-- 显示可见标签 -->
    <CrmTag
      v-for="(item, index) in visibleItems"
      :key="index"
      :size="props.size"
      :type="props.type"
      :theme="props.theme"
    >
      <slot name="item" :index="index">
        {{ typeof item === 'string' ? item : item?.[props.labelKey] || '-' }}
      </slot>
      <template v-if="$slots.item" #tooltipContent>
        {{ typeof item === 'string' ? item : item?.[props.labelKey] }}
      </template>
    </CrmTag>
    <!-- 显示 "+n" -->
    <component
      :is="$slots.item ? NPopover : NTooltip"
      trigger="hover"
      :show="$slots.item ? moreVisible : undefined"
      :disabled="hiddenItemsCount < 1"
      flip
      :delay="300"
      :placement="props.placement"
      @update:show="moreVisible = $event"
    >
      <template #trigger>
        <!-- 确保隐藏且不参与布局 -->
        <div
          ref="moreButtonRef"
          :class="`${hiddenItemsCount > 0 ? 'visible' : 'invisible absolute'}`"
          :aria-hidden="!$slots.item || !hiddenItemsCount"
          :role="$slots.item ? 'button' : undefined"
          :aria-expanded="$slots.item ? moreVisible : undefined"
          :tabindex="$slots.item && hiddenItemsCount ? 0 : undefined"
          @click="$slots.item && showMore($event)"
          @keydown.enter="$slots.item && showMore($event)"
          @keydown.space="$slots.item && showMore($event)"
          @keydown.esc="moreVisible = false"
        >
          <CrmTag :tooltip-disabled="true" :size="props.size" :type="props.type" :theme="props.theme" class="tag">
            +{{ hiddenItemsCount }}
          </CrmTag>
        </div>
      </template>
      <div
        v-if="$slots.item"
        class="flex max-h-[300px] max-w-[320px] flex-col items-start gap-[8px] overflow-auto"
        @click.capture="moreVisible = false"
        @keydown.esc.stop="moreVisible = false"
      >
        <slot v-for="n in hiddenItemsCount" :key="n" name="item" :index="visibleItems.length + n - 1" />
      </div>
      <template v-else>{{ tagsTooltip }}</template>
    </component>
  </div>
</template>

<script setup lang="ts">
  import { NPopover, NTooltip } from 'naive-ui';

  import CrmTag from '@/components/pure/crm-tag/index.vue';

  export interface CrmTagGroupProps {
    tags: string[] | Record<string, any>[] | null; // 标签组
    size?: 'small' | 'medium' | 'large';
    type?: 'default' | 'primary' | 'info' | 'success' | 'warning' | 'error';
    theme?: 'dark' | 'light' | 'outline' | 'lightOutLine' | 'default';
    labelKey?: string;
    placement?:
      | 'top-start'
      | 'top'
      | 'top-end'
      | 'right-start'
      | 'right'
      | 'right-end'
      | 'bottom-start'
      | 'bottom'
      | 'bottom-end'
      | 'left-start'
      | 'left'
      | 'left-end';
  }
  const props = withDefaults(defineProps<CrmTagGroupProps>(), {
    size: 'medium',
    type: 'default',
    theme: 'dark',
    labelKey: 'label',
    placement: 'top',
  });

  const container = ref<HTMLElement | null>(null);
  const measureRef = ref<HTMLElement | null>(null);
  const visibleItems = ref<string[] | Record<string, any>[]>([]);
  const hiddenItemsCount = ref<number>(0); // 隐藏数量
  const tagsTotalWidth = ref<number>(0); // 标签总宽度
  const defaultTagGap = 4; // 默认标签间距

  const moreButtonRef = ref<HTMLElement | null>(null);
  const moreVisible = ref(false);
  function showMore(event: Event) {
    event.preventDefault();
    event.stopPropagation();
    moreVisible.value = true;
  }

  const innerTags = computed(() => props.tags || []);

  const updateVisibleItems = () => {
    if (!container.value || tagsTotalWidth.value === 0) return;

    const containerWidth = container.value.offsetWidth;

    const moreButtonWidth = moreButtonRef.value?.offsetWidth || 40;

    let currentWidth = 0;
    let visibleCount = 0;

    for (let i = 0; i < innerTags.value.length; i++) {
      const tagWidth = (measureRef.value?.children[i] as HTMLElement).offsetWidth;
      currentWidth += tagWidth + defaultTagGap;

      if (currentWidth + moreButtonWidth > containerWidth) break; // 预留 "+n" 按钮空间

      visibleCount++;
    }

    // 至少保留一个标签
    if (visibleCount === 0 && innerTags.value.length > 0) {
      visibleCount = 1;
    }

    visibleItems.value = innerTags.value.slice(0, visibleCount);
    hiddenItemsCount.value = innerTags.value.length - visibleCount;
  };

  const updateVisibleItemsWithDelay = async () => {
    // 等待 DOM 更新，确保测量容器渲染完成
    await nextTick();

    if (measureRef.value) {
      tagsTotalWidth.value = measureRef.value.offsetWidth || 100;
    }

    updateVisibleItems(); // 计算可见项
  };

  const filterTagList = computed(() => {
    return (props.tags || []).filter((item: any) => item) || [];
  });

  const tagsTooltip = computed(() => {
    return filterTagList.value.map((e: any) => (typeof e === 'string' ? e : e[props.labelKey])).join('，');
  });

  const onResize = () => {
    updateVisibleItemsWithDelay();
  };

  let resizeObserver: ResizeObserver | null = null;

  onMounted(() => {
    updateVisibleItemsWithDelay();
    if (container.value) {
      resizeObserver = new ResizeObserver(updateVisibleItemsWithDelay);
      resizeObserver.observe(container.value);
    }
    window.addEventListener('resize', onResize);
  });

  onBeforeUnmount(() => {
    window.removeEventListener('resize', onResize);
    if (resizeObserver && container.value) {
      resizeObserver.unobserve(container.value);
      resizeObserver = null;
    }
  });

  watch(
    () => props.tags,
    () => {
      nextTick(updateVisibleItemsWithDelay);
    }
  );
</script>

<style scoped lang="less">
  .crm-overflow-tag-list {
    // BFC 后使用overflow-hidden防止子元素crm-measure-tag-item宽度溢出导致外层容器出现的宽度抖动
    position: relative;
    display: flex;
    align-items: center;
    overflow: hidden;
    flex-wrap: nowrap;
    gap: 4px;
  }
  .crm-measure-tag-item {
    position: absolute;
    display: flex;
    align-items: center;
    visibility: hidden;
    flex-wrap: nowrap;
    pointer-events: none;
    gap: 4px;
  }
  .crm-overflow-tag-list {
    .n-tag {
      min-width: 0;
    }
  }
</style>
