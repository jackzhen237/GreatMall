<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { register, getAuthCode } from '@/api/auth'

const router = useRouter()
const username = ref('')
const password = ref('')
const confirmPwd = ref('')
const telephone = ref('')
const authCode = ref('')
const loading = ref(false)
const sending = ref(false)
const countdown = ref(0)
const errorMsg = ref('')

let timer: any = null

async function sendCode() {
  if (!telephone.value) { errorMsg.value = '请输入手机号'; return }
  sending.value = true
  try {
    await getAuthCode(telephone.value)
    countdown.value = 60
    timer = setInterval(() => { countdown.value--; if (countdown.value <= 0) clearInterval(timer) }, 1000)
  } catch { } finally { sending.value = false }
}

async function handleRegister() {
  if (!username.value || !password.value || !telephone.value || !authCode.value) {
    errorMsg.value = '请填写完整信息'; return
  }
  if (password.value !== confirmPwd.value) {
    errorMsg.value = '两次密码不一致'; return
  }
  loading.value = true; errorMsg.value = ''
  try {
    await register(username.value, password.value, telephone.value, authCode.value)
    router.push('/login')
  } catch (e: any) {
    errorMsg.value = e.message || '注册失败'
  } finally { loading.value = false }
}
</script>

<template>
  <div class="auth-page">
    <div class="auth-card">
      <h2>用户注册</h2>
      <form @submit.prevent="handleRegister">
        <div class="form-item"><label>用户名</label><input v-model="username" placeholder="请输入用户名" /></div>
        <div class="form-item"><label>手机号</label><input v-model="telephone" placeholder="请输入手机号" /></div>
        <div class="form-item"><label>验证码</label><div class="code-row"><input v-model="authCode" placeholder="验证码" /><button type="button" :disabled="sending || countdown > 0" @click="sendCode">{{ countdown > 0 ? `${countdown}s` : '获取验证码' }}</button></div></div>
        <div class="form-item"><label>密码</label><input v-model="password" type="password" placeholder="请输入密码" /></div>
        <div class="form-item"><label>确认密码</label><input v-model="confirmPwd" type="password" placeholder="请再次输入密码" /></div>
        <div v-if="errorMsg" class="error-msg">{{ errorMsg }}</div>
        <button type="submit" :disabled="loading" class="submit-btn">{{ loading ? '注册中...' : '注册' }}</button>
      </form>
      <p class="switch-link">已有账号？<router-link to="/login">去登录</router-link></p>
    </div>
  </div>
</template>

<style scoped>
.auth-page { min-height: 100vh; display: flex; align-items: center; justify-content: center; background: linear-gradient(135deg, #667eea, #764ba2); }
.auth-card { background: #fff; border-radius: 12px; padding: 2.5rem; width: 420px; box-shadow: 0 20px 60px rgba(0,0,0,0.15); }
.auth-card h2 { text-align: center; margin-bottom: 1.5rem; color: #333; }
.form-item { margin-bottom: 1rem; }
.form-item label { display: block; margin-bottom: 0.35rem; font-size: 0.875rem; color: #555; }
.form-item input { width: 100%; padding: 0.65rem 0.75rem; border: 1px solid #ddd; border-radius: 6px; font-size: 0.9375rem; box-sizing: border-box; }
.code-row { display: flex; gap: 0.5rem; }
.code-row input { flex: 1; }
.code-row button { white-space: nowrap; padding: 0.5rem 0.75rem; background: #667eea; color: #fff; border: none; border-radius: 6px; cursor: pointer; font-size: 0.8125rem; }
.code-row button:disabled { background: #aaa; }
.error-msg { padding: 0.5rem; background: #FEF2F2; border: 1px solid #FECACA; border-radius: 6px; color: #DC2626; font-size: 0.8125rem; margin-bottom: 1rem; text-align: center; }
.submit-btn { width: 100%; padding: 0.75rem; background: #667eea; color: #fff; border: none; border-radius: 8px; font-size: 1rem; font-weight: 600; cursor: pointer; }
.submit-btn:disabled { background: #aaa; }
.switch-link { text-align: center; margin-top: 1rem; font-size: 0.875rem; color: #888; }
.switch-link a { color: #667eea; }
</style>
