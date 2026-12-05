import { apiRequest, apiRequestWithStatus, buildPageQuery } from './client';
import type { PagedResponse, PageParams } from '../types/common';
import type {
  CreateCampaignRequest,
  CreateReservationRequest,
  PublicCampaignResponse,
  ReservationResponse,
  SellerCampaignResponse,
} from '../types/flashSale';

export const flashSalesApi = {
  getPublicCampaigns(params?: PageParams): Promise<PagedResponse<PublicCampaignResponse>> {
    const query = buildPageQuery(params);
    return apiRequest<PagedResponse<PublicCampaignResponse>>(`/api/v1/flash-sales/campaigns${query}`, {
      method: 'GET',
      skipAuth: true,
    });
  },

  getPublicCampaignById(id: string): Promise<PublicCampaignResponse> {
    return apiRequest<PublicCampaignResponse>(`/api/v1/flash-sales/campaigns/${encodeURIComponent(id)}`, {
      method: 'GET',
      skipAuth: true,
    });
  },

  createReservation(
    payload: CreateReservationRequest
  ): Promise<{ data: ReservationResponse; status: number }> {
    return apiRequestWithStatus<ReservationResponse>('/api/v1/customer/flash-sales/reservations', {
      method: 'POST',
      body: payload,
    });
  },

  getCustomerReservations(params?: PageParams): Promise<PagedResponse<ReservationResponse>> {
    const query = buildPageQuery(params);
    return apiRequest<PagedResponse<ReservationResponse>>(`/api/v1/customer/flash-sales/reservations${query}`, {
      method: 'GET',
    });
  },

  getCustomerReservationById(id: string): Promise<ReservationResponse> {
    return apiRequest<ReservationResponse>(`/api/v1/customer/flash-sales/reservations/${encodeURIComponent(id)}`, {
      method: 'GET',
    });
  },

  confirmReservation(id: string): Promise<ReservationResponse> {
    return apiRequest<ReservationResponse>(
      `/api/v1/customer/flash-sales/reservations/${encodeURIComponent(id)}/confirm`,
      { method: 'POST' }
    );
  },

  cancelReservation(id: string): Promise<ReservationResponse> {
    return apiRequest<ReservationResponse>(
      `/api/v1/customer/flash-sales/reservations/${encodeURIComponent(id)}/cancel`,
      { method: 'POST' }
    );
  },

  // Seller Campaign APIs (note singular /flash-sale/ path)
  getSellerCampaigns(params?: PageParams): Promise<PagedResponse<SellerCampaignResponse>> {
    const query = buildPageQuery(params);
    return apiRequest<PagedResponse<SellerCampaignResponse>>(
      `/api/v1/seller/flash-sale/campaigns${query}`,
      { method: 'GET' }
    );
  },

  getSellerCampaignById(id: string): Promise<SellerCampaignResponse> {
    return apiRequest<SellerCampaignResponse>(
      `/api/v1/seller/flash-sale/campaigns/${encodeURIComponent(id)}`,
      { method: 'GET' }
    );
  },

  createSellerCampaign(payload: CreateCampaignRequest): Promise<SellerCampaignResponse> {
    return apiRequest<SellerCampaignResponse>('/api/v1/seller/flash-sale/campaigns', {
      method: 'POST',
      body: payload,
    });
  },

  scheduleSellerCampaign(id: string): Promise<SellerCampaignResponse> {
    return apiRequest<SellerCampaignResponse>(
      `/api/v1/seller/flash-sale/campaigns/${encodeURIComponent(id)}/schedule`,
      { method: 'POST' }
    );
  },

  activateSellerCampaign(id: string): Promise<SellerCampaignResponse> {
    return apiRequest<SellerCampaignResponse>(
      `/api/v1/seller/flash-sale/campaigns/${encodeURIComponent(id)}/activate`,
      { method: 'POST' }
    );
  },

  cancelSellerCampaign(id: string): Promise<SellerCampaignResponse> {
    return apiRequest<SellerCampaignResponse>(
      `/api/v1/seller/flash-sale/campaigns/${encodeURIComponent(id)}/cancel`,
      { method: 'POST' }
    );
  },

  endSellerCampaign(id: string): Promise<SellerCampaignResponse> {
    return apiRequest<SellerCampaignResponse>(
      `/api/v1/seller/flash-sale/campaigns/${encodeURIComponent(id)}/end`,
      { method: 'POST' }
    );
  },
};
