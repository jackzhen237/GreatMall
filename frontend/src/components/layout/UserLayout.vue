<script setup lang="ts">
import NavBar from '@/components/NavBar.vue'
import FooterBar from '@/components/FooterBar.vue'
import AiChat from '@/components/AiChat.vue'
</script>

<template>
  <div class="user-layout">
    <NavBar />
    <main class="main-content">
      <router-view />
    </main>
    <FooterBar />
    <AiChat />
  </div>
</template>

<style scoped>
.user-layout { min-height: 100vh; display: flex; flex-direction: column; }
.main-content { flex: 1; padding-top: 70px; }
</style>
