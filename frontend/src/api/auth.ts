import api from './index'

export function memberLogin(username: string, password: string) {
  return api.post('/sso/login', { username, password })
}

export function adminLogin(username: string, password: string) {
  return api.post('/admin/login', { username, password })
}

export function getAuthCode(telephone: string) {
  return api.get('/sso/getAuthCode', { params: { telephone } })
}

export function register(username: string, password: string, telephone: string, authCode: string) {
  return api.post('/sso/register', null, { params: { username, password, telephone, authCode } })
}

export function getMemberInfo(username?: string) {
  return api.get('/sso/info', { params: { username } })
}

export function refreshToken() {
  return api.get('/sso/refreshToken')
}
