import type { Administrator, Session } from './models'

export function filterAdministrators(items: Administrator[], keyword: string, role: string, status: string) {
  const key = keyword.trim().toLowerCase()
  const digits = key.replace(/[\s-]+/g, '')
  return items.filter(item =>
    (!role || role === item.role) &&
    (!status || item.enabled === (status === 'enabled')) &&
    (!key || item.name.toLowerCase().includes(key) || item.username.toLowerCase().includes(key)
      || (digits && item.phone?.includes(digits))),
  )
}

export function isManaged(item: Administrator) {
  return item.managed || item.id === 'system-admin'
}

export function canChangeAccess(item?: Administrator) {
  return !item || (!isManaged(item) && !item.current)
}

export function canChangeOwnPassword(user: Session | null) {
  return Boolean(user?.authenticated && user.csrfToken && user.hasPassword)
}

export function passwordAction(item: Administrator) {
  if (item.current) return item.hasPassword ? '修改密码' : ''
  if (isManaged(item)) return ''
  return item.hasPassword ? '重置密码' : '设置密码'
}

export type PasswordIssues = { password?: string; confirmation?: string; currentPassword?: string }
export const passwordSymbols = '!@#$%^&*()_+-=.?'
export const passwordMinLength = 8
export const passwordMaxLength = 30
export const passwordLengthHint = `${passwordMinLength} 至 ${passwordMaxLength} 位`

export function passwordIssues(password: string, confirmation: string, currentPassword?: string) {
  const errors: PasswordIssues = {}
  if (currentPassword !== undefined && (!currentPassword.trim() || currentPassword.length > 128))
    errors.currentPassword = '请输入当前密码。'
  if (password.length < passwordMinLength || password.length > passwordMaxLength)
    errors.password = `请输入 ${passwordLengthHint}密码。`
  else if ([...password].some(char => !/[a-zA-Z0-9]/.test(char) && !passwordSymbols.includes(char)))
    errors.password = '密码含有不支持的字符。'
  else {
    const classes = [/[A-Z]/.test(password), /[a-z]/.test(password), /[0-9]/.test(password),
      [...password].some(char => passwordSymbols.includes(char))]
    if (classes.filter(Boolean).length < 3) errors.password = '密码须包含至少三类字符。'
  }
  if (!confirmation) errors.confirmation = '请再次输入密码。'
  else if (password !== confirmation) errors.confirmation = '两次输入的密码不一致。'
  return errors
}

type Draft = Pick<Administrator, 'username' | 'name' | 'phone' | 'role'> & { password?: string }

export function accountFields(draft: Draft, initial?: Administrator): Draft & { enabled: boolean; version?: number } {
  return {
    username: initial?.username ?? draft.username.trim(),
    name: draft.name.trim(),
    phone: draft.phone.replace(/[\s-]/g, ''),
    role: initial && !canChangeAccess(initial) ? initial.role : draft.role,
    enabled: initial?.enabled ?? true,
    ...(initial ? { version: initial.version } : draft.password !== undefined ? { password: draft.password } : {}),
  }
}

export function accountIssues(item: ReturnType<typeof accountFields>, initial: Administrator | undefined,
                              confirmation: string) {
  const errors: Partial<Record<keyof Draft, string>> & PasswordIssues = {}
  if (!initial && !/^[A-Za-z0-9][A-Za-z0-9_.-]{1,63}$/.test(item.username)) {
    errors.username = '请以字母或数字开头，可用字母、数字、点、下划线和短横线，长度 2 至 64 位。'
  }
  if (!item.name || item.name.length > 64) errors.name = '请填写 64 字以内的管理员姓名。'
  if (item.phone && !/^1[3-9]\d{9}$/.test(item.phone)) errors.phone = '请输入 11 位手机号。'
  if (!item.role) errors.role = '请选择角色。'
  if (!initial) Object.assign(errors, passwordIssues(item.password ?? '', confirmation))
  return errors
}
