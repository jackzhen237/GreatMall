import api from './index'

export function getBrandList(params?: any) {
  return api.get('/brand/listAll', { params })
}

export function getProductList(params: any) {
  return api.get('/product/list', { params })
}

export function getProductDetail(id: number) {
  return api.get(`/product/detail/${id}`)
}

export function getProductsByCategory(categoryId: number, pageNum = 1, pageSize = 20) {
  return api.get('/product/list', { params: { productCategoryId: categoryId, pageNum, pageSize } })
}

export function searchProducts(keyword: string, pageNum = 1, pageSize = 20) {
  return api.get('/product/simpleList', { params: { keyword, pageNum, pageSize } })
}

export function getCategoryTree() {
  return api.get('/productCategory/list/withChildren')
}

export function getProductById(id: number) {
  return api.get(`/product/${id}`)
}

export function getCartProduct(productId: number) {
  return api.get(`/product/cartProduct/${productId}`)
}
