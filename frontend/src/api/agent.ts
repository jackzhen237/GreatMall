import api from './index'

/** 对话（自动管理会话） */
export function agentChat(message: string, sessionId?: string) {
  if (sessionId) {
    return api.post(`/api/agent/chat/${sessionId}`, { message })
  }
  return api.post('/api/agent/chat', { message })
}

/** 流式对话（SSE），返回 sessionId + 调用 onToken 回调 */
export async function agentChatStream(
  message: string,
  sessionId: string | null,
  onToken: (token: string) => void,
  onDone: (sessionId: string) => void,
  onError: () => void
) {
  const token = localStorage.getItem('token') || ''
  const resp = await fetch('/api/agent/chat/stream', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', token },
    body: JSON.stringify({ message, sessionId: sessionId || '' })
  })
  if (!resp.ok || !resp.body) { onError(); return }

  const reader = resp.body.getReader()
  const decoder = new TextDecoder()
  let newSessionId = ''
  while (true) {
    const { done, value } = await reader.read()
    if (done) { onDone(newSessionId); break }
    const text = decoder.decode(value)
    // SSE 格式: "data: token\n\n"
    const lines = text.split('\n')
    for (const line of lines) {
      if (line.startsWith('data:')) {
        onToken(line.substring(5).trim())
      }
    }
  }
}

/** 获取用户会话列表 */
export function getSessions() {
  return api.get('/api/agent/sessions')
}

/** 创建新会话 */
export function createSession(firstMessage?: string) {
  return api.post('/api/agent/sessions', { firstMessage: firstMessage || '' })
}
