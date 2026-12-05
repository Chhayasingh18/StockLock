import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { authApi } from '../api/auth';
import { setUnauthorizedListener } from '../api/client';
import type {
  AuthResponse,
  LoginRequest,
  RegisterCustomerRequest,
  RegisterSellerRequest,
  UserRole,
  UserSummaryResponse,
} from '../types/auth';
import { clearStoredToken, getStoredToken, setStoredToken } from '../utils/storage';

interface AuthContextValue {
  user: UserSummaryResponse | null;
  isAuthenticated: boolean;
  isLoading: boolean;
  role: UserRole | null;
  login: (payload: LoginRequest) => Promise<UserSummaryResponse>;
  registerCustomer: (payload: RegisterCustomerRequest) => Promise<UserSummaryResponse>;
  registerSeller: (payload: RegisterSellerRequest) => Promise<UserSummaryResponse>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

export function getDefaultRouteForRole(role: UserRole): string {
  if (role === 'SELLER') {
    return '/seller';
  }
  return '/';
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<UserSummaryResponse | null>(null);
  const [isLoading, setIsLoading] = useState<boolean>(() => Boolean(getStoredToken()));
  const navigate = useNavigate();

  const clearSession = useCallback(() => {
    clearStoredToken();
    setUser(null);
  }, []);

  useEffect(() => {
    setUnauthorizedListener(() => {
      clearSession();
      navigate('/login', { replace: true });
    });
    return () => setUnauthorizedListener(null);
  }, [clearSession, navigate]);

  useEffect(() => {
    const token = getStoredToken();
    if (!token) {
      setIsLoading(false);
      return;
    }

    let cancelled = false;
    authApi
      .getCurrentUser()
      .then((currentUser) => {
        if (!cancelled) {
          setUser(currentUser);
        }
      })
      .catch(() => {
        if (!cancelled) {
          clearSession();
        }
      })
      .finally(() => {
        if (!cancelled) {
          setIsLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [clearSession]);

  const applyAuthResponse = useCallback((authResponse: AuthResponse): UserSummaryResponse => {
    setStoredToken(authResponse.accessToken);
    setUser(authResponse.user);
    return authResponse.user;
  }, []);

  const login = useCallback(
    async (payload: LoginRequest): Promise<UserSummaryResponse> => {
      const response = await authApi.login(payload);
      return applyAuthResponse(response);
    },
    [applyAuthResponse]
  );

  const registerCustomer = useCallback(
    async (payload: RegisterCustomerRequest): Promise<UserSummaryResponse> => {
      const response = await authApi.registerCustomer(payload);
      return applyAuthResponse(response);
    },
    [applyAuthResponse]
  );

  const registerSeller = useCallback(
    async (payload: RegisterSellerRequest): Promise<UserSummaryResponse> => {
      const response = await authApi.registerSeller(payload);
      return applyAuthResponse(response);
    },
    [applyAuthResponse]
  );

  const logout = useCallback(() => {
    clearSession();
    navigate('/login', { replace: true });
  }, [clearSession, navigate]);

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      isAuthenticated: Boolean(user),
      isLoading,
      role: user?.role ?? null,
      login,
      registerCustomer,
      registerSeller,
      logout,
    }),
    [user, isLoading, login, registerCustomer, registerSeller, logout]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return ctx;
}
