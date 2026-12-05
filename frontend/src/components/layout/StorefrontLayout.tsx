import { useState } from 'react';
import { Link, NavLink, Outlet } from 'react-router-dom';
import { Flame, LayoutDashboard, LogOut, Menu, Package, ShieldCheck, Ticket, X } from 'lucide-react';
import { useAuth } from '../../context/AuthContext';
import { Badge } from '../ui/Badge';
import { Button } from '../ui/Button';

export function StorefrontLayout() {
  const { user, isAuthenticated, logout } = useAuth();
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  const navLinkClass = ({ isActive }: { isActive: boolean }) =>
    `inline-flex items-center gap-1.5 rounded-lg px-3 py-2 text-sm font-medium transition-colors ${
      isActive
        ? 'bg-indigo-50 text-indigo-700 ring-1 ring-inset ring-indigo-200/70'
        : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900'
    }`;

  const mobileNavLinkClass = (props: { isActive: boolean }) => `${navLinkClass(props)} w-full`;

  return (
    <div className="min-h-screen flex flex-col bg-slate-50">
      <header className="sticky top-0 z-30 border-b border-slate-200/80 bg-white/90 backdrop-blur-md">
        <div className="mx-auto flex h-16 max-w-7xl items-center justify-between px-4 sm:px-6 lg:px-8">
          <div className="flex items-center gap-8">
            <Link to="/" className="flex items-center gap-2.5 text-slate-900 font-bold text-lg tracking-tight">
              <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-gradient-to-br from-indigo-600 to-indigo-700 text-white shadow-sm">
                <ShieldCheck className="h-5 w-5" aria-hidden="true" />
              </span>
              StockLock
            </Link>

            <nav className="hidden lg:flex items-center gap-1.5" aria-label="Storefront navigation">
              <NavLink to="/products" className={navLinkClass}>
                <Package className="h-4 w-4" aria-hidden="true" />
                Products
              </NavLink>
              <NavLink to="/flash-sales" className={navLinkClass}>
                <Flame className="h-4 w-4" aria-hidden="true" />
                Flash Sales
              </NavLink>
              {user?.role === 'CUSTOMER' && (
                <NavLink to="/reservations" className={navLinkClass}>
                  <Ticket className="h-4 w-4" aria-hidden="true" />
                  My Reservations
                </NavLink>
              )}
              {user?.role === 'SELLER' && (
                <NavLink to="/seller" className={navLinkClass}>
                  <LayoutDashboard className="h-4 w-4" aria-hidden="true" />
                  Seller Dashboard
                </NavLink>
              )}
            </nav>
          </div>

          <div className="hidden lg:flex items-center gap-3 shrink-0">
            {isAuthenticated && user ? (
              <>
                <div className="flex items-center gap-2.5 rounded-xl border border-slate-200 bg-slate-50/70 px-3 py-1.5">
                  <div className="text-right max-w-[180px]">
                    <p className="truncate text-xs font-semibold text-slate-900 leading-tight">{user.fullName}</p>
                    <p className="truncate text-[11px] text-slate-500 leading-tight">{user.email}</p>
                  </div>
                  <Badge variant={user.role === 'SELLER' ? 'indigo' : 'neutral'}>{user.role}</Badge>
                </div>
                <Button variant="outline" size="sm" onClick={logout} className="whitespace-nowrap">
                  <LogOut className="h-4 w-4" aria-hidden="true" />
                  Sign out
                </Button>
              </>
            ) : (
              <>
                <Link to="/login">
                  <Button variant="ghost" size="sm">
                    Sign in
                  </Button>
                </Link>
                <Link to="/register">
                  <Button variant="primary" size="sm">
                    Create account
                  </Button>
                </Link>
              </>
            )}
          </div>

          <button
            type="button"
            className="lg:hidden rounded-lg p-2 text-slate-600 hover:bg-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500"
            onClick={() => setMobileMenuOpen((prev) => !prev)}
            aria-label="Toggle navigation menu"
            aria-expanded={mobileMenuOpen}
          >
            {mobileMenuOpen ? <X className="h-5 w-5" /> : <Menu className="h-5 w-5" />}
          </button>
        </div>

        {mobileMenuOpen && (
          <div className="lg:hidden border-t border-slate-200 bg-white px-4 py-3 space-y-2 shadow-lg">
            <NavLink to="/products" className={mobileNavLinkClass} onClick={() => setMobileMenuOpen(false)}>
              <Package className="h-4 w-4" aria-hidden="true" />
              Products
            </NavLink>
            <NavLink to="/flash-sales" className={mobileNavLinkClass} onClick={() => setMobileMenuOpen(false)}>
              <Flame className="h-4 w-4" aria-hidden="true" />
              Flash Sales
            </NavLink>
            {user?.role === 'CUSTOMER' && (
              <NavLink to="/reservations" className={mobileNavLinkClass} onClick={() => setMobileMenuOpen(false)}>
                <Ticket className="h-4 w-4" aria-hidden="true" />
                My Reservations
              </NavLink>
            )}
            {user?.role === 'SELLER' && (
              <NavLink to="/seller" className={mobileNavLinkClass} onClick={() => setMobileMenuOpen(false)}>
                <LayoutDashboard className="h-4 w-4" aria-hidden="true" />
                Seller Dashboard
              </NavLink>
            )}
            <div className="border-t border-slate-100 pt-3 flex items-center gap-2">
              {isAuthenticated && user ? (
                <Button
                  variant="outline"
                  size="sm"
                  className="w-full"
                  onClick={() => {
                    setMobileMenuOpen(false);
                    logout();
                  }}
                >
                  <LogOut className="h-4 w-4" aria-hidden="true" />
                  Sign out ({user.fullName})
                </Button>
              ) : (
                <>
                  <Link to="/login" className="flex-1" onClick={() => setMobileMenuOpen(false)}>
                    <Button variant="outline" size="sm" className="w-full">
                      Sign in
                    </Button>
                  </Link>
                  <Link to="/register" className="flex-1" onClick={() => setMobileMenuOpen(false)}>
                    <Button variant="primary" size="sm" className="w-full">
                      Register
                    </Button>
                  </Link>
                </>
              )}
            </div>
          </div>
        )}
      </header>

      <main className="flex-1 mx-auto w-full max-w-7xl px-4 py-8 sm:px-6 lg:px-8">
        <Outlet />
      </main>

      <footer className="border-t border-slate-200 bg-white mt-12">
        <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6 lg:px-8 flex flex-col sm:flex-row items-start sm:items-center justify-between gap-6">
          <div className="space-y-1">
            <Link to="/" className="inline-flex items-center gap-2 text-slate-900 font-bold text-base">
              <span className="flex h-7 w-7 items-center justify-center rounded-lg bg-indigo-600 text-white">
                <ShieldCheck className="h-4 w-4" aria-hidden="true" />
              </span>
              StockLock
            </Link>
            <p className="text-xs text-slate-500">
              Concurrency-safe inventory management and flash-sale reservation platform.
            </p>
          </div>

          <nav className="flex flex-wrap items-center gap-x-6 gap-y-2 text-xs font-medium text-slate-600" aria-label="Footer navigation">
            <Link to="/products" className="hover:text-indigo-600 transition-colors">
              Catalog
            </Link>
            <Link to="/flash-sales" className="hover:text-indigo-600 transition-colors">
              Flash Sales
            </Link>
            {user?.role === 'CUSTOMER' && (
              <Link to="/reservations" className="hover:text-indigo-600 transition-colors">
                My Reservations
              </Link>
            )}
            {user?.role === 'SELLER' ? (
              <Link to="/seller" className="hover:text-indigo-600 transition-colors">
                Seller Dashboard
              </Link>
            ) : (
              <Link to="/register/seller" className="hover:text-indigo-600 transition-colors">
                Become a Seller
              </Link>
            )}
          </nav>
        </div>
      </footer>
    </div>
  );
}
