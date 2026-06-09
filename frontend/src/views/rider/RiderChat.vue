<script setup lang="ts">
import { ref, onMounted, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getOrderChatHistory, sendOrderChat, sendQuickReply, getQuickReplies } from '@/api/orderChat'
import { getOrderDetail } from '@/api/order'
import { completeDelivery } from '@/api/rider'
import { useRiderStore } from '@/stores/useRiderStore'
import { ElMessage } from 'element-plus'

const route = useRoute()
const router = useRouter()
const riderStore = useRiderStore()

const orderId = Number(route.params.orderId)
const order = ref<any>(null)
const messages = ref<any[]>([])
const inputText = ref('')
const sessionId = ref('')
const sending = ref(false)
const completing = ref(false)
const quickReplies = ref<{ key: string; label: string }[]>([])
const chatBody = ref<HTMLElement | null>(null)

onMounted(async () => {
  try { order.value = await getOrderDetail(orderId) } catch { }
  try {
    const res: any = await getQuickReplies()
    quickReplies.value = res || []
  } catch { }
  await loadHistory()
})

async function loadHistory() {
  try {
    const res: any = await getOrderChatHistory(orderId)
    messages.value = (res || []).filter((m: any) => m.type !== 'CUSTOMER')
    scrollBottom()
  } catch { }
}

function scrollBottom() {
  nextTick(() => {
    if (chatBody.value) chatBody.value.scrollTop = chatBody.value.scrollHeight
  })
}

async function handleSend() {
  const text = inputText.value.trim()
  if (!text || sending.value) return
  sending.value = true
  inputText.value = ''
  try {
    messages.value.push({ type: 'RIDER', content: text, time: new Date().toISOString(), role: 'rider' })
    scrollBottom()
    const res: any = await sendOrderChat(orderId, 'rider', text, sessionId.value)
    sessionId.value = res?.sessionId || sessionId.value
    messages.value.push({ type: 'AI', content: res?.senderView || '', time: new Date().toISOString(), role: 'rider' })
    scrollBottom()
  } catch (e: any) {
    ElMessage.error(e.message || '发送失败')
  } finally { sending.value = false }
}

async function handleQuickReply(key: string) {
  if (sending.value) return
  sending.value = true
  try {
    const label = quickReplies.value.find(q => q.key === key)?.label || key
    messages.value.push({ type: 'RIDER', content: label, time: new Date().toISOString(), role: 'rider' })
    scrollBottom()
    const res: any = await sendQuickReply(orderId, 'rider', key, sessionId.value)
    sessionId.value = res?.sessionId || sessionId.value
    messages.value.push({ type: 'AI', content: res?.senderView || '', time: new Date().toISOString(), role: 'rider' })
    scrollBottom()
  } catch (e: any) {
    ElMessage.error(e.message || '操作失败')
  } finally { sending.value = false }
}

async function handleComplete() {
  if (completing.value) return
  completing.value = true
  try {
    const res: any = await completeDelivery(orderId, riderStore.riderId, 25)
    ElMessage.success(res?.message || '配送完成')
    router.push('/rider')
  } catch (e: any) {
    ElMessage.error(e.message || '操作失败')
  } finally { completing.value = false }
}

function msgClass(msg: any) {
  if (msg.type === 'RIDER') return 'msg-rider'
  if (msg.type === 'AI') return 'msg-ai'
  if (msg.type === 'SYSTEM') return 'msg-system'
  return 'msg-ai'
}

function msgIcon(msg: any) {
  if (msg.type === 'RIDER') return '💬'
  if (msg.type === 'AI') return '🤖'
  return '📋'
}
</script>

<template>
  <div class="rider-chat-page">
    <!-- 订单信息 -->
    <div class="order-bar" v-if="order">
      <span class="back-btn" @click="router.push('/rider')">← 返回</span>
      <span class="order-id">#{{ order.id }}</span>
      <span class="receiver">👤 {{ order.receiverName }}</span>
      <span class="addr">📍 {{ order.receiverProvince }}{{ order.receiverCity }}{{ order.receiverDetailAddress }}</span>
    </div>

    <!-- 对话区 -->
    <div class="chat-body" ref="chatBody">
      <div v-if="!messages.length" class="chat-hint">
        <p>🤖 AI 智能履约助手已就绪</p>
        <p>您可以通过快捷回复或自由输入与用户沟通，AI 会帮您润色话术、安抚用户</p>
      </div>
      <div v-for="(msg, i) in messages" :key="i" :class="['chat-msg', msgClass(msg)]">
        <span class="msg-icon">{{ msgIcon(msg) }}</span>
        <div class="msg-bubble">
          <div class="msg-text">{{ msg.content }}</div>
          <div class="msg-time">{{ typeof msg.time === 'string' ? msg.time.substring(11, 16) : '' }}</div>
        </div>
      </div>
      <div v-if="sending" class="chat-msg msg-ai">
        <span class="msg-icon">🤖</span>
        <div class="msg-bubble"><div class="msg-text typing">AI 处理中...</div></div>
      </div>
    </div>

    <!-- 快捷回复 -->
    <div class="quick-bar">
      <button v-for="q in quickReplies" :key="q.key"
              class="quick-btn" :disabled="sending" @click="handleQuickReply(q.key)">
        {{ q.label }}
      </button>
    </div>

    <!-- 输入区 -->
    <div class="input-bar">
      <input v-model="inputText" class="chat-input" placeholder="输入消息，AI 将帮您润色话术..."
             :disabled="sending" @keyup.enter="handleSend" />
      <button class="send-btn" :disabled="sending || !inputText.trim()" @click="handleSend">
        {{ sending ? '...' : '发送' }}
      </button>
      <button class="complete-btn" :disabled="completing" @click="handleComplete">
        {{ completing ? '处理中' : '✅ 完成配送' }}
      </button>
    </div>
  </div>
</template>

<style scoped>
.rider-chat-page { display: flex; flex-direction: column; height: 100vh; max-width: 700px; margin: 0 auto; background: #f8f9fa; }
.order-bar { display: flex; align-items: center; gap: 0.75rem; padding: 0.75rem 1rem; background: #fff; border-bottom: 1px solid #eee; font-size: 0.8125rem; flex-shrink: 0; flex-wrap: wrap; }
.order-bar .back-btn { color: #FF6B00; cursor: pointer; font-weight: 600; }
.order-bar .order-id { font-weight: 700; }
.order-bar .receiver { color: #555; }
.order-bar .addr { color: #888; max-width: 200px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.chat-body { flex: 1; overflow-y: auto; padding: 1rem; }
.chat-hint { text-align: center; padding: 3rem 1rem; color: #999; font-size: 0.875rem; line-height: 1.8; }
.chat-msg { display: flex; gap: 0.5rem; margin-bottom: 1rem; }
.msg-icon { flex-shrink: 0; width: 28px; text-align: center; font-size: 1rem; }
.msg-bubble { max-width: 85%; padding: 0.6rem 0.75rem; border-radius: 10px; }
.msg-text { font-size: 0.9375rem; line-height: 1.5; white-space: pre-wrap; }
.msg-time { font-size: 0.6875rem; color: #999; margin-top: 0.25rem; }
.msg-rider .msg-bubble { background: #FFF3E0; margin-left: auto; }
.msg-ai .msg-bubble { background: #fff; border: 1px solid #e8e8e8; }
.msg-system .msg-bubble { background: #F0FDF4; border: 1px solid #BBF7D0; width: 100%; text-align: center; }
.msg-system .msg-text { color: #166534; font-size: 0.8125rem; }
.typing { color: #999; font-style: italic; }
.quick-bar { display: flex; gap: 0.5rem; padding: 0.5rem 1rem; overflow-x: auto; flex-shrink: 0; background: #fff; border-top: 1px solid #eee; }
.quick-btn { flex-shrink: 0; padding: 0.4rem 0.75rem; border: 1px solid #FF6B00; background: #fff; color: #FF6B00; border-radius: 20px; font-size: 0.8125rem; cursor: pointer; white-space: nowrap; }
.quick-btn:disabled { opacity: 0.5; cursor: not-allowed; }
.quick-btn:active { background: #FFF3E0; }
.input-bar { display: flex; gap: 0.5rem; padding: 0.75rem 1rem; background: #fff; border-top: 1px solid #eee; flex-shrink: 0; }
.chat-input { flex: 1; padding: 0.6rem 0.75rem; border: 1px solid #ddd; border-radius: 8px; font-size: 0.9375rem; outline: none; }
.chat-input:disabled { background: #f5f5f5; }
.send-btn { padding: 0.6rem 1.25rem; background: #FF6B00; color: #fff; border: none; border-radius: 8px; font-weight: 600; cursor: pointer; }
.send-btn:disabled { background: #ccc; cursor: not-allowed; }
.complete-btn { padding: 0.6rem 1rem; background: #10B981; color: #fff; border: none; border-radius: 8px; font-weight: 600; cursor: pointer; font-size: 0.8125rem; white-space: nowrap; }
.complete-btn:disabled { background: #ccc; cursor: not-allowed; }
</style>
