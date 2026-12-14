import { shallowRef } from 'vue'
import type { Administrator, Session, WelcomeSettings } from './models'

export const session = shallowRef<Session | null>(null)
export const loginError = shallowRef('')

export function endSession(message = '') {
  const active = session.value
  if (active) session.value = {
    ...active, authenticated: false, username: '', name: '', role: '', menus: [], csrfToken: '', managed: false, hasPassword: false,
  }
  loginError.value = message
}

export function errorMessage(reason: unknown) {
  return reason instanceof Error ? reason.message : '请求失败，请稍后重试'
}

type Query = Record<string, string | number>
interface RequestOptions {
  query?: Query
  method?: 'GET' | 'POST' | 'PATCH' | 'DELETE'
  body?: object
  signal?: AbortSignal
}

export async function request<T>(route: string, options: RequestOptions = {}): Promise<T> {
  const { query = {}, method = 'GET', body, signal } = options
  const active = session.value
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value !== '') params.set(key, String(value))
  }
  const search = params.toString()
  const url = '/api/admin/' + route + (search ? '?' + search : '')
  const headers = new Headers({ Accept: 'application/json' })
  if (body) headers.set('Content-Type', 'application/json')
  if (method !== 'GET' && active?.csrfToken) headers.set('X-CSRF-Token', active.csrfToken)
  const response = await fetch(url, {
    method, headers, signal, credentials: 'same-origin', cache: 'no-store',
    body: body && JSON.stringify(body),
  })
  if (!response.ok) {
    if (response.status === 401 && route !== 'login' && active && session.value === active) {
      endSession('会话已结束，请重新登录。')
    }
    if ((route === 'password' || route.endsWith('/password')) && [404, 405, 501].includes(response.status))
      throw new Error('密码操作不可用，请刷新账号列表并确认运营服务已升级。')
    if (route === 'welcome' && [404, 405, 501].includes(response.status)) throw new Error(welcomeUnavailable)
    const problem = await response.json().catch(() => null)
    throw new Error(problem?.message || '请求未完成（HTTP ' + response.status + '）')
  }
  return response.json()
}

export const welcomeUnavailable = '客服话术功能尚未启用，请确认后台服务已升级并完成数据库迁移 004-welcome.sql。'

export async function welcomeSettings(options: RequestOptions, action: '' | '/templates' | '/batch' = '') {
  try {
    const data = await request<WelcomeSettings>('welcome' + action, options)
    if (!data?.available || !Array.isArray(data.templates) || !Array.isArray(data.overrides)) {
      throw new Error(welcomeUnavailable)
    }
    return data
  } catch (reason) {
    // Older deployments can serve the SPA fallback for an unknown API path.
    if (reason instanceof SyntaxError) throw new Error(welcomeUnavailable)
    throw reason
  }
}

export async function updatePassword(password: string, change: { target: Administrator } | { currentPassword: string }) {
  if (!password) throw new Error('请设置新密码。')
  const route = 'target' in change ? 'accounts/' + encodeURIComponent(change.target.id) + '/password' : 'password'
  const body = 'target' in change ? { password, version: change.target.version } : { currentPassword: change.currentPassword, password }
  try {
    const result = await request<{ ok: boolean }>(route, { method: 'POST', body })
    if (result?.ok !== true) throw new Error('密码修改未完成，请重试。')
  } catch (reason) {
    if (reason instanceof SyntaxError) throw new Error('密码操作不可用，请确认运营服务已升级。')
    throw reason
  }
}
