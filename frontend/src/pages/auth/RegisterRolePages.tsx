import { useState, type FormEvent } from 'react';
import { Link, Navigate, useNavigate } from 'react-router-dom';
import { ShieldCheck } from 'lucide-react';
import { ApiError } from '../../api/client';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { getDefaultRouteForRole, useAuth } from '../../context/AuthContext';
import type { UserRole } from '../../types/auth';

interface RoleRegisterFormProps {
  targetRole: Extract<UserRole, 'CUSTOMER' | 'SELLER'>;
}

function RoleRegisterForm({ targetRole }: RoleRegisterFormProps) {
  const { isAuthenticated, user, registerCustomer, registerSeller } = useAuth();
  const navigate = useNavigate();

  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [fieldErrors, setFieldErrors] = useState<{ fullName?: string; email?: string; password?: string }>({});
  const [apiError, setApiError] = useState<{ message: string; details?: string[] } | null>(null);
  const [submitting, setSubmitting] = useState(false);

  if (isAuthenticated && user) {
    return <Navigate to={getDefaultRouteForRole(user.role)} replace />;
  }

  const isSeller = targetRole === 'SELLER';
  const title = isSeller ? 'Create a Seller account' : 'Create a Customer account';
  const subtitle = isSeller
    ? 'Launch products, manage inventory, and run flash sales.'
    : 'Reserve flash-sale drops with real-time stock guarantees.';

  function validate(): boolean {
    const errors: { fullName?: string; email?: string; password?: string } = {};
    if (!fullName.trim()) {
      errors.fullName = 'Full name is required';
    } else if (fullName.trim().length > 120) {
      errors.fullName = 'Full name must not exceed 120 characters';
    }
    if (!email.trim()) {
      errors.email = 'Email address is required';
    }
    if (password.length < 8 || password.length > 72) {
      errors.password = 'Password must be between 8 and 72 characters';
    }
    setFieldErrors(errors);
    return Object.keys(errors).length === 0;
  }

  async function handleSubmit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setApiError(null);
    if (!validate()) {
      return;
    }

    setSubmitting(true);
    try {
      const payload = { fullName: fullName.trim(), email: email.trim(), password };
      const createdUser = isSeller
        ? await registerSeller(payload)
        : await registerCustomer(payload);
      navigate(getDefaultRouteForRole(createdUser.role), { replace: true });
    } catch (err) {
      if (err instanceof ApiError) {
        setApiError({ message: err.message, details: err.details });
      } else {
        setApiError({ message: 'Unable to complete registration. Please try again.' });
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="min-h-screen flex items-center justify-center bg-slate-50 px-4 py-12">
      <div className="w-full max-w-md space-y-8">
        <div className="text-center space-y-2">
          <Link to="/" className="inline-flex items-center gap-2 text-slate-900 font-bold text-xl">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-indigo-600 text-white shadow-sm">
              <ShieldCheck className="h-5 w-5" aria-hidden="true" />
            </span>
            StockLock
          </Link>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">{title}</h1>
          <p className="text-sm text-slate-600">{subtitle}</p>
        </div>

        <div className="rounded-2xl border border-slate-200 bg-white p-6 sm:p-8 shadow-sm space-y-6">
          {apiError && <Alert variant="error" message={apiError.message} details={apiError.details} />}

          <form onSubmit={handleSubmit} className="space-y-4" noValidate>
            <Input
              label="Full name"
              name="fullName"
              type="text"
              autoComplete="name"
              placeholder={isSeller ? 'Acme Electronics' : 'Jane Doe'}
              value={fullName}
              onChange={(e) => setFullName(e.target.value)}
              error={fieldErrors.fullName}
              required
            />
            <Input
              label="Email address"
              name="email"
              type="email"
              autoComplete="email"
              placeholder="you@example.com"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              error={fieldErrors.email}
              required
            />
            <Input
              label="Password"
              name="password"
              type="password"
              autoComplete="new-password"
              placeholder="Minimum 8 characters"
              hint="Must be between 8 and 72 characters."
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              error={fieldErrors.password}
              required
            />
            <Button type="submit" size="lg" className="w-full" isLoading={submitting}>
              {isSeller ? 'Create Seller account' : 'Create Customer account'}
            </Button>
          </form>

          <div className="border-t border-slate-100 pt-5 flex items-center justify-between text-xs sm:text-sm text-slate-600">
            <Link
              to={isSeller ? '/register/customer' : '/register/seller'}
              className="font-medium text-indigo-600 hover:text-indigo-500"
            >
              {isSeller ? 'Register as Customer instead' : 'Register as Seller instead'}
            </Link>
            <Link to="/login" className="font-medium text-slate-700 hover:text-slate-900">
              Sign in
            </Link>
          </div>
        </div>
      </div>
    </div>
  );
}

export function RegisterCustomerPage() {
  return <RoleRegisterForm targetRole="CUSTOMER" />;
}

export function RegisterSellerPage() {
  return <RoleRegisterForm targetRole="SELLER" />;
}
