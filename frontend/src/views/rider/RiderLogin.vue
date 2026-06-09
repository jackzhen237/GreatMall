<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { memberLogin } from '@/api/auth'
import { useRiderStore } from '@/stores/useRiderStore'

const router = useRouter()
const riderStore = useRiderStore()
const username = ref('')
const password = ref('')
const loading = ref(false)
const errorMsg = ref('')

async function handleLogin() {
  if (!username.value || !password.value) { errorMsg.value = '请输入账号密码'; return }
  loading.value = true; errorMsg.value = ''
  try {
    const res: any = await memberLogin(username.value, password.value)
    const token = typeof res === 'string' ? res : res?.token || ''
    if (!token) { errorMsg.value = '登录失败：未获取到token'; return }
    localStorage.setItem('token', token)
    localStorage.setItem('riderToken', token)
    riderStore.loginRider(username.value, token)
    await riderStore.fetchRiderInfo()
    router.push('/rider')
  } catch (e: any) {
    errorMsg.value = e.message || '登录失败'
  } finally { loading.value = false }
}
</script>

<template>
  <div class="auth-page rider-bg">
    <div class="auth-card">
      <div class="rider-brand">🏍️ 骑手登录</div>
      <form @submit.prevent="handleLogin">
        <div class="form-item"><label>骑手账号</label><input v-model="username" placeholder="输入骑手账号" /></div>
        <div class="form-item"><label>密码</label><input v-model="password" type="password" placeholder="输入密码" /></div>
        <div v-if="errorMsg" class="error-msg">{{ errorMsg }}</div>
        <button type="submit" :disabled="loading" class="submit-btn rider-btn">{{ loading ? '登录中...' : '登录' }}</button>
      </form>
      <p class="switch-link">没有账号？联系管理员开通</p>
    </div>
  </div>
</template>

<style scoped>
.auth-page { min-height: 100vh; display: flex; align-items: center; justify-content: center; }
.rider-bg { background: linear-gradient(135deg, #FF6B00, #FF8C33); }
.auth-card { background: #fff; border-radius: 12px; padding: 2.5rem; width: 400px; box-shadow: 0 20px 60px rgba(0,0,0,0.15); }
.rider-brand { text-align: center; font-size: 1.5rem; font-weight: 700; margin-bottom: 1.5rem; color: #FF6B00; }
.form-item { margin-bottom: 1rem; }
.form-item label { display: block; margin-bottom: 0.35rem; font-size: 0.875rem; color: #555; }
.form-item input { width: 100%; padding: 0.65rem 0.75rem; border: 1px solid #ddd; border-radius: 6px; font-size: 0.9375rem; box-sizing: border-box; }
.error-msg { padding: 0.5rem; background: #FEF2F2; border: 1px solid #FECACA; border-radius: 6px; color: #DC2626; font-size: 0.8125rem; margin-bottom: 1rem; text-align: center; }
.submit-btn { width: 100%; padding: 0.75rem; border: none; border-radius: 8px; font-size: 1rem; font-weight: 600; cursor: pointer; }
.rider-btn { background: #FF6B00; color: #fff; }
.submit-btn:disabled { background: #aaa; }
.switch-link { text-align: center; margin-top: 1rem; font-size: 0.875rem; color: #888; }
</style>
