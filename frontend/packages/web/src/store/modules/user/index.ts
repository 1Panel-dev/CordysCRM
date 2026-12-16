import { defineStore } from 'pinia';

import { useI18n } from '@lib/shared/hooks/useI18n';
import { getGenerateId } from '@lib/shared/method';
import { clearToken, setToken } from '@lib/shared/method/auth';
import { removeRouteListener } from '@lib/shared/method/route-listener';
import type { ApiKeyItem } from '@lib/shared/models/system/business';
import type { LoginParams } from '@lib/shared/models/system/login';
import type { UserInfo } from '@lib/shared/models/user';

import NotifyContent from '@/views/system/message/components/notifyContent.vue';

import { getApiKeyList, isLogin, login, signout } from '@/api/modules';
import useDiscreteApi from '@/hooks/useDiscreteApi';
import useUser from '@/hooks/useUser';
import router from '@/router';
import useAppStore from '@/store/modules/app/index';
import useLicenseStore from '@/store/modules/setting/license';
import { getFirstRouteNameByPermission, hasAnyPermission } from '@/utils/permission';

import type { NotificationOptions, NotificationReactive } from 'naive-ui';
import type { RouteLocationRaw } from 'vue-router';

const { notification } = useDiscreteApi();

export interface UserState {
  loginType: string[];
  userInfo: UserInfo;
  clientIdRandomId: string; // 客户端随机id
  notify: NotificationReactive | null;
  apiKeyList: ApiKeyItem[];
}

const useUserStore = defineStore('user', {
  persist: true,
  state: (): UserState => ({
    loginType: [],
    userInfo: {
      id: '',
      name: '',
      email: '',
      password: '',
      enable: true,
      createTime: 0,
      updateTime: 0,
      language: '',
      lastOrganizationId: '',
      phone: '',
      source: '',
      createUser: '',
      updateUser: '',
      platformInfo: '',
      avatar: '',
      permissionIds: [],
      organizationIds: [],
      csrfToken: '',
      sessionId: '',
      roles: [],
      departmentId: '',
      departmentName: '',
      defaultPwd: false,
    },
    clientIdRandomId: '',
    notify: null,
    apiKeyList: [],
  }),

  getters: {
    isAdmin(state: UserState) {
      return state.userInfo.id === 'admin';
    },
    getScopedValue(state: UserState) {
      const hasAllScopedData = state.userInfo.roles.some((e: any) => e?.dataScope === 'ALL');
      const hasDepScopedData = state.userInfo.roles.some(
        (e: any) => e?.dataScope === 'DEPT_AND_CHILD' || e.dataScope === 'DEPT_CUSTOM'
      );
      if (hasAllScopedData || this.isAdmin) {
        return 'ALL';
      }
      if (hasDepScopedData) {
        return 'DEPARTMENT';
      }
      return 'SELF';
    },
  },
  actions: {
    // 设置用户信息
    setInfo(info: UserInfo) {
      this.$patch({ userInfo: info });
    },
    async login(params: LoginParams) {
      try {
        const res = await login(params);
        setToken(res.sessionId, res.csrfToken);
        useLicenseStore().resetLicenseValidation();
        this.setInfo(res);
        const appStore = useAppStore();
        const lastOrganizationId = res.lastOrganizationId ?? res.organizationIds[0] ?? '';
        this.clientIdRandomId = getGenerateId();
        appStore.setOrgId(lastOrganizationId);
      } catch (error) {
        clearToken();
        throw error;
      }
    },
    // 登出回调
    logoutCallBack(destination: RouteLocationRaw = { name: 'login' }) {
      const appStore = useAppStore();
      const licenseStore = useLicenseStore();
      if (!licenseStore.hasLicense()) {
        appStore.resetPageConfig();
      }
      licenseStore.resetLicenseValidation();
      // 会话已注销，仅关闭本地消息流，避免再次请求需要认证的关闭接口。
      appStore.disconnectSystemMessageSSE(false);
      this.destroySystemNotify();
      // 重置用户信息
      this.$reset();
      clearToken();

      removeRouteListener();
      appStore.hideLoading();
      return router.push(destination);
    },
    // 登出
    async logout(silence = false, destination?: RouteLocationRaw) {
      try {
        const { t } = useI18n();
        if (!silence) {
          const appStore = useAppStore();
          appStore.showLoading(t('message.loggingOut'));
        }
        await signout();
      } finally {
        // 离开业务页后才完成登出，避免后续整页刷新重新加载旧路由。
        await this.logoutCallBack(destination);
      }
    },
    // 获取登录认证方式
    async getAuthentication() {
      try {
        // const res = await getAuthenticationList();
        this.loginType = [];
      } catch (error) {
        // eslint-disable-next-line no-console
        console.log(error);
      }
    },
    qrCodeLogin(res: UserInfo) {
      try {
        if (!res) {
          return false;
        }
        setToken(res.sessionId, res.csrfToken);
        useLicenseStore().resetLicenseValidation();
        this.setInfo(res);
        const appStore = useAppStore();
        const lastOrganizationId = res.lastOrganizationId ?? res.organizationIds?.[0] ?? '';
        appStore.setOrgId(lastOrganizationId);
        this.clientIdRandomId = getGenerateId();
        return true;
      } catch (err) {
        // eslint-disable-next-line no-console
        console.log(err);
        clearToken();
        return false;
      }
    },
    async isLogin(isDisabledErrorTip = false) {
      try {
        const res = await isLogin(isDisabledErrorTip);
        if (!res) {
          return false;
        }
        setToken(res.sessionId, res.csrfToken);
        useLicenseStore().resetLicenseValidation();
        this.setInfo(res);
        const appStore = useAppStore();
        const lastOrganizationId = res.lastOrganizationId ?? res.organizationIds?.[0] ?? '';
        appStore.setOrgId(lastOrganizationId);
        return true;
      } catch (err) {
        // eslint-disable-next-line no-console
        console.log(err);
        return false;
      }
    },
    async checkIsLogin(isDisabledErrorTip = false) {
      const { isLoginPage } = useUser();
      const isLoginStatus = await this.isLogin(isDisabledErrorTip);
      if (isLoginStatus) {
        if (isLoginPage() && !this.userInfo.defaultPwd) {
          const currentRouteName = getFirstRouteNameByPermission(router.getRoutes());
          await router.push({ name: currentRouteName });
        }
      } else {
        // 先清理失效 Token，防止登录守卫把 login 再重定向到业务页。
        clearToken();
        if (!isLoginPage()) await router.replace({ name: 'login' });
      }
    },
    // 展示系统公告
    showSystemNotify() {
      const appStore = useAppStore();
      if (appStore.messageInfo.announcementDTOList?.length) {
        this.notify = notification.create({
          title: '',
          content: () => {
            return h(NotifyContent, {
              onClose: () => this.destroySystemNotify(),
            });
          },
          duration: undefined,
          maxCount: 1,
        } as NotificationOptions);
      }
    },
    destroySystemNotify() {
      if (typeof this.notify?.destroy === 'function') {
        this.notify?.destroy();
      }
    },
    async initApiKeyList() {
      if (!hasAnyPermission(['PERSONAL_API_KEY:READ'])) return;
      try {
        const res = await getApiKeyList();
        this.apiKeyList = res.map((item) => ({
          ...item,
          isExpire: item.forever ? false : item.expireTime < Date.now(),
          desensitization: true,
          showDescInput: false,
        }));
      } catch (error) {
        // eslint-disable-next-line no-console
        console.log(error);
      }
    },
  },
});

export default useUserStore;
