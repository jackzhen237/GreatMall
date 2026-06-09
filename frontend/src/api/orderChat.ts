import api from './index'

export function getOrderChatHistory(orderId: number) {
  return api.get(`/api/agent/order/${orderId}/chat`)
}

export function sendOrderChat(orderId: number, role: string, message: string, sessionId?: string) {
  return api.post(`/api/agent/order/${orderId}/chat`, { role, message, sessionId })
}

export function sendQuickReply(orderId: number, role: string, quickKey: string, sessionId?: string) {
  return api.post(`/api/agent/order/${orderId}/quick-reply`, { role, quickKey, sessionId })
}

export function getQuickReplies() {
  return api.get('/api/agent/order/quick-replies')
}
