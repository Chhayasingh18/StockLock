export type ReservationStatus = 'PENDING' | 'CONFIRMED' | 'EXPIRED' | 'CANCELLED';
export type CampaignStatus = 'DRAFT' | 'SCHEDULED' | 'ACTIVE' | 'ENDED' | 'CANCELLED';

export interface CreateCampaignRequest {
  productId: string;
  name: string;
  description?: string;
  campaignPrice: number;
  requestedQuantity: number;
  perCustomerLimit: number;
  idempotencyKey: string;
  startsAt: string;
  endsAt: string;
}

export interface SellerCampaignResponse {
  id: string;
  sellerId: string;
  sellerName: string;
  productId: string;
  productName: string;
  productSku: string;
  productImageUrl: string | null;
  name: string;
  description: string | null;
  campaignPrice: number;
  requestedQuantity: number;
  allocatedTotalQuantity: number;
  allocatedRemainingQuantity: number;
  pendingQuantity: number;
  soldQuantity: number;
  releasedQuantity: number;
  perCustomerLimit: number;
  status: CampaignStatus;
  startsAt: string;
  endsAt: string;
  createdAt: string;
  updatedAt: string;
}

export interface PublicCampaignResponse {
  id: string;
  productId: string;
  productName: string;
  productDescription: string | null;
  productImageUrl: string | null;
  name: string;
  description: string | null;
  campaignPrice: number;
  availableQuantity: number;
  perCustomerLimit: number;
  startsAt: string;
  endsAt: string;
}

export interface CreateReservationRequest {
  campaignId: string;
  quantity: number;
  idempotencyKey: string;
}

export interface ReservationResponse {
  id: string;
  campaignId: string;
  campaignName: string;
  customerId: string;
  quantity: number;
  status: ReservationStatus;
  expiresAt: string;
  createdAt: string;
  updatedAt: string;
}
