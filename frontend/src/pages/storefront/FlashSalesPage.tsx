import { useCallback, useEffect, useState } from 'react';
import { Flame, RefreshCw } from 'lucide-react';
import { ApiError } from '../../api/client';
import { flashSalesApi } from '../../api/flashSales';
import { FlashSaleCard } from '../../components/storefront/FlashSaleCard';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/EmptyState';
import { Pagination } from '../../components/ui/Pagination';
import type { PagedResponse } from '../../types/common';
import type { PublicCampaignResponse } from '../../types/flashSale';

export function FlashSalesPage() {
  const [nowMs, setNowMs] = useState(() => Date.now());
  const [sort, setSort] = useState('startsAt,asc');
  const [page, setPage] = useState(0);

  const [data, setData] = useState<PagedResponse<PublicCampaignResponse> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const timer = window.setInterval(() => setNowMs(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, []);

  const fetchCampaigns = useCallback(() => {
    setLoading(true);
    setError(null);
    flashSalesApi
      .getPublicCampaigns({ page, size: 9, sort })
      .then((res) => setData(res))
      .catch((err) => {
        setError(err instanceof ApiError ? err.message : 'Unable to load active flash sales.');
      })
      .finally(() => setLoading(false));
  }, [page, sort]);

  useEffect(() => {
    fetchCampaigns();
  }, [fetchCampaigns]);

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Active Flash Sales</h1>
          <p className="text-sm text-slate-600">
            Live limited-stock campaigns currently open for customer reservations.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <label htmlFor="campaign-sort" className="text-xs font-medium text-slate-600">
            Sort by
          </label>
          <select
            id="campaign-sort"
            value={sort}
            onChange={(e) => {
              setSort(e.target.value);
              setPage(0);
            }}
            className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-800 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/20"
          >
            <option value="startsAt,asc">Started earliest</option>
            <option value="endsAt,asc">Ending soonest</option>
            <option value="campaignPrice,asc">Price: Low to High</option>
            <option value="campaignPrice,desc">Price: High to Low</option>
          </select>
        </div>
      </div>

      {loading ? (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {[0, 1, 2, 3, 4, 5].map((i) => (
            <div key={i} className="h-52 rounded-2xl border border-slate-200 bg-white animate-pulse" />
          ))}
        </div>
      ) : error ? (
        <div className="space-y-3">
          <Alert variant="error" message={error} />
          <Button variant="outline" size="sm" onClick={fetchCampaigns}>
            <RefreshCw className="h-4 w-4" aria-hidden="true" />
            Retry
          </Button>
        </div>
      ) : !data || data.content.length === 0 ? (
        <EmptyState
          icon={<Flame className="h-6 w-6" aria-hidden="true" />}
          title="No active flash sales right now"
          description="Only active campaigns within their live time window appear here. Check back soon."
        />
      ) : (
        <>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {data.content.map((campaign) => (
              <FlashSaleCard key={campaign.id} campaign={campaign} nowMs={nowMs} />
            ))}
          </div>

          <Pagination
            page={data.page}
            totalPages={data.totalPages}
            totalElements={data.totalElements}
            first={data.first}
            last={data.last}
            onPageChange={setPage}
          />
        </>
      )}
    </div>
  );
}
