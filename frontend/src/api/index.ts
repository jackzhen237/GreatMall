import axios from 'axios'

const api = axios.create({
  timeout: 120000,  // 2 分钟，AI 回答需要时间
  headers: { 'Content-Type': 'application/json' }
})

api.interceptors.request.use(config => {
  const url = config.url || ''
  const riderToken = localStorage.getItem('riderToken')
  const token = localStorage.getItem('token')
  // /rider/** 和 /fulfillment/** 用骑手token，其余一律用普通token
  if (url.startsWith('/rider') || url.startsWith('/fulfillment')) {
    if (riderToken) config.headers['token'] = riderToken
  } else {
    if (token) config.headers['token'] = token
  }
  return config
})

api.interceptors.response.use(
  response => {
    const data = response.data
    // code 200 means success, any other code (including 0) means failure
    if (data.code === 200) {
      return data.data !== null && data.data !== undefined ? data.data : data
    }
    // business error: show message and reject
    return Promise.reject(new Error(data.message || '请求失败'))
  },
  error => {
    if (error.response?.status === 401) {
      const isRider = error.config?.url?.startsWith('/rider') || error.config?.url?.startsWith('/fulfillment')
      if (isRider) {
        localStorage.removeItem('riderToken')
        localStorage.removeItem('riderId')
        window.location.href = '/rider/login'
      } else {
        localStorage.removeItem('token')
        window.location.href = '/login'
      }
      return Promise.reject(error)
    }
    return Promise.reject(error)
  }
)

export default api
