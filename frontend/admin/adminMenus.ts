import type { Session } from './models'

export const menuLabels = {
  promoters: '地推人员账号', industries: '行业管理', promotions: '推广码配置',
  welcome: '企微客服账号管理', accounts: '平台管理员账号',
  overview: '运营总览', conversions: '获客明细', monitor: '服务监控', events: '事件日志',
} as const
export type MenuKey = keyof typeof menuLabels
const main = ['promoters', 'industries', 'promotions', 'welcome', 'accounts'] as const
const more = ['overview', 'conversions', 'monitor', 'events'] as const

export function hasMenu(user: Session | null, key: MenuKey) {
  return Boolean(user?.authenticated && Array.isArray(user.menus) && user.menus.includes(key))
}

export function navigation(user: Session | null) {
  const primary = main.filter(key => hasMenu(user, key))
  const secondary = more.filter(key => hasMenu(user, key))
  const allowed = [...primary, ...secondary]
  return {
    primary, secondary,
    resolve(hash: string): MenuKey | undefined {
      return allowed.find(key => key === hash) ?? allowed[0]
    },
  }
}

export function menuNames(menus: string[]) {
  return [...main, ...more].filter(key => Array.isArray(menus) && menus.includes(key)).map(key => menuLabels[key])
}
