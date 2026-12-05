export interface InventoryResponse {
  productId: string;
  onHandQuantity: number;
  reservedQuantity: number;
  availableQuantity: number;
  updatedAt: string;
}

export interface InitializeInventoryRequest {
  onHandQuantity: number;
}

export interface AdjustInventoryRequest {
  adjustmentQuantity: number;
  reason: string;
}
