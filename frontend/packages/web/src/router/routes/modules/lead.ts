import { LeadRouteEnum } from '@/enums/routeEnum';

import { DEFAULT_LAYOUT } from '../base';
import type { AppRouteRecordRaw } from '../types';

const lead: AppRouteRecordRaw = {
  path: '/lead',
  name: LeadRouteEnum.LEAD_MANAGEMENT,
  redirect: '/lead/index',
  component: DEFAULT_LAYOUT,
  meta: {
    locale: 'module.leadManagement',
    permissions: ['CLUE_MANAGEMENT:READ', 'CLUE_MANAGEMENT_POOL:READ'],
    icon: 'iconicon_clue',
    hideChildrenInMenu: true,
    collapsedLocale: 'menu.lead',
  },
  children: [
    {
      path: 'index',
      name: LeadRouteEnum.LEAD_MANAGEMENT_LEAD,
      component: () => import('@/views/leadManagement/lead/index.vue'),
      meta: {
        locale: 'menu.lead',
        isTopMenu: true,
        permissions: ['CLUE_MANAGEMENT:READ'],
      },
    },
    {
      path: 'leadPool',
      name: LeadRouteEnum.LEAD_MANAGEMENT_POOL,
      component: () => import('@/views/leadManagement/leadPool/index.vue'),
      meta: {
        locale: 'module.leadPool',
        isTopMenu: true,
        permissions: ['CLUE_MANAGEMENT_POOL:READ'],
      },
    },
  ],
};

export default lead;
