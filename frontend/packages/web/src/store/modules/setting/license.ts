import { defineStore } from 'pinia';
import dayjs from 'dayjs';

import { useI18n } from '@lib/shared/hooks/useI18n';
import { LicenseInfo } from '@lib/shared/models/system/authorizedManagement';

import { getLicense } from '@/api/modules';
import type { DialogOptionsConfig } from '@/hooks/useModal';

let licenseValidationPromise: Promise<boolean> | null = null;

const useLicenseStore = defineStore('license', {
  persist: {
    paths: ['licenseInfo', 'expiredDuring', 'expiredDays'],
  },
  state: (): {
    licenseInfo: LicenseInfo | null;
    expiredDuring: boolean;
    expiredDays: number;
    noLicenseFeature: string | null;
  } => ({
    licenseInfo: null,
    expiredDuring: false,
    expiredDays: 0,
    noLicenseFeature: null,
  }),
  actions: {
    setLicenseInfo(info: LicenseInfo) {
      this.licenseInfo = info;
    },
    removeLicenseStatus() {
      if (this.licenseInfo) {
        this.licenseInfo.status = null;
      }
      this.expiredDuring = false;
      this.expiredDays = 0;
    },
    hasLicense() {
      return this.licenseInfo?.status === 'valid';
    },
    isEnterpriseVersion() {
      return ['valid', 'expired'].includes(this.licenseInfo?.status || '');
    },
    getExpirationTime(resTime: string) {
      if (!this.isEnterpriseVersion()) {
        this.expiredDuring = false;
        this.expiredDays = 0;
        return;
      }

      if (!resTime && !this.hasLicense() && this.isEnterpriseVersion()) {
        this.expiredDuring = true;
        this.expiredDays = 0;
        return;
      }

      const today = dayjs().startOf('day'); // 今天的开始时间
      const expirationDate = dayjs(resTime).startOf('day'); // license到期日的开始时间

      // 计算天数差（不包含当天）
      const daysDifference = expirationDate.diff(today, 'day');
      if (daysDifference < 0) {
        // 已过期情况
        const daysExpired = Math.abs(daysDifference);
        this.expiredDays = -daysExpired; // 负数表示已过期天数
        this.expiredDuring = daysExpired <= 30; // 过期后只显示30天
      } else if (daysDifference === 0) {
        // 今天到期（显示"剩余1天"）
        this.expiredDays = 1;
        this.expiredDuring = true;
      } else if (daysDifference <= 29) {
        // 1-29天后到期（显示剩余天数+1）
        this.expiredDays = daysDifference + 1;
        this.expiredDuring = true;
      } else if (daysDifference === 30) {
        // 30天后到期（显示"剩余30天"）
        this.expiredDays = daysDifference + 1;
        this.expiredDuring = false;
      } else {
        // 31+天后到期
        this.expiredDays = daysDifference + 1;
        this.expiredDuring = false;
      }
    },
    // license校验
    async getValidateLicense(): Promise<boolean> {
      try {
        const result = await getLicense();
        // 检查返回结果是否有效，不存在license自身值
        if (!result || !result.status) {
          this.removeLicenseStatus();
          return true;
        }
        /* if (!result || !result.status || !result.license || !result.license.count) {
          return;
        } */
        this.setLicenseInfo(result);
        // 计算license时间
        if (result) {
          this.getExpirationTime(result.expired);
        }
        return true;
      } catch (error) {
        // 当前服务未能完成校验时，不按上次缓存的授权状态加载扩展接口。
        this.removeLicenseStatus();
        // eslint-disable-next-line no-console
        console.log(error);
        return false;
      }
    },
    // 请求失败时清空缓存，后续可重新校验
    async ensureLicenseValidated() {
      if (!licenseValidationPromise) {
        licenseValidationPromise = this.getValidateLicense();
      }
      const validated = await licenseValidationPromise;
      if (!validated) {
        licenseValidationPromise = null;
      }
    },
    resetLicenseValidation() {
      licenseValidationPromise = null;
    },
    setNoLicenseFeature(feature: string) {
      this.noLicenseFeature = feature;
    },
    clearNoLicenseFeature() {
      this.noLicenseFeature = null;
    },
    getNoLicenseModalConfig(): DialogOptionsConfig {
      const { t } = useI18n();
      return {
        title: t('common.tip'),
        type: 'warning',
        positiveText: t('common.gotIt'),
        positiveButtonProps: {
          type: 'primary',
        },
        content: () =>
          h('div', { class: 'flex flex-col gap-[8px]' }, [
            t('common.businessFeatureTip'),
            h(
              'a',
              { href: 'https://cordys.cn/pricing.html', target: '_blank', class: 'text-[var(--primary-8)]' },
              { default: () => 'https://cordys.cn/pricing.html' }
            ),
          ]),
        onPositiveClick: async () => {
          return Promise.resolve();
        },
      };
    },
  },
});

export default useLicenseStore;
