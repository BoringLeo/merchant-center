const memory = new Map<string, string>()

function claimStorageKey(userId: string, industry: string, version?: number): string {
  return 'merchant.h5.claim.' + userId + '.' + industry + '.' + (version ?? 'legacy')
}

function readClaimKey(key: string) {
  const current = memory.get(key)
  if (current) return current
  try {
    return sessionStorage.getItem(key)
  } catch {
    return null
  }
}

// 发出请求前持久化。同一地推员、行业和配置版本在重试或再次查看时沿用同一凭据。
export function claimKeyFor(userId: string, industry: string, version?: number): string {
  const key = claimStorageKey(userId, industry, version)
  const existing = readClaimKey(key)
  if (existing) return existing
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  const value = Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('')
  memory.set(key, value)
  try {
    sessionStorage.setItem(key, value)
  } catch {
    // 受限 WebView 仍可在当前页面内重试。
  }
  return value
}

// 服务端明确拒绝旧凭据后才清理。普通网络异常仍使用原凭据重试。
export function expireClaimKey(userId: string, industry: string, version?: number) {
  const key = claimStorageKey(userId, industry, version)
  memory.delete(key)
  try {
    sessionStorage.removeItem(key)
  } catch {
    // 本页的缓存已清除。
  }
}
