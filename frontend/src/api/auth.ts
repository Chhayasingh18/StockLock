import { apiRequest } from './client';
import type {
  AuthResponse,
  LoginRequest,
  RegisterCustomerRequest,
  RegisterSellerRequest,
  UserSummaryResponse,
} from '../types/auth';

export const authApi = {
  login(payload: LoginRequest): Promise<AuthResponse> {
    return apiRequest<AuthResponse>('/api/v1/auth/login', {
      method: 'POST',
      body: payload,
      skipAuth: true,
      suppressUnauthorizedRedirect: true,
    });
  },

  registerCustomer(payload: RegisterCustomerRequest): Promise<AuthResponse> {
    return apiRequest<AuthResponse>('/api/v1/auth/register/customer', {
      method: 'POST',
      body: payload,
      skipAuth: true,
      suppressUnauthorizedRedirect: true,
    });
  },

  registerSeller(payload: RegisterSellerRequest): Promise<AuthResponse> {
    return apiRequest<AuthResponse>('/api/v1/auth/register/seller', {
      method: 'POST',
      body: payload,
      skipAuth: true,
      suppressUnauthorizedRedirect: true,
    });
  },

  getCurrentUser(): Promise<UserSummaryResponse> {
    return apiRequest<UserSummaryResponse>('/api/v1/auth/me', {
      method: 'GET',
    });
  },
};
