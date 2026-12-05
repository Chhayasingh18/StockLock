import { apiRequest, buildPageQuery } from './client';
import type { PagedResponse, PageParams } from '../types/common';
import type {
  CreateProductRequest,
  ProductResponse,
  PublicStockResponse,
  UpdateProductRequest,
  UpdateProductStatusRequest,
} from '../types/product';

export interface ProductSearchParams extends PageParams {
  name?: string;
  search?: string;
  category?: string;
}

export const productsApi = {
  getPublicProducts(params?: ProductSearchParams): Promise<PagedResponse<ProductResponse>> {
    const query = buildPageQuery(params);
    return apiRequest<PagedResponse<ProductResponse>>(`/api/v1/products${query}`, {
      method: 'GET',
      skipAuth: true,
    });
  },

  getPublicProductById(id: string): Promise<ProductResponse> {
    return apiRequest<ProductResponse>(`/api/v1/products/${encodeURIComponent(id)}`, {
      method: 'GET',
      skipAuth: true,
    });
  },

  getPublicProductStock(productId: string): Promise<PublicStockResponse> {
    return apiRequest<PublicStockResponse>(`/api/v1/products/${encodeURIComponent(productId)}/stock`, {
      method: 'GET',
      skipAuth: true,
    });
  },

  getSellerProducts(params?: PageParams): Promise<PagedResponse<ProductResponse>> {
    const query = buildPageQuery(params);
    return apiRequest<PagedResponse<ProductResponse>>(`/api/v1/seller/products${query}`, {
      method: 'GET',
    });
  },

  getSellerProductById(id: string): Promise<ProductResponse> {
    return apiRequest<ProductResponse>(`/api/v1/seller/products/${encodeURIComponent(id)}`, {
      method: 'GET',
    });
  },

  createSellerProduct(payload: CreateProductRequest): Promise<ProductResponse> {
    return apiRequest<ProductResponse>('/api/v1/seller/products', {
      method: 'POST',
      body: payload,
    });
  },

  updateSellerProduct(id: string, payload: UpdateProductRequest): Promise<ProductResponse> {
    return apiRequest<ProductResponse>(`/api/v1/seller/products/${encodeURIComponent(id)}`, {
      method: 'PUT',
      body: payload,
    });
  },

  updateSellerProductStatus(id: string, payload: UpdateProductStatusRequest): Promise<ProductResponse> {
    return apiRequest<ProductResponse>(`/api/v1/seller/products/${encodeURIComponent(id)}/status`, {
      method: 'PATCH',
      body: payload,
    });
  },

  deleteSellerProduct(id: string): Promise<void> {
    return apiRequest<void>(`/api/v1/seller/products/${encodeURIComponent(id)}`, {
      method: 'DELETE',
    });
  },

  uploadSellerProductImage(id: string, file: File): Promise<ProductResponse> {
    const formData = new FormData();
    formData.append('file', file);
    return apiRequest<ProductResponse>(`/api/v1/seller/products/${encodeURIComponent(id)}/image`, {
      method: 'POST',
      body: formData,
    });
  },

  deleteSellerProductImage(id: string): Promise<ProductResponse> {
    return apiRequest<ProductResponse>(`/api/v1/seller/products/${encodeURIComponent(id)}/image`, {
      method: 'DELETE',
    });
  },
};
