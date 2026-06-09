<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/useAuthStore'

const router = useRouter()
const authStore = useAuthStore()
const username = ref('')
const password = ref('')
const rememberMe = ref(false)
const loading = ref(false)
const errorMsg = ref('')

const handleLogin = async () => {
  if (!username.value || !password.value) { errorMsg.value = '请输入用户名和密码'; return }
  loading.value = true; errorMsg.value = ''
  try {
    await authStore.login(username.value, password.value)
    router.push('/')
  } catch (e: any) {
    errorMsg.value = e.message || '用户名或密码错误'
  } finally { loading.value = false }
}
</script>

<template>
  <div class="login-page">
    <div class="login-container">
      <div class="login-card">
        <div class="login-header">
          <span class="logo-icon">🛒</span>
          <h1 class="login-title">即时零售</h1>
          <p class="login-subtitle">欢迎回来，请登录</p>
        </div>
        
        <form class="login-form" @submit.prevent="handleLogin">
          <div class="form-group">
            <label class="form-label">用户名</label>
            <div class="input-wrapper">
              <span class="input-icon">👤</span>
              <input
                v-model="username"
                type="text"
                class="form-input"
                placeholder="请输入用户名"
              />
            </div>
          </div>

          <div class="form-group">
            <label class="form-label">密码</label>
            <div class="input-wrapper">
              <span class="input-icon">🔒</span>
              <input
                v-model="password"
                type="password"
                class="form-input"
                placeholder="请输入密码"
              />
            </div>
          </div>

          <div v-if="errorMsg" class="error-msg">{{ errorMsg }}</div>
          
          <div class="form-options">
            <label class="checkbox-label">
              <input type="checkbox" v-model="rememberMe" />
              <span>记住我</span>
            </label>
            <button type="button" class="forgot-btn">忘记密码?</button>
          </div>
          
          <button type="submit" :disabled="loading" class="login-btn">
            <span v-if="loading" class="loading-spinner">⏳</span>
            <span>{{ loading ? '登录中...' : '登录' }}</span>
          </button>
        </form>
        
        <div class="login-footer">
          <span>还没有账号?</span>
          <router-link to="/register" class="register-btn">立即注册</router-link>
        </div>
        
        <div class="divider">
          <span>或</span>
        </div>
        
        <div class="social-login">
          <button class="social-btn">
            <span class="social-icon">📱</span>
            <span>手机号登录</span>
          </button>
        </div>
      </div>
      
      <div class="login-illustration">
        <div class="illustration-content">
          <span class="illustration-icon">🚀</span>
          <h3 class="illustration-title">30分钟极速送达</h3>
          <p class="illustration-desc">新鲜商品，即时配送</p>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  min-height: calc(100vh - 70px);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 2rem;
  background: linear-gradient(135deg, var(--color-primary) 0%, var(--color-secondary) 50%, var(--color-background) 50%);
}

.login-container {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 2rem;
  max-width: 900px;
  width: 100%;
  
  @media (max-width: 768px) {
    grid-template-columns: 1fr;
  }
}

.login-card {
  background: white;
  border-radius: var(--radius-xl);
  padding: 2.5rem;
  box-shadow: var(--shadow-xl);
}

.login-header {
  text-align: center;
  margin-bottom: 2rem;
}

.logo-icon {
  font-size: 3rem;
  display: block;
  margin-bottom: 0.5rem;
}

.login-title {
  font-family: var(--font-heading);
  font-size: 1.75rem;
  font-weight: 700;
  color: var(--color-primary);
  margin-bottom: 0.25rem;
}

.login-subtitle {
  font-size: 0.9375rem;
  color: #6B7280;
}

.login-form {
  display: flex;
  flex-direction: column;
  gap: 1.25rem;
}

.form-group {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
}

.form-label {
  font-size: 0.875rem;
  font-weight: 500;
  color: var(--color-foreground);
}

.input-wrapper {
  display: flex;
  align-items: center;
  background: var(--color-muted);
  border-radius: var(--radius-md);
  padding: 0 1rem;
}

.input-icon {
  font-size: 1rem;
  margin-right: 0.75rem;
}

.form-input {
  flex: 1;
  padding: 0.875rem 0;
  background: none;
  border: none;
  outline: none;
  font-size: 0.9375rem;
  color: var(--color-foreground);
}

.form-input::placeholder {
  color: #9CA3AF;
}

.form-options {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.checkbox-label {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  font-size: 0.875rem;
  color: #6B7280;
  cursor: pointer;
}

.checkbox-label input {
  width: 18px;
  height: 18px;
}

.error-msg {
  padding: 0.75rem 1rem;
  background: #FEF2F2;
  border: 1px solid #FECACA;
  border-radius: var(--radius-md);
  color: #DC2626;
  font-size: 0.875rem;
  text-align: center;
}

.forgot-btn {
  background: none;
  border: none;
  font-size: 0.875rem;
  color: var(--color-primary);
  cursor: pointer;
  transition: color var(--transition-fast);

  &:hover {
    color: var(--color-accent);
  }
}

.login-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.5rem;
  padding: 0.875rem;
  background: var(--color-primary);
  color: white;
  border: none;
  border-radius: var(--radius-md);
  font-weight: 600;
  font-size: 1rem;
  cursor: pointer;
  transition: all var(--transition-normal);
  
  &:hover:not(:disabled) {
    background: var(--color-secondary);
    transform: translateY(-2px);
    box-shadow: var(--shadow-md);
  }
  
  &:disabled {
    background: #9CA3AF;
    cursor: not-allowed;
  }
}

.loading-spinner {
  animation: spin 1s linear infinite;
}

@keyframes spin {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}

.login-footer {
  display: flex;
  justify-content: center;
  gap: 0.5rem;
  margin-top: 1.5rem;
}

.login-footer span {
  font-size: 0.875rem;
  color: #6B7280;
}

.register-btn {
  background: none;
  border: none;
  font-size: 0.875rem;
  color: var(--color-primary);
  font-weight: 600;
  cursor: pointer;
  transition: color var(--transition-fast);
  
  &:hover {
    color: var(--color-accent);
  }
}

.divider {
  display: flex;
  align-items: center;
  gap: 1rem;
  margin: 1.5rem 0;
  
  &::before, &::after {
    content: '';
    flex: 1;
    height: 1px;
    background: var(--color-muted);
  }
}

.divider span {
  font-size: 0.875rem;
  color: #9CA3AF;
}

.social-login {
  display: flex;
  gap: 0.75rem;
}

.social-btn {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.5rem;
  padding: 0.75rem;
  background: var(--color-muted);
  border: none;
  border-radius: var(--radius-md);
  font-size: 0.875rem;
  color: var(--color-foreground);
  cursor: pointer;
  transition: all var(--transition-fast);
  
  &:hover {
    background: var(--color-border);
  }
}

.social-icon {
  font-size: 1rem;
}

.login-illustration {
  display: none;
  
  @media (min-width: 768px) {
    display: flex;
    align-items: center;
    justify-content: center;
  }
}

.illustration-content {
  text-align: center;
  color: white;
}

.illustration-icon {
  font-size: 6rem;
  display: block;
  margin-bottom: 1.5rem;
  animation: float 3s ease-in-out infinite;
}

@keyframes float {
  0%, 100% { transform: translateY(0); }
  50% { transform: translateY(-20px); }
}

.illustration-title {
  font-family: var(--font-heading);
  font-size: 2rem;
  font-weight: 700;
  margin-bottom: 0.5rem;
}

.illustration-desc {
  font-size: 1rem;
  opacity: 0.9;
}
</style>