<script setup lang="ts">
import { ref, onMounted, onUnmounted, nextTick, watch } from 'vue'
import { getOrderChatHistory, sendOrderChat } from '@/api/orderChat'
import { ElMessage } from 'element-plus'

const props = defineProps<{ orderId: number; orderStatus: number }>()
const messages = ref<any[]>([])
const inputText = ref('')
const sessionId = ref('')
const sending = ref(false)
const chatBody = ref<HTMLElement | null>(null)
const expanded = ref(false)
let pollTimer: any = null

async function loadHistory() {
  try {
    const res: any = await getOrderChatHistory(props.orderId)
    messages.value = (res || []).filter((m: any) => m.type !== 'RIDER')
  } catch (e: any) {
    console.error('[Chat] 加载失败', e)
  }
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
    messages.value.push({ type: 'CUSTOMER', content: text, time: new Date().toISOString(), role: 'customer' })
    scrollBottom()
    const res: any = await sendOrderChat(props.orderId, 'customer', text, sessionId.value)
    sessionId.value = res?.sessionId || sessionId.value
    messages.value.push({ type: 'AI', content: res?.senderView || '', time: new Date().toISOString(), role: 'customer' })
    scrollBottom()
  } catch (e: any) {
    ElMessage.error(e.message || '发送失败')
  } finally { sending.value = false }
}

function msgClass(msg: any) {
  if (msg.type === 'CUSTOMER') return 'msg-me'
  if (msg.type === 'AI') return 'msg-ai'
  return 'msg-system'
}

function msgIcon(msg: any) {
  if (msg.type === 'CUSTOMER') return '💬'
  if (msg.type === 'AI') return '🤖'
  return '📋'
}

// 展开时加载历史 + 启动3秒轮询；收起时停止轮询
watch(() => expanded.value, (val) => {
  if (val) {
    loadHistory()
    pollTimer = setInterval(loadHistory, 3000)
  } else {
    clearInterval(pollTimer)
  }
})

// 订单状态变为配送中时自动展开
watch(() => props.orderStatus, (val) => {
  if (val === 2) { expanded.value = true }
})

onMounted(() => {
  if (props.orderStatus === 2 || props.orderStatus === 3) {
    expanded.value = true
  }
})

onUnmounted(() => clearInterval(pollTimer))
</script>

<template>
  <div class="order-chat">
    <div class="chat-header" style="cursor:pointer" @click="expanded = !expanded; if (expanded) loadHistory()">
      <span>🤖 智能履约助手</span>
      <span class="toggle">{{ expanded ? '收起' : '展开' }} ({{messages.length}}条)</span>
    </div>

    <div v-if="expanded" class="chat-panel">
      <div class="chat-body" ref="chatBody">
        <div v-if="messages.length === 0" class="chat-empty">
          🤖 您好！我是智能履约助手，您可以通过我与骑手沟通。<br/>
          骑手正在配送中，有任何问题都可以问我。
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

      <!-- 快捷问题 -->
      <div class="quick-row">
        <button class="quick-link" :disabled="sending" @click="inputText='到哪了？'; handleSend()">到哪了？</button>
        <button class="quick-link" :disabled="sending" @click="inputText='还要多久到？'; handleSend()">还要多久？</button>
        <button class="quick-link" :disabled="sending" @click="inputText='能改地址吗？'; handleSend()">能改地址吗？</button>
      </div>

      <div class="input-row">
        <input v-model="inputText" class="msg-input" placeholder="输入您的问题..."
               :disabled="sending" @keyup.enter="handleSend" />
        <button class="msg-send" :disabled="sending || !inputText.trim()" @click="handleSend">发送</button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.order-chat { margin: 1rem 0; border-radius: 8px; overflow: hidden; }
.chat-header { display: flex; justify-content: space-between; align-items: center; padding: 0.75rem 1rem; background: linear-gradient(135deg, #FF6B00, #FF8C33); color: #fff; cursor: pointer; font-weight: 600; font-size: 0.9375rem; }
.chat-header .toggle { font-size: 0.8125rem; opacity: 0.8; }
.chat-panel { border: 1px solid #FFE0CC; border-top: none; }
.chat-body { max-height: 350px; overflow-y: auto; padding: 0.75rem; background: #fafafa; }
.chat-empty { text-align: center; font-size: 0.8125rem; color: #999; padding: 2rem 1rem; line-height: 1.8; }
.chat-msg { display: flex; gap: 0.4rem; margin-bottom: 0.75rem; }
.msg-icon { flex-shrink: 0; width: 22px; text-align: center; font-size: 0.875rem; }
.msg-bubble { max-width: 85%; padding: 0.5rem 0.7rem; border-radius: 10px; }
.msg-text { font-size: 0.875rem; line-height: 1.5; }
.msg-time { font-size: 0.625rem; color: #bbb; margin-top: 0.2rem; }
.msg-me .msg-bubble { background: #FFF3E0; margin-left: auto; }
.msg-ai .msg-bubble { background: #fff; border: 1px solid #e8e8e8; }
.msg-system .msg-bubble { background: #F0FDF4; border: 1px solid #BBF7D0; width: 100%; text-align: center; }
.msg-system .msg-text { color: #166534; font-size: 0.75rem; }
.typing { color: #999; font-style: italic; }
.quick-row { display: flex; gap: 0.5rem; padding: 0.4rem 0.75rem; background: #fff; border-top: 1px solid #f0f0f0; }
.quick-link { padding: 0.25rem 0.6rem; border: 1px solid #ddd; background: #fafafa; border-radius: 14px; font-size: 0.75rem; color: #666; cursor: pointer; }
.quick-link:disabled { opacity: 0.4; }
.input-row { display: flex; gap: 0.5rem; padding: 0.6rem 0.75rem; background: #fff; border-top: 1px solid #f0f0f0; }
.msg-input { flex: 1; padding: 0.5rem 0.6rem; border: 1px solid #ddd; border-radius: 8px; font-size: 0.875rem; outline: none; }
.msg-input:disabled { background: #f5f5f5; }
.msg-send { padding: 0.5rem 1rem; background: #FF6B00; color: #fff; border: none; border-radius: 8px; font-size: 0.875rem; cursor: pointer; font-weight: 600; }
.msg-send:disabled { background: #ccc; cursor: not-allowed; }
</style>
