import { onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { errorMessage, request } from '../api'
import { date } from '../format'

export interface Account {
  id: string
  name: string
  enabled: boolean
  phone: string | null
  lastLoginAt: string | null
}

export interface Page<T> {
  items: T[]
  total: number
  page: number
  asOf?: string
}

export function phoneText(value?: string | null) {
  return value ? value.replace(/^(\d{3})(\d{4})(\d{4})$/, '$1 $2 $3') : '—'
}

export function minute(value?: string | null) {
  return value ? date(value).replaceAll('/', '-').slice(0, 16) : '—'
}

export function usePromoterPage<T extends Page<unknown>>(endpoint: string, filters: () => object) {
  const data = shallowRef<T>()
  const busy = ref(false)
  const keyword = ref('')
  const error = ref('')
  let pending: AbortController | undefined
  let timer: ReturnType<typeof setTimeout> | undefined

  function cancel() {
    clearTimeout(timer)
    pending?.abort()
  }
  onBeforeUnmount(cancel)

  async function load(page = 1, preserveSnapshot = false) {
    cancel()
    pending = new AbortController()
    const { signal } = pending
    busy.value = true
    error.value = ''
    try {
      const body = { ...filters(), keyword: keyword.value.trim(), page, asOf: preserveSnapshot ? data.value?.asOf : undefined }
      const result = await request<T>(endpoint, { method: 'POST', body, signal })
      if (!signal.aborted) data.value = result
    } catch (reason) {
      if (!signal.aborted) {
        error.value = errorMessage(reason)
        data.value = undefined
      }
    } finally {
      if (!signal.aborted) busy.value = false
    }
  }

  watch(keyword, () => {
    cancel()
    busy.value = true
    timer = setTimeout(() => load(), 260)
  })
  function refresh() { return load(data.value?.page || 1) }
  function move(page: number) { return load(page, true) }
  void load()
  return { data, busy, keyword, error, load, refresh, move }
}
