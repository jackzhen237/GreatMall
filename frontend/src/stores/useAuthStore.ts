import { defineStore } from 'pinia'
import { ref } from 'vue'
import { memberLogin } from '@/api/auth'

export const useAuthStore = defineStore('auth', () => {
  const token = ref(localStorage.getItem('token') || '')
  const userInfo = ref<any>(null)
  const isLoggedIn = ref(!!token.value)

  async function login(username: string, password: string) {
    const res: any = await memberLogin(username, password)
    // response could be { token, tokenHead } object or raw string
    const t = typeof res === 'string' ? res : (res?.token || '')
    if (!t) throw new Error('登录失败：未获取到token')
    token.value = t
    localStorage.setItem('token', t)
    localStorage.setItem('username', username)
    isLoggedIn.value = true
    return t
  }

  async function fetchUserInfo() {
    try {
      const { default: api } = await import('@/api/index')
      const info = await api.get('/sso/info')
      userInfo.value = info
    } catch { /* ignore */ }
  }

  function logout() {
    token.value = ''
    userInfo.value = null
    isLoggedIn.value = false
    localStorage.removeItem('token')
    localStorage.removeItem('username')
  }

  return { token, userInfo, isLoggedIn, login, fetchUserInfo, logout }
})
