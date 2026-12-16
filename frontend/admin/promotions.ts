import type { Industry } from './models'

export interface PromotionDraft {
  industryCode: string
  staffIds: string[]
  pitch: string
}

export interface Promotion extends PromotionDraft {
  staffNames: Record<string, string>
  id: string
  code: string
  friends: number
  isDefault: boolean
  version: number
}

export type IndustryForm = Pick<Industry, 'code' | 'name' | 'enabled'>

export function industryFields(item: IndustryForm): IndustryForm {
  return { code: item.code.trim().toUpperCase(), name: item.name.trim(), enabled: item.enabled }
}

export function industryIssues(item: IndustryForm, existingCodes: string[], previousCode?: string) {
  const errors: Partial<Record<keyof IndustryForm, string>> = {}
  if (!item.name) errors.name = '请填写行业名称。'
  if (!previousCode) return errors
  if (!item.code) errors.code = '请填写行业编码。'
  else if (!/^[A-Za-z][A-Za-z0-9_-]{0,31}$/.test(item.code)) {
    errors.code = '请以英文字母开头，仅用字母、数字、连字符或下划线，最多 32 个字符。'
  } else if (item.code !== previousCode && existingCodes.includes(item.code)) errors.code = '该编码已存在，请更换编码。'
  return errors
}

export function boundStaffCount(industry: Industry) {
  return industry.staffCount ?? new Set(industry.staffIds).size
}

export function promotionFields(item: PromotionDraft): PromotionDraft {
  return { industryCode: item.industryCode, staffIds: [...new Set(item.staffIds)], pitch: item.pitch.trim() }
}

export function promotionIssues(item: PromotionDraft, industries: ReadonlyMap<string, Industry>, staff: ReadonlyMap<string, string>) {
  const errors: Partial<Record<keyof PromotionDraft, string>> = {}
  if (!industries.has(item.industryCode)) errors.industryCode = '请选择行业。'
  if (!item.staffIds.length) errors.staffIds = '请至少选择一个企微账号。'
  else if (item.staffIds.length > 100) errors.staffIds = '每个推广码最多绑定 100 名客服。'
  else if (item.staffIds.some(id => !staff.has(id) || !id || id.length > 64 || /[\s,，]/.test(id))) errors.staffIds = '请移除不可用的企微账号。'
  else if (item.staffIds.join(',').length > 1000) errors.staffIds = '所选企微账号过多，请减少数量。'
  if (!item.pitch) errors.pitch = '请填写推广话术。'
  else if (item.pitch.length > 1000) errors.pitch = '推广话术最多 1000 个字符。'
  return errors
}
