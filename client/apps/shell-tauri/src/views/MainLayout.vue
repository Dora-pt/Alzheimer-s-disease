<template>
  <div class="layout">
    <header class="header">
      <span>认知评估平台</span>
      <nav>
        <router-link to="/bnt">BNT 图卡测试</router-link>
        <router-link to="/mmse">MMSE 量表</router-link>
        <button @click="onLogout">
          退出
        </button>
      </nav>
    </header>
    <main class="content">
      <router-view />
    </main>
  </div>
</template>

<script setup lang="ts">
import { useAuthStore } from '../stores/auth'
import { useRouter } from 'vue-router'

const auth = useAuthStore()
const router = useRouter()
const onLogout = () => {
  auth.logout()
  router.push('/login')
}
</script>

<style scoped>
.layout { height: 100vh; display: flex; flex-direction: column; }
.header { display: flex; justify-content: space-between; padding: 0.6rem 1rem; border-bottom: 1px solid #e5e7eb; gap: 1rem; }
.content { flex: 1; padding: 1rem; overflow: auto; }
nav { display: flex; gap: 1rem; align-items: center; }
</style>
