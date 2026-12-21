import { shallowReactive } from 'vue';

import { getUserOptions } from '@/api/modules';

import type { MentionUser } from './types';

const CACHE_TTL = 60_000;

export interface MentionUsersState {
  users?: MentionUser[];
  updatedAt: number;
  loading: boolean;
}

// 缓存跟随编辑器实例，面板重新打开时复用数据和进行中的请求。
export default function useMentionUsers() {
  const enabled = shallowReactive<MentionUsersState>({ updatedAt: 0, loading: false });
  const all = shallowReactive<MentionUsersState>({ updatedAt: 0, loading: false });
  let requestId = 0;
  let enabledVersion = 0;

  async function refresh(state: MentionUsersState, includeDisabled: boolean) {
    requestId += 1;
    const id = requestId;
    state.loading = true;
    try {
      const users: MentionUser[] = await getUserOptions({ includeDisabled });
      const updatedAt = Date.now();
      if (includeDisabled) {
        all.users = users;
        all.updatedAt = updatedAt;
      }
      // 两种请求都能更新启用成员，快速切换时避免旧请求覆盖新结果。
      if (id > enabledVersion) {
        enabled.users = includeDisabled ? users.filter((user) => user.enable !== false) : users;
        enabled.updatedAt = updatedAt;
        enabledVersion = id;
      }
    } catch {
      // 保留已有数据和原过期时间，下次打开时重试。
    } finally {
      state.loading = false;
    }
  }

  return function loadUsers(includeDisabled: boolean) {
    const state = includeDisabled ? all : enabled;
    if (!state.loading && (!state.users || Date.now() - state.updatedAt >= CACHE_TTL)) {
      refresh(state, includeDisabled);
    }
    return state;
  };
}
