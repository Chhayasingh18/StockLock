import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, Clock, Flame, Lock, Package, RefreshCw, ShieldCheck, Ticket } from 'lucide-react';
import { flashSalesApi } from '../../api/flashSales';
import { productsApi } from '../../api/products';
import { ApiError } from '../../api/client';
import { FlashSaleCard } from '../../components/storefront/FlashSaleCard';
import { ProductCard } from '../../components/storefront/ProductCard';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/EmptyState';
import { useAuth } from '../../context/AuthContext';
import type { PublicCampaignResponse } from '../../types/flashSale';
import type { ProductResponse } from '../../types/product';

export function StorefrontHomePage() {
  const { isAuthenticated, user } = useAuth();
  const [nowMs, setNowMs] = useState(() => Date.now());

  const [campaigns, setCampaigns] = useState<PublicCampaignResponse[]>([]);
  const [campaignsLoading, setCampaignsLoading] = useState(true);
  const [campaignsError, setCampaignsError] = useState<string | null>(null);

  const [products, setProducts] = useState<ProductResponse[]>([]);
  const [productsLoading, setProductsLoading] = useState(true);
  const [productsError, setProductsError] = useState<string | null>(null);

  useEffect(() => {
    const timer = window.setInterval(() => setNowMs(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, []);

  const loadHomeData = useCallback(() => {
    setCampaignsLoading(true);
    setCampaignsError(null);
    flashSalesApi
      .getPublicCampaigns({ page: 0, size: 3, sort: 'startsAt,asc' })
      .then((res) => setCampaigns(res.content))
      .catch((err) => {
        setCampaignsError(err instanceof ApiError ? err.message : 'Failed to load active flash sales.');
      })
      .finally(() => setCampaignsLoading(false));

    setProductsLoading(true);
    setProductsError(null);
    productsApi
      .getPublicProducts({ page: 0, size: 4, sort: 'createdAt,desc' })
      .then((res) => setProducts(res.content))
      .catch((err) => {
        setProductsError(err instanceof ApiError ? err.message : 'Failed to load products.');
      })
      .finally(() => setProductsLoading(false));
  }, []);

  useEffect(() => {
    loadHomeData();
  }, [loadHomeData]);

  return (
    <div className="space-y-14">
      {/* Hero */}
      <section className="relative overflow-hidden rounded-3xl bg-gradient-to-br from-slate-900 via-slate-900 to-indigo-950 p-8 sm:p-12 lg:p-14 text-white shadow-xl">
        <div
          className="pointer-events-none absolute -top-24 -right-24 h-80 w-80 rounded-full bg-indigo-500/20 blur-3xl"
          aria-hidden="true"
        />
        <div className="relative grid gap-8 lg:grid-cols-12 items-center">
          <div className="lg:col-span-8 space-y-6">
            <span className="inline-flex items-center gap-1.5 rounded-full bg-indigo-500/20 border border-indigo-400/30 px-3.5 py-1 text-xs font-semibold text-indigo-200">
              <ShieldCheck className="h-3.5 w-3.5" aria-hidden="true" />
              Concurrency-Safe Inventory & Flash Sales
            </span>
            <h1 className="text-3xl sm:text-4xl lg:text-5xl font-bold tracking-tight leading-tight">
              Reserve limited-drop inventory with zero overselling.
            </h1>
            <p className="text-base sm:text-lg text-slate-300 max-w-2xl leading-relaxed">
              Browse verified seller catalogs, join live flash-sale windows, and hold stock atomically while you confirm your purchase.
            </p>
            <div className="flex flex-wrap gap-3 pt-1">
              <Link to="/flash-sales">
                <Button size="lg" className="bg-indigo-500 hover:bg-indigo-400 text-white">
                  <Flame className="h-4 w-4" aria-hidden="true" />
                  Explore Flash Sales
                </Button>
              </Link>
              <Link to="/products">
                <Button
                  variant="outline"
                  size="lg"
                  className="border-slate-500/80 !bg-slate-800/80 !text-white hover:!bg-slate-700 hover:border-slate-400"
                >
                  <Package className="h-4 w-4" aria-hidden="true" />
                  Browse Catalog
                </Button>
              </Link>
              {isAuthenticated && user?.role === 'CUSTOMER' && (
                <Link to="/reservations">
                  <Button
                    variant="secondary"
                    size="lg"
                    className="!bg-white !text-slate-900 hover:!bg-slate-100"
                  >
                    <Ticket className="h-4 w-4" aria-hidden="true" />
                    My Reservations
                  </Button>
                </Link>
              )}
            </div>
          </div>

          <div className="lg:col-span-4 grid gap-3">
            <div className="rounded-2xl border border-white/10 bg-white/5 p-4 backdrop-blur-sm flex items-start gap-3">
              <Lock className="h-5 w-5 text-indigo-300 shrink-0 mt-0.5" aria-hidden="true" />
              <div>
                <p className="text-sm font-semibold text-white">Pessimistic Row Locking</p>
                <p className="text-xs text-slate-300 mt-0.5">
                  Campaign stock and per-customer limits are enforced atomically in PostgreSQL.
                </p>
              </div>
            </div>
            <div className="rounded-2xl border border-white/10 bg-white/5 p-4 backdrop-blur-sm flex items-start gap-3">
              <Clock className="h-5 w-5 text-indigo-300 shrink-0 mt-0.5" aria-hidden="true" />
              <div>
                <p className="text-sm font-semibold text-white">Timed Reservation Holds</p>
                <p className="text-xs text-slate-300 mt-0.5">
                  Unconfirmed holds expire automatically and return stock to the live pool.
                </p>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Featured Active Flash Sales */}
      <section className="space-y-5">
        <div className="flex items-end justify-between gap-4">
          <div>
            <h2 className="text-2xl font-bold tracking-tight text-slate-900">Live Flash Sales</h2>
            <p className="text-sm text-slate-600">Currently active drops within their reservation window.</p>
          </div>
          <Link
            to="/flash-sales"
            className="inline-flex items-center gap-1 text-sm font-semibold text-indigo-600 hover:text-indigo-500 shrink-0"
          >
            View all <ArrowRight className="h-4 w-4" aria-hidden="true" />
          </Link>
        </div>

        {campaignsLoading ? (
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {[0, 1, 2].map((i) => (
              <div key={i} className="h-52 rounded-2xl border border-slate-200 bg-white p-5 animate-pulse" />
            ))}
          </div>
        ) : campaignsError ? (
          <div className="space-y-3">
            <Alert variant="error" message={campaignsError} />
            <Button variant="outline" size="sm" onClick={loadHomeData}>
              <RefreshCw className="h-4 w-4" aria-hidden="true" />
              Retry
            </Button>
          </div>
        ) : campaigns.length === 0 ? (
          <EmptyState
            icon={<Flame className="h-6 w-6" aria-hidden="true" />}
            title="No active flash sales right now"
            description="Check back soon for new limited-quantity drops, or browse our full product catalog."
            action={
              <Link to="/products">
                <Button variant="outline" size="sm">Browse Products</Button>
              </Link>
            }
          />
        ) : (
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {campaigns.map((campaign) => (
              <FlashSaleCard key={campaign.id} campaign={campaign} nowMs={nowMs} />
            ))}
          </div>
        )}
      </section>

      {/* Featured Products */}
      <section className="space-y-5">
        <div className="flex items-end justify-between gap-4">
          <div>
            <h2 className="text-2xl font-bold tracking-tight text-slate-900">Featured Products</h2>
            <p className="text-sm text-slate-600">Recently added items from verified StockLock sellers.</p>
          </div>
          <Link
            to="/products"
            className="inline-flex items-center gap-1 text-sm font-semibold text-indigo-600 hover:text-indigo-500 shrink-0"
          >
            Browse catalog <ArrowRight className="h-4 w-4" aria-hidden="true" />
          </Link>
        </div>

        {productsLoading ? (
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            {[0, 1, 2, 3].map((i) => (
              <div key={i} className="h-64 rounded-2xl border border-slate-200 bg-white animate-pulse" />
            ))}
          </div>
        ) : productsError ? (
          <Alert variant="error" message={productsError} />
        ) : products.length === 0 ? (
          <EmptyState
            icon={<Package className="h-6 w-6" aria-hidden="true" />}
            title="No products available yet"
            description="Sellers haven't published active products yet."
          />
        ) : (
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            {products.map((product) => (
              <ProductCard key={product.id} product={product} />
            ))}
          </div>
        )}
      </section>
    </div>
  );
}
