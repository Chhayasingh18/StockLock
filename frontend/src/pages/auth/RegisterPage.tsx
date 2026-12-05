import { Link, Navigate } from 'react-router-dom';
import { ArrowRight, ShieldCheck, ShoppingBag, Store } from 'lucide-react';
import { getDefaultRouteForRole, useAuth } from '../../context/AuthContext';

export function RegisterPage() {
  const { isAuthenticated, user } = useAuth();

  if (isAuthenticated && user) {
    return <Navigate to={getDefaultRouteForRole(user.role)} replace />;
  }

  return (
    <div className="min-h-screen flex items-center justify-center bg-slate-50 px-4 py-12">
      <div className="w-full max-w-2xl space-y-8">
        <div className="text-center space-y-2">
          <Link to="/" className="inline-flex items-center gap-2 text-slate-900 font-bold text-xl">
            <span className="flex h-9 w-9 items-center justify-center rounded-xl bg-indigo-600 text-white shadow-sm">
              <ShieldCheck className="h-5 w-5" aria-hidden="true" />
            </span>
            StockLock
          </Link>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Choose your account type</h1>
          <p className="text-sm text-slate-600">
            Join as a customer to reserve flash-sale items, or as a seller to manage inventory and campaigns.
          </p>
        </div>

        <div className="grid gap-4 sm:grid-cols-2">
          <Link
            to="/register/customer"
            className="group rounded-2xl border border-slate-200 bg-white p-6 shadow-sm transition-all hover:border-indigo-300 hover:shadow-md flex flex-col justify-between gap-4"
          >
            <div className="space-y-3">
              <div className="inline-flex h-11 w-11 items-center justify-center rounded-xl bg-indigo-50 text-indigo-600">
                <ShoppingBag className="h-6 w-6" aria-hidden="true" />
              </div>
              <h2 className="text-lg font-semibold text-slate-900">Customer Account</h2>
              <p className="text-sm text-slate-600">
                Browse products, discover active flash sales, and reserve limited-stock deals with instant lock protection.
              </p>
            </div>
            <span className="inline-flex items-center gap-1.5 text-sm font-semibold text-indigo-600 group-hover:gap-2 transition-all">
              Register as Customer <ArrowRight className="h-4 w-4" aria-hidden="true" />
            </span>
          </Link>

          <Link
            to="/register/seller"
            className="group rounded-2xl border border-slate-200 bg-white p-6 shadow-sm transition-all hover:border-indigo-300 hover:shadow-md flex flex-col justify-between gap-4"
          >
            <div className="space-y-3">
              <div className="inline-flex h-11 w-11 items-center justify-center rounded-xl bg-slate-900 text-white">
                <Store className="h-6 w-6" aria-hidden="true" />
              </div>
              <h2 className="text-lg font-semibold text-slate-900">Seller Account</h2>
              <p className="text-sm text-slate-600">
                Manage your product catalog, control real-time inventory, and launch concurrency-safe flash-sale campaigns.
              </p>
            </div>
            <span className="inline-flex items-center gap-1.5 text-sm font-semibold text-indigo-600 group-hover:gap-2 transition-all">
              Register as Seller <ArrowRight className="h-4 w-4" aria-hidden="true" />
            </span>
          </Link>
        </div>

        <p className="text-center text-sm text-slate-600">
          Already have an account?{' '}
          <Link to="/login" className="font-semibold text-indigo-600 hover:text-indigo-500">
            Sign in
          </Link>
        </p>
      </div>
    </div>
  );
}
