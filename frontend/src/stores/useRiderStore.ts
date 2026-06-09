import { defineStore } from 'pinia'
import { ref } from 'vue'
import { ElMessage } from 'element-plus'

export const useRiderStore = defineStore('rider', () => {
  const riderId = ref(localStorage.getItem('riderId') || '')
  const riderToken = ref(localStorage.getItem('riderToken') || '')
  const riderInfo = ref<any>(null)
  const isInPool = ref(false)
  const currentLat = ref(0)
  const currentLng = ref(0)
  const currentOrder = ref<any>(null)
  const locationError = ref('')
  let heartbeatTimer: any = null
  let locationTimer: any = null
  let locationFailCount = 0

  function loginRider(id: string, token: string) {
    riderId.value = id
    riderToken.value = token
    localStorage.setItem('riderId', id)
    localStorage.setItem('riderToken', token)
  }

  async function fetchRiderInfo() {
    try {
      const { default: api } = await import('@/api/index')
      const memberInfo: any = await api.get('/sso/info')
      if (memberInfo?.id) {
        riderId.value = String(memberInfo.id)
      }
      const res: any = await api.get(`/rider/detail/${riderId.value}`)
      riderInfo.value = res || null
    } catch { /* ignore */ }
  }

  async function joinPool() {
    console.log('[骑手] 请求上线，开始GPS定位...')
    if (!navigator.geolocation) {
      console.error('[骑手] 浏览器不支持GPS定位')
      ElMessage.error('浏览器不支持GPS定位，请使用HTTPS连接或在移动端浏览器打开')
      return
    }
    try {
      console.log('[骑手] 正在获取GPS位置...')
      const pos = await new Promise<GeolocationPosition>((resolve, reject) => {
        navigator.geolocation.getCurrentPosition(resolve, reject, { enableHighAccuracy: true, timeout: 10000 })
      })
      currentLat.value = pos.coords.latitude
      currentLng.value = pos.coords.longitude
      locationFailCount = 0
      console.log('[骑手] GPS定位成功: lat=', currentLat.value, 'lng=', currentLng.value)
    } catch (e: any) {
      console.error('[骑手] GPS定位失败:', e.code, e.message)
      const msg = e?.code === 1 ? '定位权限被拒绝，请在浏览器设置中允许定位' :
                  e?.code === 2 ? '定位超时，请检查GPS是否开启' :
                  e?.code === 3 ? '定位超时，请检查网络和GPS' :
                  '定位失败: ' + (e?.message || '未知错误')
      ElMessage.error(msg)
      return
    }

    const { default: api } = await import('@/api/index')
    await api.get('/rider/joinPool', { params: { riderId: riderId.value, latitude: currentLat.value, longitude: currentLng.value } })
    // 首次立即上报坐标（确保GEO位置已写入）
    try {
      await api.post('/rider/updateLocation', null, {
        params: { riderId: riderId.value, latitude: currentLat.value, longitude: currentLng.value }
      })
    } catch { /* ignore */ }
    isInPool.value = true
    locationError.value = ''
    startHeartbeat()
    startLocationReporting()
  }

  async function leavePool() {
    stopAll()
    try {
      const { default: api } = await import('@/api/index')
      await api.get('/rider/leavePool', { params: { riderId: riderId.value } })
    } catch { /* ignore */ }
  }

  function startHeartbeat() {
    console.log('[骑手] 心跳已启动，每30秒发送一次')
    heartbeatTimer = setInterval(async () => {
      try {
        const { default: api } = await import('@/api/index')
        await api.get('/rider/heartbeat', { params: { riderId: riderId.value } })
        console.log('[骑手] 心跳发送成功 - riderId:', riderId.value)
      } catch (e: any) {
        console.error('[骑手] 心跳发送失败:', e.message)
      }
    }, 30000)
  }

  function startLocationReporting() {
    console.log('[骑手] 位置上报已启动，每5秒上报一次')
    locationTimer = setInterval(() => {
      console.log('[骑手] 正在上报位置...')
      navigator.geolocation.getCurrentPosition(async (pos) => {
        currentLat.value = pos.coords.latitude
        currentLng.value = pos.coords.longitude
        locationFailCount = 0
        locationError.value = ''
        console.log('[骑手] 位置上报成功: lat=', currentLat.value, 'lng=', currentLng.value)
        try {
          const { default: api } = await import('@/api/index')
          await api.post('/rider/updateLocation', null, {
            params: { riderId: riderId.value, latitude: currentLat.value, longitude: currentLng.value }
          })
          console.log('[骑手] 位置已同步到服务器')
        } catch (e: any) {
          console.error('[骑手] 位置同步到服务器失败:', e.message)
        }
      }, (err) => {
        locationFailCount++
        console.error('[骑手] GPS位置获取失败 (', locationFailCount, '/6): code=', err.code, 'msg=', err.message)
        if (locationFailCount >= 6) {
          locationError.value = 'GPS信号持续丢失，已自动下线'
          ElMessage.error(locationError.value)
          leavePool()
        }
      }, { enableHighAccuracy: true, timeout: 8000 })
    }, 5000)
  }

  function stopAll() {
    clearInterval(heartbeatTimer)
    clearInterval(locationTimer)
    isInPool.value = false
  }

  function logoutRider() {
    stopAll()
    riderId.value = ''
    riderToken.value = ''
    riderInfo.value = null
    localStorage.removeItem('riderId')
    localStorage.removeItem('riderToken')
  }

  return { riderId, riderToken, riderInfo, isInPool, currentLat, currentLng, currentOrder, locationError, loginRider, fetchRiderInfo, joinPool, leavePool, stopAll, logoutRider }
})
