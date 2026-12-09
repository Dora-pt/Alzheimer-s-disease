import { defineStore } from 'pinia'
export const useAppStore = defineStore('app', {
  state: () => ({
    fontSize: 'normal' as 'normal' | 'large'
  })
})
