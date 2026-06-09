<script setup lang="ts">
import { ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useAuthStore } from '@/stores/useAuthStore'

const router = useRouter()
const route = useRoute()
const authStore = useAuthStore()
const isMenuOpen = ref(false)

const navItems = [
  { name: '首页', path: '/' },
  { name: '商品', path: '/products' },
  { name: '购物车', path: '/cart' },
  { name: '订单', path: '/orders' },
  { name: '领券', path: '/coupons' },
]

const isActive = (path: string) => route.path === path

function goTo(path: string) {
  router.push(path)
  isMenuOpen.value = false
}

function logout() {
  authStore.logout()
  router.push('/login')
}
</script>

<template>
  <nav class="navbar">
    <div class="navbar-container">
      <div class="navbar-brand" @click="goTo('/')">
        <span class="brand-icon">🛒</span>
        <span class="brand-text">即时零售</span>
      </div>

      <div class="navbar-links desktop">
        <button v-for="item in navItems" :key="item.path" :class="['nav-link', { active: isActive(item.path) }]" @click="goTo(item.path)">
          {{ item.name }}
        </button>
      </div>

      <div class="navbar-right">
        <template v-if="authStore.isLoggedIn">
          <span class="user-greeting">👤 已登录</span>
          <button class="nav-btn" @click="goTo('/profile')">个人中心</button>
          <button class="nav-btn logout" @click="logout">退出</button>
        </template>
        <button v-else class="login-btn" @click="goTo('/login')">登录</button>
      </div>

      <button class="mobile-menu-btn" @click="isMenuOpen = !isMenuOpen">
        {{ isMenuOpen ? '✕' : '☰' }}
      </button>
    </div>

    <div v-if="isMenuOpen" class="mobile-menu">
      <button v-for="item in navItems" :key="item.path" :class="['mobile-nav-link', { active: isActive(item.path) }]" @click="goTo(item.path)">
        {{ item.name }}
      </button>
      <template v-if="authStore.isLoggedIn">
        <button class="mobile-nav-link" @click="goTo('/profile')">个人中心</button>
        <button class="mobile-nav-link" @click="logout">退出</button>
      </template>
      <button v-else class="mobile-nav-link" @click="goTo('/login')">登录</button>
    </div>
  </nav>
</template>

<style scoped>
.navbar { position: fixed; top: 0; left: 0; right: 0; background: white; box-shadow: 0 1px 3px rgba(0,0,0,0.08); z-index: 100; }
.navbar-container { max-width: 1280px; margin: 0 auto; padding: 0 1rem; display: flex; align-items: center; height: 70px; }
.navbar-brand { display: flex; align-items: center; gap: 0.5rem; cursor: pointer; }
.brand-icon { font-size: 1.5rem; }
.brand-text { font-size: 1.25rem; font-weight: 700; color: #FF6B00; }
.navbar-links { display: flex; align-items: center; gap: 1.5rem; margin-left: 2rem; }
.nav-link { padding: 0.5rem 0.75rem; font-weight: 500; color: #333; background: none; border: none; border-radius: 8px; cursor: pointer; font-size: 0.9375rem; transition: all 0.2s; }
.nav-link:hover, .nav-link.active { color: #FF6B00; background: #FFF3E0; }
.navbar-right { margin-left: auto; display: flex; align-items: center; gap: 0.75rem; }
.user-greeting { font-size: 0.875rem; color: #555; }
.nav-btn { padding: 0.4rem 0.75rem; border: 1px solid #ddd; background: #fff; border-radius: 6px; cursor: pointer; font-size: 0.8125rem; }
.logout { color: #999; }
.login-btn { padding: 0.5rem 1.5rem; background: #FF6B00; color: #fff; border: none; border-radius: 8px; font-weight: 500; cursor: pointer; }
.mobile-menu-btn { display: none; padding: 0.5rem; background: none; border: none; font-size: 1.25rem; cursor: pointer; }
.mobile-menu { display: none; background: #fff; padding: 1rem; border-top: 1px solid #eee; }
.mobile-nav-link { display: block; width: 100%; padding: 0.75rem 1rem; text-align: left; background: none; border: none; border-radius: 8px; font-size: 1rem; color: #333; }
.mobile-nav-link:hover, .mobile-nav-link.active { color: #FF6B00; background: #FFF3E0; }
@media (max-width: 768px) { .navbar-links.desktop, .navbar-right { display: none; } .mobile-menu-btn { display: block; } .mobile-menu { display: block; } }
</style>
