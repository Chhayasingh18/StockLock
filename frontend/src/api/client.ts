import type { ApiErrorResponse } from '../types/common';
import { getStoredToken } from '../utils/storage';

const rawBaseUrl = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080';
export const API_BASE_URL = rawBaseUrl.replace(/\/+$/, '');

export class ApiError extends Error {
  public readonly status: number;
  public readonly error: string;
  public readonly details?: string[];
  public readonly timestamp?: string;

  constructor(payload: ApiErrorResponse) {
    super(payload.message || payload.error || 'Request failed');
    this.name = 'ApiError';
    this.status = payload.status;
    this.error = payload.error;
    this.details = payload.details;
    this.timestamp = payload.timestamp;
  }
}

type UnauthorizedListener = () => void;
let unauthorizedListener: UnauthorizedListener | null = null;

export function setUnauthorizedListener(listener: UnauthorizedListener | null): void {
  unauthorizedListener = listener;
}

export interface RequestOptions extends Omit<RequestInit, 'body'> {
  body?: unknown;
  skipAuth?: boolean;
  suppressUnauthorizedRedirect?: boolean;
}

export function buildPageQuery(params?: object): string {
  if (!params) {
    return '';
  }
  const search = new URLSearchParams();
  Object.entries(params as Record<string, unknown>).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') {
      search.set(key, String(value));
    }
  });
  const query = search.toString();
  return query ? `?${query}` : '';
}

export async function apiRequestWithStatus<T>(
  path: string,
  options: RequestOptions = {}
): Promise<{ data: T; status: number }> {
  const { body, skipAuth = false, suppressUnauthorizedRedirect = false, headers: customHeaders, ...rest } = options;

  const headers = new Headers(customHeaders);
  headers.set('Accept', 'application/json');

  const isFormData = typeof FormData !== 'undefined' && body instanceof FormData;

  if (body !== undefined && !isFormData) {
    headers.set('Content-Type', 'application/json');
  }

  if (!skipAuth) {
    const token = getStoredToken();
    if (token) {
      headers.set('Authorization', `Bearer ${token}`);
    }
  }

  const response = await fetch(`${API_BASE_URL}${path}`, {
    ...rest,
    headers,
    body: body !== undefined ? (isFormData ? (body as FormData) : JSON.stringify(body)) : undefined,
  });

  if (response.status === 204) {
    return { data: undefined as T, status: response.status };
  }

  const contentType = response.headers.get('content-type') ?? '';
  const isJson = contentType.includes('application/json');

  if (!response.ok) {
    let errorPayload: ApiErrorResponse = {
      status: response.status,
      error: response.statusText || 'Error',
      message: 'An unexpected error occurred',
      timestamp: new Date().toISOString(),
    };

    if (isJson) {
      try {
        errorPayload = (await response.json()) as ApiErrorResponse;
      } catch {
        // Fallback to default errorPayload
      }
    }

    if (response.status === 401 && !suppressUnauthorizedRedirect && unauthorizedListener) {
      unauthorizedListener();
    }

    throw new ApiError(errorPayload);
  }

  if (!isJson) {
    return { data: undefined as T, status: response.status };
  }

  const data = (await response.json()) as T;
  return { data, status: response.status };
}

export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { data } = await apiRequestWithStatus<T>(path, options);
  return data;
}
