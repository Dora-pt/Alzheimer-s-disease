import { onBeforeUnmount, onMounted, ref } from 'vue'

/** 浏览器/WebView 在线状态；离线时写入内容一律仅走加密草稿。 */
export const useOnline = () => {
  const online = ref(typeof navigator === 'undefined' ? true : navigator.onLine)
  const refresh = () => {
    online.value = navigator.onLine
  }
  onMounted(() => {
    refresh()
    window.addEventListener('online', refresh)
    window.addEventListener('offline', refresh)
  })
  onBeforeUnmount(() => {
    window.removeEventListener('online', refresh)
    window.removeEventListener('offline', refresh)
  })
  return { online, refresh }
}
