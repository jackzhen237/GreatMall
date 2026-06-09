<script setup lang="ts">
import { ref, nextTick } from 'vue'
import { agentChat, agentChatStream } from '@/api/agent'

const open = ref(false)
const messages = ref<{ role: string; content: string }[]>([
  { role: 'assistant', content: '你好！我是 AI 导购助手。你可以问我商品推荐、订单状态、配送问题。' }
])
const input = ref('')
const loading = ref(false)
const sessionId = ref<string | null>(null)

const send = async () => {
  const text = input.value.trim()
  if (!text || loading.value) return
  messages.value.push({ role: 'user', content: text })
  messages.value.push({ role: 'assistant', content: '' })
  input.value = ''
  loading.value = true
  await nextTick()

  const lastIdx = messages.value.length - 1
  agentChatStream(text, sessionId.value, (token) => {
    // 每收到一个 token 就追加到消息内容
    messages.value[lastIdx].content += token
    const el = document.getElementById('chat-list')
    if (el) el.scrollTop = el.scrollHeight
  }, (newSessionId) => {
    if (newSessionId) sessionId.value = newSessionId
    loading.value = false
  }, () => {
    // 流式失败，回退到非流式
    messages.value.pop() // 移除空的流式消息
    agentChat(text, sessionId.value || undefined).then((res: any) => {
      if (res?.sessionId) sessionId.value = res.sessionId
      messages.value.push({ role: 'assistant', content: res?.response || res?.data || '抱歉，我暂时无法回复。' })
    }).catch(() => {
      messages.value.push({ role: 'assistant', content: '网络异常，请稍后重试。' })
    }).finally(() => { loading.value = false })
  })
}
</script>

<template>
  <div class="ai-chat-widget">
    <!-- 浮动按钮 -->
    <button v-if="!open" class="ai-fab" @click="open = true">🤖</button>

    <!-- 聊天面板 -->
    <div v-else class="ai-panel">
      <div class="ai-header">
        <span>AI 导购助手</span>
        <button class="ai-close" @click="open = false">✕</button>
      </div>
      <div id="chat-list" class="ai-body">
        <div v-for="(m, i) in messages" :key="i" :class="['ai-msg', m.role]">
          {{ m.content }}
        </div>
        <div v-if="loading" class="ai-msg assistant">思考中...</div>
      </div>
      <div class="ai-footer">
        <input v-model="input" @keyup.enter="send" placeholder="问商品、查订单..." class="ai-input" />
        <button @click="send" :disabled="loading" class="ai-send">发送</button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.ai-chat-widget { position: fixed; bottom: 20px; right: 20px; z-index: 9999; font-family: sans-serif; }
.ai-fab { width: 56px; height: 56px; border-radius: 50%; background: linear-gradient(135deg, #667eea, #764ba2); border: none; font-size: 28px; cursor: pointer; box-shadow: 0 4px 16px rgba(0,0,0,.2); transition: transform .2s; }
.ai-fab:hover { transform: scale(1.1); }
.ai-panel { width: 360px; height: 500px; background: #fff; border-radius: 16px; box-shadow: 0 8px 32px rgba(0,0,0,.15); display: flex; flex-direction: column; overflow: hidden; }
.ai-header { background: linear-gradient(135deg, #667eea, #764ba2); color: #fff; padding: 12px 16px; display: flex; justify-content: space-between; font-weight: 600; }
.ai-close { background: none; border: none; color: #fff; font-size: 18px; cursor: pointer; }
.ai-body { flex: 1; overflow-y: auto; padding: 12px; display: flex; flex-direction: column; gap: 8px; }
.ai-msg { max-width: 85%; padding: 8px 12px; border-radius: 12px; font-size: 14px; line-height: 1.5; word-break: break-word; }
.ai-msg.user { align-self: flex-end; background: #667eea; color: #fff; }
.ai-msg.assistant { align-self: flex-start; background: #f0f0f0; color: #333; }
.ai-footer { display: flex; padding: 8px; border-top: 1px solid #eee; }
.ai-input { flex: 1; border: 1px solid #ddd; border-radius: 8px; padding: 8px 12px; font-size: 14px; outline: none; }
.ai-send { margin-left: 8px; padding: 8px 16px; background: #667eea; color: #fff; border: none; border-radius: 8px; cursor: pointer; }
</style>
