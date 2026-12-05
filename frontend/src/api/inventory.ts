import { apiRequest } from './client';
import type {
  AdjustInventoryRequest,
  InitializeInventoryRequest,
  InventoryResponse,
} from '../types/inventory';

export const inventoryApi = {
  getSellerInventory(productId: string): Promise<InventoryResponse> {
    return apiRequest<InventoryResponse>(
      `/api/v1/seller/products/${encodeURIComponent(productId)}/inventory`,
      { method: 'GET' }
    );
  },

  initializeInventory(
    productId: string,
    payload: InitializeInventoryRequest
  ): Promise<InventoryResponse> {
    return apiRequest<InventoryResponse>(
      `/api/v1/seller/products/${encodeURIComponent(productId)}/inventory`,
      {
        method: 'POST',
        body: payload,
      }
    );
  },

  adjustInventory(
    productId: string,
    payload: AdjustInventoryRequest
  ): Promise<InventoryResponse> {
    return apiRequest<InventoryResponse>(
      `/api/v1/seller/products/${encodeURIComponent(productId)}/inventory/adjust`,
      {
        method: 'POST',
        body: payload,
      }
    );
  },
};
