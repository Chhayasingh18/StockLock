export type UserRole = 'CUSTOMER' | 'SELLER' | 'ADMIN';

export interface UserSummaryResponse {
  id: string;
  email: string;
  fullName: string;
  role: UserRole;
}

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresInSeconds: number;
  user: UserSummaryResponse;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface RegisterCustomerRequest {
  fullName: string;
  email: string;
  password: string;
}

export interface RegisterSellerRequest {
  fullName: string;
  email: string;
  password: string;
}
