export interface ProductResponse {
  id: string;
  sellerId: string;
  sellerName: string;
  sku: string;
  name: string;
  description: string | null;
  category: string;
  price: number;
  imageUrl: string | null;
  active: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface PublicStockResponse {
  productId: string;
  availableQuantity: number;
  inStock: boolean;
}

export interface CreateProductRequest {
  sku: string;
  name: string;
  description?: string;
  category: string;
  price: number;
  imageUrl?: string;
}

export interface UpdateProductRequest {
  sku: string;
  name: string;
  description?: string;
  category: string;
  price: number;
  imageUrl?: string;
}

export interface UpdateProductStatusRequest {
  active: boolean;
}
