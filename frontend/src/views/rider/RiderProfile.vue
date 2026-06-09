<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRiderStore } from '@/stores/useRiderStore'
import { updateRider } from '@/api/rider'
import { ElMessage } from 'element-plus'

const riderStore = useRiderStore()
const editing = ref(false)
const saving = ref(false)
const form = ref({ riderName: '', riderPhone: '' })

onMounted(async () => {
  await riderStore.fetchRiderInfo()
  if (riderStore.riderInfo) {
    form.value.riderName = riderStore.riderInfo.riderName || ''
    form.value.riderPhone = riderStore.riderInfo.riderPhone || ''
  }
})

async function save() {
  if (saving.value) return
  saving.value = true
  try {
    await updateRider({
      riderId: Number(riderStore.riderId),
      riderName: form.value.riderName,
      riderPhone: form.value.riderPhone
    })
    ElMessage.success('保存成功')
    editing.value = false
    await riderStore.fetchRiderInfo()
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="rider-profile">
    <h2>骑手资料</h2>
    <div class="profile-card">
      <div class="avatar">🏍️</div>
      <div class="info">
        <div v-if="!editing">
          <div class="name">{{ riderStore.riderInfo?.riderName || '未设置姓名' }}</div>
          <div class="phone">{{ riderStore.riderInfo?.riderPhone || '未设置手机' }}</div>
          <div class="rider-id">骑手ID: {{ riderStore.riderId }}</div>
        </div>
        <div v-else class="edit-form">
          <div class="form-item"><label>姓名</label><input v-model="form.riderName" /></div>
          <div class="form-item"><label>手机</label><input v-model="form.riderPhone" /></div>
        </div>
      </div>
      <button v-if="!editing" class="btn-edit" @click="editing = true">编辑</button>
    </div>
    <div v-if="editing" class="edit-actions">
      <button @click="editing = false">取消</button>
      <button class="btn-save" :disabled="saving" @click="save">{{ saving ? '保存中...' : '保存' }}</button>
    </div>

    <div class="stats-section" v-if="riderStore.riderInfo">
      <h3>配送统计</h3>
      <div class="stat-grid">
        <div class="stat-item">
          <div class="stat-num">{{ riderStore.riderInfo.totalDeliveries || 0 }}</div>
          <div class="stat-label">总订单</div>
        </div>
        <div class="stat-item">
          <div class="stat-num">{{ riderStore.riderInfo.avgMinutes || '--' }}</div>
          <div class="stat-label">平均配送(分钟)</div>
        </div>
        <div class="stat-item">
          <div class="stat-num">4.9</div>
          <div class="stat-label">评分</div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.rider-profile { max-width: 600px; margin: 0 auto; padding: 2rem 1.5rem; }
.rider-profile h2 { margin-bottom: 1rem; }
.profile-card { display: flex; align-items: center; gap: 1.5rem; padding: 1.5rem; background: #fff; border: 1px solid #eee; border-radius: 10px; }
.avatar { font-size: 3rem; }
.name { font-size: 1.25rem; font-weight: 600; }
.phone { color: #888; font-size: 0.9375rem; }
.rider-id { font-size: 0.75rem; color: #bbb; }
.btn-edit { margin-left: auto; padding: 0.35rem 1rem; border: 1px solid #ddd; background: #fff; border-radius: 6px; cursor: pointer; }
.edit-form { display: flex; flex-direction: column; gap: 0.5rem; }
.form-item label { display: block; font-size: 0.8125rem; margin-bottom: 0.15rem; }
.form-item input { padding: 0.4rem 0.5rem; border: 1px solid #ddd; border-radius: 4px; width: 200px; }
.edit-actions { display: flex; gap: 0.5rem; margin-top: 0.75rem; }
.edit-actions button { padding: 0.4rem 1rem; border: 1px solid #ddd; background: #fff; border-radius: 6px; cursor: pointer; }
.btn-save { background: #FF6B00 !important; color: #fff !important; border-color: #FF6B00 !important; }
.stats-section { margin-top: 2rem; }
.stats-section h3 { margin-bottom: 0.75rem; }
.stat-grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 1rem; }
.stat-item { text-align: center; padding: 1.25rem; background: #fff; border: 1px solid #eee; border-radius: 8px; }
.stat-num { font-size: 1.5rem; font-weight: 700; color: #FF6B00; }
.stat-label { font-size: 0.75rem; color: #888; margin-top: 0.25rem; }
</style>
