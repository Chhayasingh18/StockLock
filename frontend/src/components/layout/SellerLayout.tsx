import { useState } from 'react';
import { Link, NavLink, Outlet } from 'react-router-dom';
import { Flame, LayoutDashboard, LogOut, Menu, Package, ShieldCheck, Store, X } from 'lucide-react';
import { useAuth } from '../../context/AuthContext';
import { Button } from '../ui/Button';

export function SellerLayout() {
  const { user, logout } = useAuth();
  const [mobileOpen, setMobileOpen] = useState(false);

  const navClass = ({ isActive }: { isActive: boolean }) =>
    `flex items-center gap-2.5 rounded-xl px-3.5 py-2.5 text-sm font-medium transition-colors ${
      isActive
        ? 'bg-indigo-600 text-white shadow-sm'
        : 'text-slate-300 hover:bg-slate-800/80 hover:text-white'
    }`;

  const navLinks = (
    <>
      <NavLink to="/seller" end className={navClass} onClick={() => setMobileOpen(false)}>
        <LayoutDashboard className="h-4 w-4 shrink-0" aria-hidden="true" />
        Overview
      </NavLink>
      <NavLink to="/seller/products" className={navClass} onClick={() => setMobileOpen(false)}>
        <Package className="h-4 w-4 shrink-0" aria-hidden="true" />
        Products & Inventory
      </NavLink>
      <NavLink to="/seller/campaigns" className={navClass} onClick={() => setMobileOpen(false)}>
        <Flame className="h-4 w-4 shrink-0" aria-hidden="true" />
        Flash Campaigns
      </NavLink>
      <div className="pt-3 mt-3 border-t border-slate-800">
        <NavLink to="/" className={navClass} onClick={() => setMobileOpen(false)}>
          <Store className="h-4 w-4 shrink-0" aria-hidden="true" />
          View Storefront
        </NavLink>
      </div>
    </>
  );

  return (
    <div className="min-h-screen flex flex-col lg:flex-row bg-slate-50">
      {/* Mobile Header */}
      <header className="lg:hidden sticky top-0 z-30 bg-slate-900 text-white border-b border-slate-800 px-4 h-14 flex items-center justify-between">
        <Link to="/seller" className="flex items-center gap-2 font-bold text-base tracking-tight">
          <span className="flex h-7 w-7 items-center justify-center rounded-lg bg-indigo-500 text-white">
            <ShieldCheck className="h-4 w-4" aria-hidden="true" />
          </span>
          StockLock Seller
        </Link>
        <button
          type="button"
          onClick={() => setMobileOpen((prev) => !prev)}
          className="rounded-lg p-1.5 text-slate-300 hover:bg-slate-800 hover:text-white"
          aria-label="Toggle seller menu"
          aria-expanded={mobileOpen}
        >
          {mobileOpen ? <X className="h-5 w-5" /> : <Menu className="h-5 w-5" />}
        </button>
      </header>

      {mobileOpen && (
        <div className="lg:hidden bg-slate-900 text-white border-b border-slate-800 px-4 py-3 space-y-1">
          {navLinks}
          <div className="pt-3 mt-3 border-t border-slate-800 flex items-center justify-between">
            <div className="min-w-0">
              <p className="truncate text-sm font-medium">{user?.fullName}</p>
              <p className="truncate text-xs text-slate-400">{user?.email}</p>
            </div>
            <Button
              variant="ghost"
              size="sm"
              onClick={logout}
              className="!text-slate-200 hover:!bg-slate-800 hover:!text-white"
            >
              <LogOut className="h-4 w-4" aria-hidden="true" />
              Sign out
            </Button>
          </div>
        </div>
      )}

      {/* Desktop Sidebar */}
      <aside className="hidden lg:flex w-64 bg-slate-900 text-white shrink-0 flex-col justify-between sticky top-0 h-screen">
        <div className="p-5 space-y-6">
          <Link to="/seller" className="flex items-center gap-2.5 font-bold text-lg tracking-tight">
            <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-gradient-to-br from-indigo-500 to-indigo-600 text-white shadow-sm">
              <ShieldCheck className="h-5 w-5" aria-hidden="true" />
            </span>
            StockLock Seller
          </Link>

          <div className="space-y-1">
            <p className="px-3 pb-1 text-[11px] font-semibold uppercase tracking-wider text-slate-400">
              Workspace
            </p>
            <nav className="space-y-1" aria-label="Seller navigation">
              {navLinks}
            </nav>
          </div>
        </div>

        <div className="border-t border-slate-800 p-4 flex items-center justify-between gap-3 bg-slate-950/40">
          <div className="min-w-0">
            <p className="truncate text-sm font-medium text-white">{user?.fullName}</p>
            <p className="truncate text-xs text-slate-400">{user?.email}</p>
          </div>
          <Button
            variant="ghost"
            size="sm"
            onClick={logout}
            className="border border-slate-700/80 !bg-slate-800/60 !text-slate-100 hover:!bg-slate-700 hover:!text-white shrink-0"
            title="Sign out"
          >
            <LogOut className="h-4 w-4" aria-hidden="true" />
            <span className="sr-only">Sign out</span>
          </Button>
        </div>
      </aside>

      <main className="flex-1 p-5 sm:p-8 lg:p-10 max-w-7xl w-full mx-auto min-w-0">
        <Outlet />
      </main>
    </div>
  );
}
