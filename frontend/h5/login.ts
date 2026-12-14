import type { LoginConfig } from './api'

type Entry =
  | { kind: 'wechat'; url: string }
  | { kind: 'unavailable' }

export function isLoginConfig(config: unknown): config is LoginConfig {
  if (!config || typeof config !== 'object' || Array.isArray(config)) return false
  const { demo, loginUrl, loginNotice } = config as Partial<LoginConfig>
  return (demo === undefined || demo === false)
    && (loginUrl == null || typeof loginUrl === 'string')
    && (loginNotice == null || typeof loginNotice === 'string')
}

export function loginEntry(config: LoginConfig, origin: string): Entry {
  if (!isLoginConfig(config)) return { kind: 'unavailable' }
  try {
    const url = new URL(config.loginUrl || '/auth/wechat/start', origin)
    if (!url.username && !url.password && (
      (url.origin === origin && url.pathname === '/auth/wechat/start')
      || (url.origin === 'https://open.weixin.qq.com' && url.pathname === '/connect/oauth2/authorize')
    )) return { kind: 'wechat', url: url.href }
  } catch {
    // A malformed endpoint is a configuration error.
  }
  return { kind: 'unavailable' }
}
