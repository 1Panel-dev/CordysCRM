<template>
  <n-layout-sider
    v-model:collapsed="collapsed"
    collapse-mode="width"
    :collapsed-width="56"
    :width="180"
    :native-scrollbar="false"
    class="crm-layout-sider"
    @update-collapsed="appStore.setMenuCollapsed"
  >
    <div class="flex h-full flex-col justify-between">
      <div
        v-if="
          route.name?.toString().includes(DashboardRouteEnum.DASHBOARD) ||
          route.name?.toString().includes(TenderRouteEnum.TENDER)
        "
        :class="`flex justify-center py-[14px] ${appStore.menuCollapsed ? 'px-[16px]' : 'px-[24px]'}`"
      >
        <CrmSvg v-if="appStore.menuCollapsed" name="CORDYS" height="40px" width="40px" />
        <CrmSvg v-else name="logo_CORDYS" height="28px" width="130px" />
      </div>
      <n-scrollbar content-style="min-height: 500px;height: 100%;width: 100%">
        <n-menu
          v-model:expanded-keys="expandedKeys"
          :value="selectedMenuKey"
          :root-indent="24"
          :indent="appStore.getMenuIconStatus ? 38 : 8"
          :collapsed-width="appStore.collapsedWidth"
          :icon-size="18"
          :collapsed-icon-size="28"
          :options="menuOptions"
          :dropdown-props="{ menuProps: getDropdownMenuProps }"
          :render-label="renderLabel"
          :expand-icon="renderExpandMenuIcon"
          accordion
          @update-value="menuChange"
        />
      </n-scrollbar>
      <div class="flex flex-col items-start p-[8px]">
        <n-dropdown
          class="personal-dropdown"
          trigger="hover"
          placement="right-end"
          :options="personalMenuOptions"
          @select="personalMenuChange"
          @update-show="personalMenuUpdateShow"
        >
          <div
            class="personal-info-menu relative flex w-full cursor-pointer items-center gap-[8px] rounded-[var(--border-radius-small)] bg-[var(--text-n9)] p-[8px] hover:bg-[var(--primary-7)]"
            :class="personalMenuShow ? 'bg-[var(--primary-6)]' : ''"
          >
            <CrmPopConfirm
              v-model:show="showPopModal"
              :title="t('system.personal.addNewExport')"
              icon-type="primary"
              :content="t('system.personal.addNewExportPopContent')"
              :positive-text="t('common.gotIt')"
              negative-text=""
              placement="right-end"
              @confirm="confirmHandler"
            >
              <span class="personal-export-pop"></span>
            </CrmPopConfirm>
            <CrmAvatar :size="collapsed ? 25 : 40" class="flex-shrink-0 transition-all" />
            <div v-if="!collapsed" class="one-line-text">
              <div class="one-line-text max-w-[110px]">{{ userStore.userInfo.name }}</div>
              <!-- <n-tag
                v-if="userStore.userInfo.id === 'admin' || (userStore.userInfo.roles[0] as any)?.name"
                :bordered="false"
                size="small"
                :color="{
                  color: 'var(--primary-6)',
                  textColor: 'var(--primary-8)',
                }"
                class="max-w-[110px]"
              >
                {{ userStore.userInfo.id === 'admin' ? t('common.admin') : (userStore.userInfo.roles[0] as any)?.name }}
              </n-tag> -->
            </div>
          </div>
        </n-dropdown>
        <n-divider />
        <div class="ml-[8px] w-full cursor-pointer px-[8px]" @click="() => appStore.setMenuCollapsed(!collapsed)">
          <CrmIcon :type="collapsed ? 'iconicon_menu_fold1' : 'iconicon_menu_unfold1'" :size="16" />
        </div>
      </div>
    </div>
  </n-layout-sider>
  <personalExportDrawer v-model:visible="showPersonalExport" />
</template>

<script setup lang="ts">
  import { RouteLocationNormalizedGeneric, useRoute, useRouter } from 'vue-router';
  import { NDivider, NDropdown, NLayoutSider, NMenu, NScrollbar, NTooltip } from 'naive-ui';

  import { PersonalEnum } from '@lib/shared/enums/systemEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { mapTree } from '@lib/shared/method';
  import { listenerRouteChange } from '@lib/shared/method/route-listener';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import CrmPopConfirm from '@/components/pure/crm-pop-confirm/index.vue';
  import CrmSvg from '@/components/pure/crm-svg/index.vue';
  import CrmAvatar from '@/components/business/crm-avatar/index.vue';
  import CustomFormMenuHeader from '@/views/customForm/components/customFormMenuHeader.vue';
  import CustomFormMenuItem from '@/views/customForm/components/customFormMenuItem.vue';
  import CustomFormMenuTitle from '@/views/customForm/components/customFormMenuTitle.vue';
  import personalExportDrawer from '@/views/system/business/components/personalExportDrawer.vue';

  import useMenuTree from '@/hooks/useMenuTree';
  import useUser from '@/hooks/useUser';
  import useVisit from '@/hooks/useVisit';
  import type { AppRouteRecordRaw } from '@/router/routes/types';
  import useAppStore from '@/store/modules/app';
  import useLicenseStore from '@/store/modules/setting/license';
  import useUserStore from '@/store/modules/user';
  import { getFirstRouterNameByCurrentRoute } from '@/utils/permission';

  import {
    AppRouteEnum,
    ClueRouteEnum,
    CustomerRouteEnum,
    DashboardRouteEnum,
    OpportunityRouteEnum,
    TenderRouteEnum,
    WorkbenchRouteEnum,
  } from '@/enums/routeEnum';

  import useCustomFormMenu from '@/views/customForm/useCustomFormMenu';
  import { MenuGroupOption, MenuOption } from 'naive-ui/es/menu/src/interface';

  const emit = defineEmits<{
    (e: 'openPersonalInfo', tab: PersonalEnum): void;
  }>();

  const { logout } = useUser();

  const { t } = useI18n();
  const appStore = useAppStore();
  const userStore = useUserStore();
  const licenseStore = useLicenseStore();
  const router = useRouter();
  const route = useRoute();
  const collapsed = ref(appStore.getMenuCollapsed);
  const menuValue = ref<string>(AppRouteEnum.SYSTEM_ORG);
  const expandedKeys = ref<string[]>([]);
  const { forms, activeForm, canCreateForm, loadFailed, loading, menuOpen, loadFormList, reset, selectForm } =
    useCustomFormMenu();
  const personalMenuValue = ref<string>('');
  const personalTab = ref(PersonalEnum.INFO);
  const visitedKey = 'doNotShowPersonalExportAgain';
  const { addVisited, getIsVisited } = useVisit(visitedKey);

  watch(
    () => appStore.getMenuCollapsed,
    (value) => {
      collapsed.value = value;
    }
  );

  function renderIcon(type: string) {
    return () =>
      h(CrmIcon, {
        size: 18,
        type,
        class: 'text-[var(--text-n1)]',
      });
  }

  const personalMenuOptions = computed(() => [
    {
      key: 'header',
      type: 'render',
      render: () =>
        h(
          NTooltip,
          {
            delay: 300,
          },
          {
            trigger: () =>
              h(
                'div',
                { class: 'personal-name one-line-text max-w-[110px]' },
                { default: () => userStore.userInfo.name }
              ),
            default: () => h('div', {}, { default: () => userStore.userInfo.name }),
          }
        ),
    },
    {
      key: 'header-divider',
      type: 'divider',
    },
    {
      label: t('system.personal.info.title'),
      key: AppRouteEnum.PERSONAL_INFO,
      icon: renderIcon('iconicon_set_up'),
    },
    {
      label: t('module.personal.plan'),
      key: AppRouteEnum.PERSONAL_PLAN,
      icon: renderIcon('iconicon_calendar1'),
    },
    {
      label: t('module.personal.myExport'),
      key: AppRouteEnum.PERSONAL_EXPORT,
      icon: renderIcon('iconicon_export'),
    },
    {
      label: t('module.logout'),
      key: AppRouteEnum.LOGOUT,
      icon: renderIcon('iconicon_logout'),
    },
  ]);

  function renderLabel(option: MenuOption | MenuGroupOption) {
    if (typeof option.label === 'function') return option.label();
    if (option.key === AppRouteEnum.CUSTOM_FORM && !collapsed.value) return h(CustomFormMenuTitle);
    return h(
      NTooltip,
      {
        delay: 300,
      },
      {
        trigger: () => h('div', {}, { default: () => option.label }),
        default: () => h('div', {}, { default: () => option.label }),
      }
    );
  }

  const showPopModal = ref(false);
  function confirmHandler() {
    addVisited();
    showPopModal.value = false;
  }

  let timer: any = null;
  function initExportPop() {
    if (!getIsVisited()) {
      showPopModal.value = true;

      if (timer) {
        clearTimeout(timer);
        timer = null;
      }
      timer = setTimeout(() => {
        confirmHandler();
        timer = null;
      }, 5000);
    }
  }

  function renderExpandMenuIcon(option: MenuOption) {
    const type = expandedKeys.value.includes(option.key as string) ? 'iconicon_chevron_down' : 'iconicon_chevron_right';
    return h(CrmIcon, {
      size: 16,
      type,
    });
  }

  const isRequiredExportRoute = (key: OpportunityRouteEnum | ClueRouteEnum | CustomerRouteEnum) =>
    [AppRouteEnum.CLUE_MANAGEMENT, AppRouteEnum.OPPORTUNITY, AppRouteEnum.CUSTOMER].includes(
      key as OpportunityRouteEnum | ClueRouteEnum | CustomerRouteEnum
    );

  async function menuChange(key: string, item: MenuOption) {
    if (typeof item.customFormId === 'string') {
      if (activeForm.value?.id !== item.customFormId) {
        await selectForm(item.customFormId);
      } else if (!loading.value) {
        await loadFormList();
      }
      return;
    }
    if (key === 'custom-form-retry') {
      await loadFormList();
      return;
    }
    const routeItem = item as unknown as AppRouteRecordRaw;
    let name: string | symbol = key;
    if (routeItem.name === WorkbenchRouteEnum.WORKBENCH) {
      // name = licenseStore.hasLicense() ? WorkbenchRouteEnum.WORKBENCH_SMART : WorkbenchRouteEnum.WORKBENCH_BOARD;
      name = WorkbenchRouteEnum.WORKBENCH_BOARD;
    } else if (routeItem.meta?.hideChildrenInMenu) {
      name = getFirstRouterNameByCurrentRoute(routeItem.name as string) || key;
    }
    await router.push({ name });
    if (isRequiredExportRoute(key as OpportunityRouteEnum | ClueRouteEnum | CustomerRouteEnum)) {
      initExportPop();
    }
    if (!routeItem.name?.toString().includes('system')) {
      expandedKeys.value = [];
    }
  }

  const personalMenuShow = ref(false);
  function personalMenuUpdateShow(value: boolean) {
    personalMenuShow.value = value;
  }

  const showPersonalExport = ref(false);

  async function personalMenuChange(key: string) {
    personalMenuValue.value = key;
    if (key === AppRouteEnum.PERSONAL_INFO || key === AppRouteEnum.PERSONAL_PLAN) {
      if (key === AppRouteEnum.PERSONAL_INFO) {
        personalTab.value = PersonalEnum.INFO;
      } else {
        personalTab.value = PersonalEnum.MY_PLAN;
      }
      emit('openPersonalInfo', personalTab.value);
    } else if (key === AppRouteEnum.PERSONAL_EXPORT) {
      showPersonalExport.value = true;
    } else {
      await logout();
      if (!licenseStore.hasLicense()) {
        // license到期后，退出登录重置界面配置
        appStore.resetPageConfig();
        window.location.reload();
      }
    }
  }

  const { menuTree } = useMenuTree();

  const formScope = computed(() => {
    const visible = menuTree.value?.some((item) => item?.name === AppRouteEnum.CUSTOM_FORM);
    const userId = userStore.userInfo.id;
    return visible && appStore.orgId && userId ? `${appStore.orgId}-${userId}` : '';
  });
  const onFormPage = computed(() => route.name === AppRouteEnum.CUSTOM_FORM_INDEX);
  watch(
    [formScope, menuOpen, onFormPage],
    ([scope, open, onPage], [oldScope, wasOpen, wasOnPage]) => {
      if (scope !== oldScope || (!open && !onPage)) reset(scope);
      if (!scope || (!open && !onPage) || loading.value) return;
      // 停留在表单页时重新展开菜单，也要重新确认当前用户可见的表单。
      if (scope !== oldScope || (open && !wasOpen) || (onPage && !wasOnPage)) loadFormList();
    },
    { immediate: true }
  );

  function formMenuKey(id: string) {
    return `custom-form-${id}`;
  }

  const formMenuGroup = computed<MenuGroupOption>(() => {
    const children: MenuOption[] = forms.value.map((form) => ({
      key: formMenuKey(form.id),
      customFormId: form.id,
      label: () => h(CustomFormMenuItem, { form, collapsed: collapsed.value }),
    }));
    if (!children.length) {
      let label: MenuOption['label'] = t('common.noData');
      if (loadFailed.value) {
        label = t('common.retry');
      } else if (loading.value) {
        label = t('message.loadingDefaultTip');
      } else if (canCreateForm.value) {
        label = () =>
          h(
            'div',
            { class: 'custom-form-create-tip whitespace-pre-line text-[12px] leading-[18px]' },
            t('customForm.noDataTip')
          );
      }
      children.push({
        key: 'custom-form-retry',
        label,
        disabled: !loadFailed.value,
      });
    }
    return {
      type: 'group',
      key: AppRouteEnum.CUSTOM_FORM_INDEX,
      label: () => h(CustomFormMenuHeader, { collapsed: collapsed.value }),
      children,
    };
  });

  const selectedMenuKey = computed(() => (activeForm.value ? formMenuKey(activeForm.value.id) : menuValue.value));

  function getDropdownMenuProps(_: MenuOption | undefined, options: MenuOption[]) {
    // 空字符串等同于声明 scrollable 属性，只滚动列表，避免裁剪挂在菜单根节点的操作浮层。
    return options[0]?.key === AppRouteEnum.CUSTOM_FORM_INDEX ? { scrollable: '', style: 'max-height: 70vh' } : {};
  }

  function getMenuIcon(e: AppRouteRecordRaw) {
    if (appStore.getMenuIconStatus) {
      return e?.meta?.icon ? renderIcon(e.meta.icon) : null;
    }

    return collapsed.value && e?.meta?.collapsedLocale
      ? () => h('div', { class: `flex flex-nowrap text-[14px]` }, t(e?.meta?.collapsedLocale ?? ''))
      : null;
  }

  const routeMenuOptions = computed<MenuOption[]>(() => {
    return mapTree(menuTree.value, (e: any) => {
      const menuChildren = mapTree(e.children);
      return e.meta.isTopMenu
        ? null
        : {
            ...e,
            label: t(e?.meta?.locale ?? ''),
            key: e.name,
            children: menuChildren.length ? menuChildren : undefined,
            icon: getMenuIcon(e),
          };
    }) as unknown as MenuOption[];
  });

  const menuOptions = computed(() =>
    routeMenuOptions.value.map((option) =>
      option.key === AppRouteEnum.CUSTOM_FORM ? { ...option, children: [formMenuGroup.value] } : option
    )
  );

  function setMenuValue(_route: RouteLocationNormalizedGeneric) {
    const hideChildrenRoute = [..._route.matched].reverse().find((item) => item.meta?.hideChildrenInMenu && item.name);

    if (_route.name === AppRouteEnum.CUSTOM_FORM_INDEX) {
      menuValue.value = AppRouteEnum.CUSTOM_FORM;
      expandedKeys.value = [AppRouteEnum.CUSTOM_FORM];
    } else if (_route.meta.isTopMenu) {
      const parentMenuRoute = _route.matched[_route.matched.length - 2];
      menuValue.value = parentMenuRoute?.name as (typeof AppRouteEnum)[keyof typeof AppRouteEnum];
      expandedKeys.value = _route.matched
        .slice(0, -2)
        .map((matchedRoute) => matchedRoute.name)
        .filter((name): name is string => typeof name === 'string');
    } else if (hideChildrenRoute) {
      menuValue.value = hideChildrenRoute.name as (typeof AppRouteEnum)[keyof typeof AppRouteEnum];
    } else {
      menuValue.value = _route.name as (typeof AppRouteEnum)[keyof typeof AppRouteEnum];
      if (_route.name?.toString().includes('system')) {
        expandedKeys.value = [AppRouteEnum.SYSTEM];
      }
    }
  }

  onBeforeMount(() => {
    setMenuValue(router.currentRoute.value);

    const routeName = router.currentRoute.value.matched[0]?.name as
      | OpportunityRouteEnum
      | ClueRouteEnum
      | CustomerRouteEnum;
    if (isRequiredExportRoute(routeName)) {
      initExportPop();
    }
  });

  /**
   * 监听路由变化，切换菜单选中
   */
  listenerRouteChange((newRoute) => {
    setMenuValue(newRoute);
  }, true);

  watch(
    () => appStore.getRestoreMenuTimeStamp,
    (value) => {
      if (value) {
        setMenuValue(router.currentRoute.value);
      }
    }
  );

  watch(
    () => appStore.orgId,
    (orgId) => {
      if (orgId) {
        appStore.initModuleConfig();
        appStore.initNavTopConfig();
      }
    },
    { immediate: true }
  );
</script>

<style lang="less">
  .crm-layout-sider {
    font-weight: 500;
    .n-menu-item-content:has(> .n-menu-item-content__arrow) {
      padding-right: 12px;
    }
    .n-submenu:not(:has(.custom-form-create-tip)) .n-menu-item-content:not(:hover, :focus-within) {
      .custom-form-add {
        opacity: 0;
        pointer-events: none;
      }
    }
    .n-menu-item-group-title:has(.custom-form-menu-header) {
      display: none;
    }
    .n-menu-item-content-header:has(.custom-form-drag) {
      // 让拖拽手柄和间距占用左侧留白，表单名沿用二级菜单的缩进。
      margin-left: calc(-1em - 4px);
    }
    .n-scrollbar-content {
      @apply h-full;
    }
    .n-divider:not(.n-divider--vertical) {
      margin: 12px 0;
    }
  }
  .n-menu-item-content--selected,
  .n-menu-item-content--child-active {
    .n-icon {
      color: var(--n-item-text-color-active) !important;
    }
  }
  .personal-menu {
    min-width: 120px;
    .n-menu .n-menu-item {
      align-items: flex-start;
      margin-top: 0;
      padding: 4px 12px;
      height: 30px;
      border-radius: 4px;
    }
    .n-menu .n-menu-item:hover {
      transition: 0.7s;

      --n-item-color-hover: var(--primary-7);
    }
    .n-menu-item-content {
      padding-left: 0 !important;
      .n-menu-item-content-header {
        color: var(--text-n2);
      }
      .n-menu-item-content__icon {
        width: 16px;
        height: 16px;
        color: var(--text-n2);
      }
    }
    .n-menu-item-content::before {
      top: -4px;
      right: -8px;
      bottom: -4px;
      left: -8px;
    }
  }
  .personal-popover {
    min-width: 120px;
    background-color: var(--text-n10);
    .n-popover__content {
      padding: 0 !important;
    }
  }
  .personal-name {
    padding: 4px 8px;
    font-size: 14px;
    font-weight: 500;
    color: var(--text-n1);
    line-height: 22px;
  }
  .personal-dropdown {
    .n-dropdown-option-body {
      color: var(--text-n2) !important;
    }
  }
</style>

<style lang="less" scoped>
  .personal-export-pop {
    position: absolute;
    right: 0;
    bottom: 0;
  }
</style>
