export interface Session {
  role: string
  name?: string
  menus: string[]
  authenticated: boolean
  managed: boolean
  hasPassword: boolean
  username: string
  csrfToken: string
}

export interface AdminRole {
  code: string
  name: string
  menus: string[]
}

export interface Administrator {
  id: string
  username: string
  name: string
  phone: string
  role: string
  enabled: boolean
  lastLoginAt: string | null
  current: boolean
  version: number
  managed: boolean
  hasPassword: boolean
}

export interface LogRow {
  id: number
  createdAt: string
  service: string
  level: string
  event: string
  detail: string
  trace: string | null
  entity: string | null
}

export interface Dashboard {
  asOf: string
  business: { claims: number; channels: number; friends: number; joined: number }
  traffic: { requests: number; events: number; errors: number }
  activity: Record<string, number>
  trend: number[]
  services: { name: string; events: number; errors: number }[]
  exceptions: LogRow[]
}

export interface Page<T> {
  asOf: string
  hasMore: boolean
  items: T[]
}

export interface EventFilters {
  exact: string
  q: string
  trace: string
  event: string
  level: string
}

export interface ConversionFilters {
  view: 'active' | 'history'
  hours: string
  from: string
  to: string
  promoter: string
  industry: string
  staff: string
  type: string
}

interface Option {
  value: string
  label: string
}

export interface Dimensions {
  promoters: Option[]
  industries: Option[]
  staff: string[]
}

export interface Conversion {
  type: 'friend' | 'joined'
  at: string
  merchant: string
  merchantName?: string
  promoter: string | null
  promoterName: string | null
  industry: string | null
  industryName: string | null
  staff: string | null
  staffName?: string | null
  relationStatus?: string | null
  actionType?: string | null
  sourceType?: string | null
  channel: string | null
  groupId: string | null
}

export interface ConversionPage extends Page<Conversion> {
  view: ConversionFilters['view']
  friends: number
  joined: number
}

export interface ChannelRow {
  at: string
  channel: string
  promoter: string
  promoterName: string
  industry: string
  industryName: string
  staff: string
  groupId: string
  status: string
  request: string
}

export interface StaffOption {
  id: string
  name: string
}

export interface IndustryDraft {
  code: string
  name: string
  pitch: string
  staffIds: string[]
  enabled: boolean
  version: number
}

export interface Industry extends IndustryDraft {
  codeLockReason?: string
  groupDismissed?: boolean
  staffCount?: number
  welcomeText: string
  welcomeImage: string | null
  groupId: string
}

export interface WelcomeSettings {
  industries?: Industry[] | null
  staff?: StaffOption[] | null
  staffDefaults?: { staffId: string; enabled: boolean; parts: string[]; version: number }[] | null
  bindings?: { industryCode: string; staffId: string }[]
  available: boolean
  templates: { name: string; parts: string[] }[]
  overrides: { industryCode: string; staffId: string; enabled: boolean; parts: string[] }[]
}

export interface Promoter {
  id: string
  name: string
  enabled: boolean
  claims: number
  channels: number
  friends: number
  joined: number
}

export interface PromoterDetails {
  promoter: Promoter
  channels: { key: string; industry: string; staff: string; groupId: string; createdAt: string }[]
  friends: { key: string; channel: string; addedAt: string }[]
  joined: { key: string; groupId: string; joinedAt: string }[]
}
