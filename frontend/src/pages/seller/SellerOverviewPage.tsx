import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, Flame, Package, RefreshCw, ShoppingBag, Ticket } from 'lucide-react';
import { ApiError } from '../../api/client';
import { flashSalesApi } from '../../api/flashSales';
import { productsApi } from '../../api/products';
import { Alert } from '../../components/ui/Alert';
import { Badge } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { Spinner } from '../../components/ui/Spinner';
import { useAuth } from '../../context/AuthContext';
import type { CampaignStatus, SellerCampaignResponse } from '../../types/flashSale';
import type { ProductResponse } from '../../types/product';
import { formatCurrency, formatDateTime, formatNumber } from '../../utils/format';

function campaignBadgeVariant(status: CampaignStatus): 'neutral' | 'indigo' | 'success' | 'warning' | 'danger' {
  switch (status) {
    case 'ACTIVE':
      return 'success';
    case 'SCHEDULED':
      return 'indigo';
    case 'DRAFT':
      return 'warning';
    case 'CANCELLED':
      return 'danger';
    case 'ENDED':
      return 'neutral';
  }
}

export function SellerOverviewPage() {
  const { user } = useAuth();
  const [products, setProducts] = useState<ProductResponse[]>([]);
  const [totalProducts, setTotalProducts] = useState(0);
  const [campaigns, setCampaigns] = useState<SellerCampaignResponse[]>([]);
  const [totalCampaigns, setTotalCampaigns] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const loadOverview = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [productsPage, campaignsPage] = await Promise.all([
        productsApi.getSellerProducts({ page: 0, size: 100, sort: 'createdAt,desc' }),
        flashSalesApi.getSellerCampaigns({ page: 0, size: 100, sort: 'createdAt,desc' }),
      ]);
      setProducts(productsPage.content);
      setTotalProducts(productsPage.totalElements);
      setCampaigns(campaignsPage.content);
      setTotalCampaigns(campaignsPage.totalElements);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Unable to load seller overview.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadOverview();
  }, [loadOverview]);

  const activeProductsCount = products.filter((p) => p.active).length;
  const activeCampaignsCount = campaigns.filter((c) => c.status === 'ACTIVE').length;
  const totalSoldUnits = campaigns.reduce((sum, c) => sum + c.soldQuantity, 0);
  const totalPendingUnits = campaigns.reduce((sum, c) => sum + c.pendingQuantity, 0);

  return (
    <div className="space-y-8">
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
        <div className="min-w-0">
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">
            Seller Dashboard
          </h1>
          <p className="text-sm text-slate-600">
            Welcome back, {user?.fullName}. Live catalog and flash-sale metrics from your account.
          </p>
        </div>

        <div className="flex flex-wrap sm:flex-nowrap items-center gap-2.5 shrink-0">
          <Button variant="outline" size="sm" onClick={loadOverview} disabled={loading} className="whitespace-nowrap">
            <RefreshCw className={`h-4 w-4 ${loading ? 'animate-spin' : ''}`} aria-hidden="true" />
            Refresh
          </Button>
          <Link to="/seller/products">
            <Button variant="outline" size="sm" className="whitespace-nowrap">Manage Products</Button>
          </Link>
          <Link to="/seller/campaigns">
            <Button size="sm" className="whitespace-nowrap">Manage Campaigns</Button>
          </Link>
        </div>
      </div>

      {error && <Alert variant="error" message={error} />}

      {loading ? (
        <Spinner label="Loading seller overview..." />
      ) : (
        <>
          {/* Real API-derived KPI cards */}
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm space-y-2">
              <div className="flex items-center justify-between text-slate-500">
                <span className="text-xs font-medium uppercase tracking-wider">Products</span>
                <Package className="h-4 w-4 text-indigo-600" aria-hidden="true" />
              </div>
              <p className="text-3xl font-bold text-slate-900">{formatNumber(totalProducts)}</p>
              <p className="text-xs text-slate-500">{formatNumber(activeProductsCount)} active in loaded page</p>
            </div>

            <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm space-y-2">
              <div className="flex items-center justify-between text-slate-500">
                <span className="text-xs font-medium uppercase tracking-wider">Flash Campaigns</span>
                <Flame className="h-4 w-4 text-indigo-600" aria-hidden="true" />
              </div>
              <p className="text-3xl font-bold text-slate-900">{formatNumber(totalCampaigns)}</p>
              <p className="text-xs text-slate-500">{formatNumber(activeCampaignsCount)} currently ACTIVE</p>
            </div>

            <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm space-y-2">
              <div className="flex items-center justify-between text-slate-500">
                <span className="text-xs font-medium uppercase tracking-wider">Flash Units Sold</span>
                <ShoppingBag className="h-4 w-4 text-emerald-600" aria-hidden="true" />
              </div>
              <p className="text-3xl font-bold text-slate-900">{formatNumber(totalSoldUnits)}</p>
              <p className="text-xs text-slate-500">Confirmed across loaded campaigns</p>
            </div>

            <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm space-y-2">
              <div className="flex items-center justify-between text-slate-500">
                <span className="text-xs font-medium uppercase tracking-wider">Pending Holds</span>
                <Ticket className="h-4 w-4 text-amber-600" aria-hidden="true" />
              </div>
              <p className="text-3xl font-bold text-slate-900">{formatNumber(totalPendingUnits)}</p>
              <p className="text-xs text-slate-500">Units currently reserved by buyers</p>
            </div>
          </div>

          {/* Recent Campaigns & Products */}
          <div className="grid gap-6 lg:grid-cols-2">
            <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm space-y-4">
              <div className="flex items-center justify-between">
                <h2 className="text-base font-bold text-slate-900">Recent Flash Campaigns</h2>
                <Link
                  to="/seller/campaigns"
                  className="inline-flex items-center gap-1 text-xs font-semibold text-indigo-600 hover:text-indigo-500"
                >
                  View all <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
                </Link>
              </div>

              {campaigns.length === 0 ? (
                <p className="text-sm text-slate-500 py-4">No campaigns created yet.</p>
              ) : (
                <div className="divide-y divide-slate-100">
                  {campaigns.slice(0, 5).map((c) => (
                    <div key={c.id} className="py-3 flex items-center justify-between gap-3">
                      <div className="min-w-0">
                        <p className="font-medium text-sm text-slate-900 truncate">{c.name}</p>
                        <p className="text-xs text-slate-500 truncate">
                          {c.productName} • Ends {formatDateTime(c.endsAt)}
                        </p>
                      </div>
                      <div className="flex items-center gap-3 shrink-0">
                        <span className="text-xs text-slate-600">
                          {c.soldQuantity}/{c.allocatedTotalQuantity || c.requestedQuantity} sold
                        </span>
                        <Badge variant={campaignBadgeVariant(c.status)}>{c.status}</Badge>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </section>

            <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm space-y-4">
              <div className="flex items-center justify-between">
                <h2 className="text-base font-bold text-slate-900">Recent Products</h2>
                <Link
                  to="/seller/products"
                  className="inline-flex items-center gap-1 text-xs font-semibold text-indigo-600 hover:text-indigo-500"
                >
                  View all <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
                </Link>
              </div>

              {products.length === 0 ? (
                <p className="text-sm text-slate-500 py-4">No products created yet.</p>
              ) : (
                <div className="divide-y divide-slate-100">
                  {products.slice(0, 5).map((p) => (
                    <div key={p.id} className="py-3 flex items-center justify-between gap-3">
                      <div className="min-w-0">
                        <p className="font-medium text-sm text-slate-900 truncate">{p.name}</p>
                        <p className="text-xs text-slate-500 truncate">
                          SKU: {p.sku} • {p.category}
                        </p>
                      </div>
                      <div className="flex items-center gap-3 shrink-0">
                        <span className="text-sm font-semibold text-slate-900">{formatCurrency(p.price)}</span>
                        <Badge variant={p.active ? 'success' : 'neutral'}>
                          {p.active ? 'Active' : 'Inactive'}
                        </Badge>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </section>
          </div>
        </>
      )}
    </div>
  );
}
