import type { ConversionFilters } from './models'

export const services: Record<string, string> = {
  all: '全部服务',
  'promoter-service': '地推 H5 服务',
  'callback-service': '企微回调服务',
  'admin-service': '运营后台服务',
}

export const timeRanges = [
  { value: '1', label: '最近 1 小时' },
  { value: '24', label: '最近 24 小时' },
  { value: '168', label: '最近 7 天' },
  { value: '720', label: '最近 30 天' },
]

const clock = new Intl.DateTimeFormat('zh-CN', {
  timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit',
  hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false,
})

export function date(value: string | number) {
  return clock.format(new Date(value))
}

export function num(value: number | undefined) {
  return (value ?? 0).toLocaleString('zh-CN')
}

export function logType(level: string) {
  if (level === 'ERROR') return 'danger'
  if (level === 'WARN') return 'warning'
  return 'info'
}

export function blankEvents() {
  return { q: '', trace: '', event: '', level: '', exact: '' }
}

export function blankConversions(hours = '24'): ConversionFilters {
  return { view: 'active', hours, from: '', to: '', promoter: '', industry: '', staff: '', type: '' }
}
