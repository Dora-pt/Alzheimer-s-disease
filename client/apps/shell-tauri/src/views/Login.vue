<template>
  <div class="login">
    <h2>老年认知评估系统</h2>
    <button @click="onLogin">
      登录（骨架示例）
    </button>
  </div>
</template>

<script setup lang="ts">
import { useAuthStore } from '../stores/auth'
import { useRouter } from 'vue-router'

const auth = useAuthStore()
const router = useRouter()
const onLogin = () => {
  // 骨架阶段使用示例会话；接入 /api/v1/auth/login 后替换为真实令牌
  auth.login({ token: 'mock-session-001', role: 'ASSESSOR' })
  router.push('/bnt')
}
</script>

<style scoped>
.login {
  display: flex;
  flex-direction: column;
  align-items: center;
  margin-top: 120px;
  gap: 1rem;
}
</style>
