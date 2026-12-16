import type { Industry, StaffOption, WelcomeSettings } from '../models'

export function filterStaff(staff: StaffOption[], query: string) {
  const term = query.trim().toLowerCase()
  return staff.filter(row => row.id.toLowerCase().includes(term) || row.name.toLowerCase().includes(term))
}

export function welcomeCatalog(items: Industry[], data: WelcomeSettings) {
  const members = new Map(items.map(item => [item.code, new Set(item.staffIds)]))
  for (const binding of data.bindings ?? []) members.get(binding.industryCode)?.add(binding.staffId)
  const defaults = new Map(data.staffDefaults?.map(rule => [rule.staffId, rule]))
  const overrides = new Map<string, Map<string, WelcomeSettings['overrides'][number]>>()
  for (const rule of data.overrides) {
    const rules = overrides.get(rule.industryCode) ?? new Map()
    rules.set(rule.staffId, rule)
    overrides.set(rule.industryCode, rules)
  }
  function resolve(id: string, item?: Industry) {
    const staff = defaults.get(id)
    const custom = item ? overrides.get(item.code)?.get(id) : staff
    const rule = custom ?? staff
    return { custom: !!custom, enabled: rule?.enabled ?? true, parts: rule?.parts ?? [item?.welcomeText ?? ''] }
  }
  function revision(staffId: string) {
    return { staffId, version: defaults.get(staffId)?.version ?? 0 }
  }
  return { members, resolve, revision }
}

export function validateParts(parts: string[], required: boolean) {
  if (!required && parts.every(part => !part.trim())) return ''
  if (!parts.length || parts.length > 10) return '请配置 1 至 10 段欢迎语。'
  if (parts.some(part => !part.trim())) return '请填写每段欢迎语，或删除空白段落。'
  if (parts.join('\n').length > 1000) return '合并后的文字含换行不能超过 1000 个字符。'
  return ''
}

export function validateTemplateName(name: string, templates: WelcomeSettings['templates'], previous?: string) {
  const value = name.trim()
  if (!value || value.length > 64 || /[\x00-\x1F\x7F-\x9F]/.test(value)) return '模板名称须为 1 至 64 个字符，不得包含控制字符'
  if (value !== previous && templates.some(item => item.name === value)) return '模板名称已存在'
  return ''
}

export function filterTemplates(templates: WelcomeSettings['templates'], query: string) {
  const term = query.trim().toLowerCase()
  if (!term) return templates
  return templates.filter(item => [item.name, ...item.parts].some(text => text.toLowerCase().includes(term)))
}
