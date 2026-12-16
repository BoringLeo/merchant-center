export interface LoginConfig {
  demo?: boolean
  loginUrl?: string | null
  loginNotice?: string | null
}

export interface Promoter {
  id: string
  displayName: string
  avatarUrl?: string | null
}

export interface Industry {
  version?: number
  code: string
  name: string
  pitch: string
}

export interface Channel {
  channelKey: string
  industryCode: string
  staffId: string
  staffCount?: number
  qrUrl: string
  demo?: boolean
}

export type PerformanceType = 'friend' | 'joined'

export interface PerformanceFilters {
  keyword: string
  startDate: string
  endDate: string
}

export interface Performance {
  summary: {
    friendToday: number
    friendTotal: number
    joinedToday: number
    joinedTotal: number
  }
  items: Array<{
    recordId: string
    merchantName: string
    merchantLabel: string
    industryName: string
    staffId?: string | null
    occurredAt: string
  }>
  page: number
  total: number
  pageSize: number
  hasMore: boolean
  nextCursor: string
}

export class PortalError extends Error {
  readonly status: number

  readonly code: string

  constructor(status: number, message: string, code = '') {
    super(message)
    this.status = status
    this.code = code
  }
}

export function messageOf(error: unknown): string {
  return error instanceof Error ? error.message : '请求失败，请稍后重试。'
}

async function request<T>(path: string, method = 'GET', body?: object, signal?: AbortSignal): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (body) headers['Content-Type'] = 'application/json'

  let response: Response
  try {
    response = await fetch(path, {
      method,
      headers,
      credentials: 'same-origin',
      cache: 'no-store',
      body: body && JSON.stringify(body),
      signal,
    })
  } catch {
    throw new PortalError(0, '网络连接失败，请检查网络后重试。')
  }
  const data = await response.json().catch(() => null)
  if (!response.ok || data === null) {
    const fallback = response.status === 401 ? '请重新登录。' : '请求失败，请稍后重试。'
    throw new PortalError(response.status, data?.message || fallback, data?.code)
  }
  return data as T
}

export const loginApi = {
  config: () => request<LoginConfig>('/api/config'),
  me: () => request<Promoter>('/api/me'),
  visit: () => request('/api/visit', 'POST'),
}

// 登录会话切换时取消上一位地推员的请求，避免迟到的响应覆盖当前页面。
export function createPortal(onExpired: (reason: string) => void) {
  const controller = new AbortController()
  const { signal } = controller

  async function send<T>(path: string, method = 'GET', body?: object): Promise<T> {
    try {
      return await request<T>(path, method, body, signal)
    } catch (error) {
      if (!signal.aborted && error instanceof PortalError && error.status === 401) {
        onExpired('登录已过期，请重新登录。')
      }
      throw error
    }
  }

  return {
    signal,
    cancel: () => controller.abort(),
    logout: () => send('/api/logout', 'POST'),
    industries: () => send<Industry[]>('/api/industries'),
    record: (code: string, action: 'select' | 'copy') =>
      send('/api/industries/' + encodeURIComponent(code) + '/' + action, 'POST'),
    claim: (industryCode: string, requestKey: string, version?: number) =>
      send<Channel>('/api/claims', 'POST', { industryCode, requestKey, version }),
    async performance(type: PerformanceType, filters?: PerformanceFilters, page = 1, cursor = '') {
      const params = new URLSearchParams({
        type, period: filters ? 'total' : 'today', page: String(page), pageSize: '20',
      })
      if (cursor) params.set('cursor', cursor)
      if (filters) {
        for (const [key, value] of Object.entries(filters)) {
          if (value) params.set(key, value)
        }
      }
      const data = await send<Performance>('/api/me/performance?' + params)
      // 旧服务忽略 period，会把历史记录混入今日列表。
      if (typeof data.hasMore !== 'boolean' || data.items.some(item => !item.recordId)) {
        throw new Error('当前推广服务版本过旧，无法区分今日和历史记录。请升级服务后重试。')
      }
      if (data.hasMore && (!data.nextCursor || data.nextCursor === cursor || !data.items.length)) {
        throw new Error('分页信息异常，请刷新列表后重试。')
      }
      return data
    },
  }
}

export type Portal = ReturnType<typeof createPortal>
