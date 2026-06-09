import api from './index'

/** 用户列表 */
export function getUserList(params?: any) {
  return api.get('/admin/list', { params })
}

/** 修改用户状态（封禁/解封） */
export function updateUserStatus(id: number, status: number) {
  return api.post(`/admin/updateStatus/${id}`, null, { params: { status } })
}

/** 删除用户 */
export function deleteUser(id: number) {
  return api.post(`/admin/delete/${id}`)
}

/** 修改用户信息 */
export function updateUser(id: number, data: any) {
  return api.post(`/admin/update/${id}`, data)
}

/** 商品列表 */
export function getProductList(params?: any) {
  return api.get('/product/list', { params })
}

/** 修改商品发布状态 */
export function updateProductPublish(ids: number[], publishStatus: number) {
  return api.post('/product/update/publishStatus', { ids, publishStatus })
}

/** 修改商品删除状态 */
export function updateProductDelete(ids: number[], deleteStatus: number) {
  return api.post('/product/update/deleteStatus', { ids, deleteStatus })
}
