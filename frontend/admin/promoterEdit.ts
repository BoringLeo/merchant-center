import type { Account } from './components/usePromoterPage'

export function phoneDigits(value: string | number) {
  return String(value).replace(/\D/g, '').slice(0, 11)
}

export function pasteDigits(current: string, start: number, end: number, text: string) {
  const digits = phoneDigits(text.trim().replace(/^\+86/, ''))
  if (!digits) return current
  const available = Math.max(0, 11 - (current.length - end + start))
  return current.slice(0, start) + digits.slice(0, available) + current.slice(end)
}

export function promoterFields(row: Account, name: string, phone: string, enabled: boolean) {
  return {
    name: name.trim(), phone, enabled,
    previousName: row.name, previousPhone: row.phone, previousEnabled: row.enabled,
  }
}

export function promoterIssue(name: string, phone: string) {
  if (!name.trim() || name.trim().length > 128 || /\p{Cc}/u.test(name.trim())) return '请填写 1 到 128 个字符的地推账号名'
  if (phone && !/^1[3-9]\d{9}$/.test(phone)) return '请输入正确的 11 位手机号'
  return ''
}
