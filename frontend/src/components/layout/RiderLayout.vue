<script setup lang="ts">
import { useRouter } from 'vue-router'
import { useRiderStore } from '@/stores/useRiderStore'

const router = useRouter()
const riderStore = useRiderStore()

function logout() {
  riderStore.logoutRider()
  router.push('/rider/login')
}
</script>

<template>
  <div class="rider-layout">
    <header class="rider-header">
      <div class="header-left">
        <span style="font-size:1.5rem;margin-right:0.5rem;">🏍️</span>
        <strong>骑手端</strong>
      </div>
      <nav class="header-nav">
        <router-link to="/rider">接单面板</router-link>
        <router-link to="/rider/grab">抢单大厅</router-link>
        <router-link to="/rider/orders">订单管理</router-link>
        <router-link to="/rider/profile">个人中心</router-link>
      </nav>
      <div class="header-right">
        <span v-if="riderStore.riderInfo">骑手 {{ riderStore.riderInfo?.name || riderStore.riderId }}</span>
        <button class="logout-btn" @click="logout">退出</button>
      </div>
    </header>
    <main class="main-content">
      <router-view />
    </main>
  </div>
</template>

<style scoped>
.rider-layout { min-height: 100vh; background: #f5f5f5; }
.rider-header { display: flex; align-items: center; justify-content: space-between; padding: 0 1.5rem; height: 56px; background: #FF6B00; color: #fff; position: fixed; top: 0; left: 0; right: 0; z-index: 100; }
.header-nav { display: flex; gap: 1.5rem; }
.header-nav a { color: rgba(255,255,255,0.85); text-decoration: none; font-size: 0.9375rem; }
.header-nav a:hover, .header-nav a.router-link-active { color: #fff; font-weight: 600; }
.header-right { display: flex; align-items: center; gap: 1rem; font-size: 0.875rem; }
.logout-btn { background: rgba(255,255,255,0.2); border: 1px solid rgba(255,255,255,0.5); color: #fff; padding: 0.35rem 0.75rem; border-radius: 4px; cursor: pointer; }
.main-content { padding-top: 56px; min-height: calc(100vh - 56px); }
</style>
