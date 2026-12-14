import type { Channel } from './api'

export function secureImage(url: string): boolean {
  try {
    const source = new URL(url)
    return source.protocol === 'https:' && !source.port && !source.username && !source.password
  } catch {
    return false
  }
}

// 正式渠道只接受本次领码接口直接返回的企微图片，禁止把图片地址当作扫码内容二次编码。
export function contactImage(channel: Channel, industry: string) {
  if (channel.industryCode !== industry || (channel.demo !== undefined && channel.demo !== false)) {
    throw new Error('领码结果与当前行业或环境不匹配，请重试。')
  }
  if (secureImage(channel.qrUrl)) return channel.qrUrl
  throw new Error('客服二维码地址无效，请联系运营。')
}

// 采用本次取码实际分配的企微成员 UserID。缺失时不使用渠道、群号或其他客服代替。
export function contactStaffId(channel: Channel): string {
  const id = typeof channel.staffId === 'string' ? channel.staffId.trim() : ''
  if (!id || id.length > 64 || /[\s,，:/?&#=]/.test(id) || id === channel.channelKey) return '—'
  return id
}
