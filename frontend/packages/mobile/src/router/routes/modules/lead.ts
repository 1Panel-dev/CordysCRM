import { LeadRouteEnum } from '@/enums/routeEnum';

import { DEFAULT_LAYOUT } from '../base';
import type { AppRouteRecordRaw } from '../types';

const lead: AppRouteRecordRaw = {
  path: '/lead',
  name: LeadRouteEnum.LEAD,
  redirect: '/lead/index',
  component: DEFAULT_LAYOUT,
  meta: {
    permissions: ['CLUE_MANAGEMENT:READ', 'CLUE_MANAGEMENT_POOL:READ'],
  },
  children: [
    {
      path: 'index',
      name: LeadRouteEnum.LEAD_INDEX,
      component: () => import('@/views/lead/index.vue'),
      meta: {
        locale: 'menu.lead',
        permissions: ['CLUE_MANAGEMENT:READ', 'CLUE_MANAGEMENT_POOL:READ'],
        depth: 1,
        isCache: true,
      },
    },
    {
      path: 'detail',
      name: LeadRouteEnum.LEAD_DETAIL,
      component: () => import('@/views/lead/lead/detail.vue'),
      meta: {
        permissions: ['CLUE_MANAGEMENT:READ'],
        depth: 2,
        isCache: true,
      },
    },
    {
      path: 'moveToPool',
      name: LeadRouteEnum.MOVE_TO_POOL,
      component: () => import('@/views/lead/lead/moveToPool.vue'),
      meta: {
        permissions: ['CLUE_MANAGEMENT:READ'],
        depth: 2,
      },
    },
    {
      path: 'convert',
      name: LeadRouteEnum.CONVERT,
      component: () => import('@/views/lead/lead/convert.vue'),
      meta: {
        permissions: ['CLUE_MANAGEMENT:READ'],
        isCache: true,
        depth: 2,
      },
    },
    {
      path: 'poolDetail',
      name: LeadRouteEnum.LEAD_POOL_DETAIL,
      component: () => import('@/views/lead/pool/detail.vue'),
      meta: {
        permissions: ['CLUE_MANAGEMENT_POOL:READ'],
        isCache: true,
        depth: 2,
      },
    },
  ],
};

export default lead;
