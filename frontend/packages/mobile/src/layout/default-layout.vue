<template>
  <div class="page">
    <router-view v-slot="{ Component, route }">
      <!-- transition内必须有且只有一个根元素，不然会导致二级路由的组件无法渲染 -->
      <div class="page-content">
        <transition :name="transitionName">
          <keep-alive :include="Array.from(appStore.getCacheRoutes)">
            <component :is="Component" :key="route.name" />
          </keep-alive>
        </transition>
      </div>
    </router-view>
    <van-tabbar
      v-if="isModuleRouteIndex"
      v-model="active"
      :fixed="false"
      safe-area-inset-bottom
      class="page-bottom-tabbar !py-[8px]"
      @change="handleTabbarChange"
    >
      <template v-for="menu of displayMenu" :key="menu.name">
        <van-tabbar-item
          :name="menu.name"
          class="rounded-full"
          :class="active === menu.name ? '!bg-[var(--primary-7)]' : ''"
        >
          <template #icon>
            <CrmIcon
              :name="menu.icon"
              width="18px"
              height="16px"
              :color="active === menu.name ? 'var(--van-tabbar-item-active-color)' : ''"
            />
          </template>
          <div class="text-[10px]">{{ t(menu.text) }}</div>
        </van-tabbar-item>
      </template>
    </van-tabbar>
    <van-floating-bubble
      v-if="showAiFloatingBubble"
      v-model:offset="aiFloatingOffset"
      axis="xy"
      :gap="bubbleGap"
      :style="{ width: bubbleSize + 'px', height: bubbleSize + 'px' }"
      :aria-label="t('aiChat.newEntry')"
      class="ai-floating-bubble"
      role="button"
      tabindex="0"
      @keydown.enter.prevent="handleAiFloatingClick"
      @keydown.space.prevent
      @keyup.space.prevent="handleAiFloatingClick"
      @click="handleAiFloatingClick"
    >
      <CrmIcon
        name="iconicon_crmbot"
        width="32px"
        height="32px"
        color="linear-gradient(180deg, #00A6AB 0%, #3370FF 70.19%)"
      />
    </van-floating-bubble>
  </div>
</template>

<script setup lang="ts">
  import { useRouter } from 'vue-router';
  import { useWindowSize } from '@vueuse/core';

  import { canReference } from '@lib/shared/ai-chat/composables/useAiReferenceSearch';
  import { ModuleConfigEnum } from '@lib/shared/enums/moduleEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { listenerRouteChange } from '@lib/shared/method/route-listener';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import { setAiMobileChatInitialPayload, useAiMobilePage } from '@/components/business/ai-chat/utils/initialPayload';

  import useAppStore from '@/store/modules/app';
  import useLicenseStore from '@/store/modules/setting/license';
  import showNoLicenseDialog from '@/utils/license';
  import { hasAnyPermission, hasPermission } from '@/utils/permission';

  import { AppRouteEnum, WorkbenchRouteEnum } from '@/enums/routeEnum';

  const { t } = useI18n();
  const router = useRouter();
  const appStore = useAppStore();
  const licenseStore = useLicenseStore();
  const getAiMobilePage = useAiMobilePage();

  function isIOS(): boolean {
    return /iPhone|iPad|iPod/i.test(navigator.userAgent);
  }
  const transitionName = ref('slide-left');
  // 路由深度判断，决定是前进还是返回
  let isForward = true;
  router.beforeEach((to, from, next) => {
    const toDepth = to.meta.depth || 0;
    const fromDepth = from.meta.depth || 0;
    isForward = toDepth >= fromDepth;
    transitionName.value = isForward ? 'slide-left' : 'slide-right';
    // 如果是IOS手势后退，禁用动画
    if (!isForward && isIOS() && !appStore.getManualBack) {
      transitionName.value = 'transition-none';
    } else if (toDepth === 1 && fromDepth === 1) {
      // 如果是一级页面之间切换，则无需动画
      transitionName.value = 'transition-none';
    }
    // 处理路由缓存
    if ((toDepth === 1 && fromDepth === 1) || (from.meta.isCache && toDepth < fromDepth)) {
      // 一级页面切换，移除页面缓存；从更深的页面返回上一层级页面，清理当前页面缓存
      appStore.removeCacheRoute(from.name as string);
    } else if (from.meta.isCache && isForward) {
      // 离开页面时，如果当前页面配置了缓存，且是前进，则将当前路由添加到缓存列表
      appStore.addCacheRoute(from.name as string);
    }
    next();
  });
  router.afterEach(() => {
    appStore.setManualBack(false);
  });
  const active = ref<string>(AppRouteEnum.WORKBENCH_INDEX);
  const { width, height } = useWindowSize();
  const bubbleGap = 16;
  const bubbleSize = 48;
  const aiFloatingOffset = ref({ x: width.value - bubbleSize - bubbleGap, y: height.value - bubbleSize - 106 });

  // Vant 拖动时会限制边界，但横竖屏切换不会修正已设置的 offset。
  function fitOffset(offset: number, previous: number, current: number) {
    const anchored = offset + bubbleSize / 2 > previous / 2 ? offset + current - previous : offset;
    return Math.max(bubbleGap, Math.min(anchored, current - bubbleSize - bubbleGap));
  }

  watch([width, height], ([x, y], [oldX, oldY]) => {
    aiFloatingOffset.value = {
      x: fitOffset(aiFloatingOffset.value.x, oldX, x),
      y: fitOffset(aiFloatingOffset.value.y, oldY, y),
    };
  });
  const menuList = [
    {
      name: AppRouteEnum.WORKBENCH,
      icon: 'iconicon_home',
      text: t('menu.workbench'),
      permission: [],
      moduleKey: ModuleConfigEnum.HOME,
    },
    {
      name: AppRouteEnum.CUSTOMER,
      icon: 'iconicon_customer',
      text: t('menu.customer'),
      permission: ['CUSTOMER_MANAGEMENT:READ', 'CUSTOMER_MANAGEMENT_POOL:READ', 'CUSTOMER_MANAGEMENT_CONTACT:READ'],
      moduleKey: ModuleConfigEnum.CUSTOMER_MANAGEMENT,
    },
    {
      name: AppRouteEnum.LEAD,
      icon: 'iconicon_clue',
      text: t('menu.lead'),
      permission: ['CLUE_MANAGEMENT:READ', 'CLUE_MANAGEMENT_POOL:READ'],
      moduleKey: ModuleConfigEnum.LEAD_MANAGEMENT,
    },
    {
      name: AppRouteEnum.OPPORTUNITY,
      icon: 'iconicon_business_opportunity',
      text: t('menu.opportunity'),
      permission: ['OPPORTUNITY_MANAGEMENT:READ'],
      moduleKey: ModuleConfigEnum.BUSINESS_MANAGEMENT,
    },
    {
      name: AppRouteEnum.MINE,
      icon: 'iconicon_user_circle',
      text: t('menu.mine'),
    },
  ];

  const displayMenu = computed(() =>
    menuList.filter(({ moduleKey, permission }) => {
      if (!moduleKey) return hasAnyPermission(permission ?? []);
      const moduleItem = appStore.moduleConfigList.find((m) => m.moduleKey === moduleKey);
      return !!moduleItem?.enable && hasAnyPermission(permission ?? []);
    })
  );

  function handleTabbarChange(name: string) {
    router.replace({ name });
  }

  const isModuleRouteIndex = computed(() => router.currentRoute.value.name?.toString().includes('Index'));
  const showAiFloatingBubble = computed(() => router.currentRoute.value.name !== WorkbenchRouteEnum.WORKBENCH_AI_CHAT);

  function handleAiFloatingClick() {
    if (!licenseStore.hasLicense()) {
      showNoLicenseDialog(t);
      return;
    }

    const page = getAiMobilePage(router.currentRoute.value);
    const pageContext = page && canReference(page.page, hasPermission, appStore.moduleConfigList) ? page : undefined;
    setAiMobileChatInitialPayload({ content: '', pageContext });
    router.push({ name: WorkbenchRouteEnum.WORKBENCH_AI_CHAT });
  }

  /**
   * 监听路由变化，切换菜单选中
   */
  listenerRouteChange((newRoute) => {
    const { name } = newRoute;
    menuList.forEach((item) => {
      if (name?.toString().includes(item.name)) {
        active.value = item.name;
      }
    });
  }, true);

  watch(
    () => appStore.orgId,
    (val) => {
      if (val) {
        appStore.initModuleConfig();
      }
    },
    {
      immediate: true,
    }
  );
</script>

<style lang="less">
  .slide-left-enter-active,
  .slide-left-leave-active,
  .slide-right-enter-active,
  .slide-right-leave-active {
    position: absolute !important;
    top: 0;
    right: 0;
    bottom: 0;
    left: 0;
    z-index: 1;
    background-color: white;
    transition: all 0.3s;
  }
  .slide-left-enter-from,
  .slide-right-leave-to {
    opacity: 1;
    transform: translateX(100%);
  }
  .slide-right-enter-from,
  .slide-left-leave-to {
    opacity: 1;
    transform: translateX(-100%);
  }
  .slide-left-leave-to,
  .slide-right-leave-to {
    opacity: 0.3;
  }

  /* 禁用动画时 */
  .transition-none-enter-active,
  .transition-none-leave-active {
    position: absolute !important;
    top: 0;
    right: 0;
    bottom: 0;
    left: 0;
    z-index: 999;
    transition: none;
  }
  .ai-floating-bubble {
    background: var(--text-n10);
    box-shadow: 0 6px 35px 6px #6467671a;
  }
</style>

<style lang="less" scoped>
  .page {
    @apply flex h-full flex-col;

    background-color: var(--text-n9);
    .page-content {
      @apply relative flex-1 overflow-hidden;
    }
    .page-bottom-tabbar {
      gap: 8px;
      :deep(.van-tabbar-item__icon) {
        @apply mb-0;
      }
    }
  }
</style>
