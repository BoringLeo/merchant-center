import { onBeforeUnmount, ref } from 'vue'

export function useNarrowScreen() {
  if (typeof window === 'undefined' || !window.matchMedia) return ref(false)
  const screen = window.matchMedia('(max-width: 640px)')
  const narrow = ref(screen.matches)
  function update() { narrow.value = screen.matches }
  screen.addEventListener('change', update)
  onBeforeUnmount(() => screen.removeEventListener('change', update))
  return narrow
}
