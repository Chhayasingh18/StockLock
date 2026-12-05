import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Calendar, Eye, Flame, Play, Plus, RefreshCw, StopCircle, X, XCircle } from 'lucide-react';
import { ApiError } from '../../api/client';
import { flashSalesApi } from '../../api/flashSales';
import { productsApi } from '../../api/products';
import { Alert } from '../../components/ui/Alert';
import { Badge } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { ConfirmDialog } from '../../components/ui/ConfirmDialog';
import { EmptyState } from '../../components/ui/EmptyState';
import { Input } from '../../components/ui/Input';
import { Pagination } from '../../components/ui/Pagination';
import { Spinner } from '../../components/ui/Spinner';
import type { PagedResponse } from '../../types/common';
import type { CampaignStatus, SellerCampaignResponse } from '../../types/flashSale';
import type { ProductResponse } from '../../types/product';
import { formatCurrency, formatDateTime, formatNumber } from '../../utils/format';

function statusBadgeVariant(status: CampaignStatus): 'neutral' | 'indigo' | 'success' | 'warning' | 'danger' {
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

function toLocalDateTimeInput(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(
    date.getMinutes()
  )}`;
}

export function SellerCampaignsPage() {
  const [page, setPage] = useState(0);
  const [data, setData] = useState<PagedResponse<SellerCampaignResponse> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<{ variant: 'success' | 'error'; message: string } | null>(null);

  const [busyCampaignId, setBusyCampaignId] = useState<string | null>(null);
  const [detailCampaign, setDetailCampaign] = useState<SellerCampaignResponse | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);

  const [confirmAction, setConfirmAction] = useState<{
    campaign: SellerCampaignResponse;
    type: 'cancel' | 'end';
  } | null>(null);

  // Create Campaign modal state
  const [createOpen, setCreateOpen] = useState(false);
  const [activeProducts, setActiveProducts] = useState<ProductResponse[]>([]);
  const [productsLoading, setProductsLoading] = useState(false);
  const [productId, setProductId] = useState('');
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [campaignPrice, setCampaignPrice] = useState('999.00');
  const [requestedQuantity, setRequestedQuantity] = useState('25');
  const [perCustomerLimit, setPerCustomerLimit] = useState('2');
  const [startsAtInput, setStartsAtInput] = useState('');
  const [endsAtInput, setEndsAtInput] = useState('');
  const [createError, setCreateError] = useState<{ message: string; details?: string[] } | null>(null);
  const [creating, setCreating] = useState(false);

  const fetchCampaigns = useCallback(() => {
    setLoading(true);
    setError(null);
    flashSalesApi
      .getSellerCampaigns({ page, size: 10, sort: 'createdAt,desc' })
      .then((res) => setData(res))
      .catch((err) => {
        setError(err instanceof ApiError ? err.message : 'Unable to load campaigns.');
      })
      .finally(() => setLoading(false));
  }, [page]);

  useEffect(() => {
    fetchCampaigns();
  }, [fetchCampaigns]);

  async function openCreateModal() {
    const now = new Date();
    const defaultStart = new Date(now.getTime() + 5 * 60 * 1000);
    const defaultEnd = new Date(now.getTime() + 2 * 60 * 60 * 1000);

    setStartsAtInput(toLocalDateTimeInput(defaultStart));
    setEndsAtInput(toLocalDateTimeInput(defaultEnd));
    setName('');
    setDescription('');
    setCampaignPrice('999.00');
    setRequestedQuantity('25');
    setPerCustomerLimit('2');
    setCreateError(null);
    setCreateOpen(true);

    setProductsLoading(true);
    try {
      const res = await productsApi.getSellerProducts({ page: 0, size: 100, sort: 'name,asc' });
      const activeOnly = res.content.filter((p) => p.active);
      setActiveProducts(activeOnly);
      setProductId(activeOnly[0]?.id ?? '');
    } catch (err) {
      setCreateError({
        message: err instanceof ApiError ? err.message : 'Unable to load your active products.',
      });
    } finally {
      setProductsLoading(false);
    }
  }

  async function handleCreateSubmit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (creating) {
      return;
    }
    setCreateError(null);

    const priceNum = Number.parseFloat(campaignPrice);
    const qtyNum = Number.parseInt(requestedQuantity, 10);
    const limitNum = Number.parseInt(perCustomerLimit, 10);
    const startDate = new Date(startsAtInput);
    const endDate = new Date(endsAtInput);

    if (!productId || !name.trim() || Number.isNaN(priceNum) || priceNum < 0 || Number.isNaN(qtyNum) || Number.isNaN(limitNum)) {
      setCreateError({ message: 'Please complete all required fields with valid values.' });
      return;
    }
    if (Number.isNaN(startDate.getTime()) || Number.isNaN(endDate.getTime()) || endDate <= startDate) {
      setCreateError({ message: 'End time must be after start time.' });
      return;
    }

    setCreating(true);
    try {
      const created = await flashSalesApi.createSellerCampaign({
        productId,
        name: name.trim(),
        description: description.trim() || undefined,
        campaignPrice: priceNum,
        requestedQuantity: qtyNum,
        perCustomerLimit: limitNum,
        idempotencyKey: crypto.randomUUID(),
        startsAt: startDate.toISOString(),
        endsAt: endDate.toISOString(),
      });
      setCreateOpen(false);
      setFeedback({ variant: 'success', message: `Campaign "${created.name}" created in DRAFT status.` });
      fetchCampaigns();
    } catch (err) {
      if (err instanceof ApiError) {
        setCreateError({ message: err.message, details: err.details });
      } else {
        setCreateError({ message: 'Failed to create campaign.' });
      }
    } finally {
      setCreating(false);
    }
  }

  async function handleViewDetail(id: string) {
    setDetailLoading(true);
    setFeedback(null);
    try {
      const fresh = await flashSalesApi.getSellerCampaignById(id);
      setDetailCampaign(fresh);
    } catch (err) {
      setFeedback({
        variant: 'error',
        message: err instanceof ApiError ? err.message : 'Unable to load campaign details.',
      });
    } finally {
      setDetailLoading(false);
    }
  }

  async function runLifecycleAction(
    campaign: SellerCampaignResponse,
    action: 'schedule' | 'activate' | 'cancel' | 'end'
  ) {
    if (busyCampaignId) {
      return;
    }
    setBusyCampaignId(campaign.id);
    setFeedback(null);

    try {
      let updated: SellerCampaignResponse;
      if (action === 'schedule') {
        updated = await flashSalesApi.scheduleSellerCampaign(campaign.id);
      } else if (action === 'activate') {
        updated = await flashSalesApi.activateSellerCampaign(campaign.id);
      } else if (action === 'cancel') {
        updated = await flashSalesApi.cancelSellerCampaign(campaign.id);
      } else {
        updated = await flashSalesApi.endSellerCampaign(campaign.id);
      }

      setFeedback({
        variant: 'success',
        message: `Campaign "${updated.name}" is now ${updated.status}.`,
      });
      if (detailCampaign?.id === updated.id) {
        setDetailCampaign(updated);
      }
      setConfirmAction(null);
      fetchCampaigns();
    } catch (err) {
      setFeedback({
        variant: 'error',
        message: err instanceof ApiError ? err.message : `Failed to ${action} campaign.`,
      });
      setConfirmAction(null);
    } finally {
      setBusyCampaignId(null);
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Flash-Sale Campaigns</h1>
          <p className="text-sm text-slate-600">
            Create campaigns, allocate inventory upon activation, and manage campaign lifecycles.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <Button variant="outline" size="sm" onClick={fetchCampaigns} disabled={loading}>
            <RefreshCw className={`h-4 w-4 ${loading ? 'animate-spin' : ''}`} aria-hidden="true" />
            Refresh
          </Button>
          <Button size="sm" onClick={openCreateModal}>
            <Plus className="h-4 w-4" aria-hidden="true" />
            New Campaign
          </Button>
        </div>
      </div>

      {feedback && <Alert variant={feedback.variant} message={feedback.message} />}

      {loading && !data ? (
        <Spinner label="Loading your campaigns..." />
      ) : error ? (
        <div className="space-y-3">
          <Alert variant="error" message={error} />
          <Button variant="outline" size="sm" onClick={fetchCampaigns}>
            Retry
          </Button>
        </div>
      ) : !data || data.content.length === 0 ? (
        <EmptyState
          icon={<Flame className="h-6 w-6" aria-hidden="true" />}
          title="No flash-sale campaigns yet"
          description="Ensure your product is active with initialized inventory, then launch a campaign."
          action={
            <Button size="sm" onClick={openCreateModal}>
              <Plus className="h-4 w-4" aria-hidden="true" />
              Create Campaign
            </Button>
          }
        />
      ) : (
        <div className="space-y-4">
          <div className="rounded-2xl border border-slate-200 bg-white shadow-sm overflow-hidden">
            {/* Mobile card list (consistent with SellerProductsPage at 390px) */}
            <div className="sm:hidden divide-y divide-slate-100">
              {data.content.map((c) => {
                const isBusy = busyCampaignId === c.id;
                return (
                  <div key={c.id} className="p-4 space-y-3">
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0 space-y-1">
                        <p className="font-semibold text-slate-900 leading-snug break-words">{c.name}</p>
                        <p className="text-xs text-slate-500 break-words">
                          {c.productName} ({c.productSku})
                        </p>
                      </div>
                      <Badge variant={statusBadgeVariant(c.status)}>{c.status}</Badge>
                    </div>

                    <p className="text-xs text-slate-400">
                      {formatDateTime(c.startsAt)} → {formatDateTime(c.endsAt)}
                    </p>

                    <div className="flex items-center justify-between gap-2 text-xs">
                      <span className="text-sm font-semibold text-slate-900 tabular-nums">
                        {c.campaignPrice === 0 ? 'Free (₹0.00)' : formatCurrency(c.campaignPrice)}
                      </span>
                      <span className="text-slate-600 tabular-nums">
                        Sold: <strong className="text-slate-900">{formatNumber(c.soldQuantity)}</strong> • Pending:{' '}
                        <strong className="text-amber-700">{formatNumber(c.pendingQuantity)}</strong> • Req:{' '}
                        <strong className="text-slate-900">{formatNumber(c.requestedQuantity)}</strong>
                      </span>
                    </div>

                    <div className="flex flex-wrap items-center gap-1.5 pt-1">
                      <Button
                        variant="ghost"
                        size="sm"
                        onClick={() => handleViewDetail(c.id)}
                        disabled={detailLoading}
                      >
                        <Eye className="h-3.5 w-3.5" aria-hidden="true" />
                        Details
                      </Button>

                      {c.status === 'DRAFT' && (
                        <Button
                          variant="outline"
                          size="sm"
                          isLoading={isBusy}
                          disabled={Boolean(busyCampaignId)}
                          onClick={() => runLifecycleAction(c, 'schedule')}
                        >
                          <Calendar className="h-3.5 w-3.5" aria-hidden="true" />
                          Schedule
                        </Button>
                      )}

                      {(c.status === 'DRAFT' || c.status === 'SCHEDULED') && (
                        <Button
                          variant="primary"
                          size="sm"
                          isLoading={isBusy}
                          disabled={Boolean(busyCampaignId)}
                          onClick={() => runLifecycleAction(c, 'activate')}
                        >
                          <Play className="h-3.5 w-3.5" aria-hidden="true" />
                          Activate
                        </Button>
                      )}

                      {c.status === 'ACTIVE' && (
                        <Button
                          variant="secondary"
                          size="sm"
                          disabled={Boolean(busyCampaignId)}
                          onClick={() => setConfirmAction({ campaign: c, type: 'end' })}
                        >
                          <StopCircle className="h-3.5 w-3.5" aria-hidden="true" />
                          End
                        </Button>
                      )}

                      {(c.status === 'DRAFT' || c.status === 'SCHEDULED' || c.status === 'ACTIVE') && (
                        <Button
                          variant="ghost"
                          size="sm"
                          disabled={Boolean(busyCampaignId)}
                          onClick={() => setConfirmAction({ campaign: c, type: 'cancel' })}
                          className="text-rose-600 hover:bg-rose-50 hover:text-rose-700"
                        >
                          <XCircle className="h-3.5 w-3.5" aria-hidden="true" />
                          Cancel
                        </Button>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>

            {/* Tablet & Desktop table */}
            <div className="hidden sm:block overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="bg-slate-50 border-b border-slate-200 text-xs font-semibold uppercase tracking-wider text-slate-500">
                  <tr>
                    <th className="px-5 py-3.5">Campaign</th>
                    <th className="px-5 py-3.5">Price</th>
                    <th className="px-5 py-3.5">Accounting</th>
                    <th className="px-5 py-3.5">Status</th>
                    <th className="px-5 py-3.5 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {data.content.map((c) => {
                    const isBusy = busyCampaignId === c.id;
                    return (
                      <tr key={c.id} className="hover:bg-slate-50/70">
                        <td className="px-5 py-4">
                          <p className="font-semibold text-slate-900">{c.name}</p>
                          <p className="text-xs text-slate-500">
                            {c.productName} ({c.productSku})
                          </p>
                          <p className="text-xs text-slate-400">
                            {formatDateTime(c.startsAt)} → {formatDateTime(c.endsAt)}
                          </p>
                        </td>
                        <td className="px-5 py-4 font-semibold text-slate-900">
                          {c.campaignPrice === 0 ? 'Free (₹0.00)' : formatCurrency(c.campaignPrice)}
                        </td>
                        <td className="px-5 py-4 text-xs text-slate-600 space-y-1.5 min-w-[160px]">
                          <div className="flex items-center justify-between gap-2 tabular-nums">
                            <span>
                              Sold: <strong className="text-slate-900">{formatNumber(c.soldQuantity)}</strong>
                            </span>
                            <span>
                              Pending: <strong className="text-amber-700">{formatNumber(c.pendingQuantity)}</strong>
                            </span>
                          </div>
                          {c.allocatedTotalQuantity > 0 ? (
                            <div className="h-1.5 w-full rounded-full bg-slate-100 overflow-hidden flex">
                              <div
                                className="bg-emerald-500 h-full"
                                style={{
                                  width: `${Math.min(100, (c.soldQuantity / c.allocatedTotalQuantity) * 100)}%`,
                                }}
                              />
                              <div
                                className="bg-amber-400 h-full"
                                style={{
                                  width: `${Math.min(100, (c.pendingQuantity / c.allocatedTotalQuantity) * 100)}%`,
                                }}
                              />
                            </div>
                          ) : (
                            <p className="text-[11px] text-slate-400 tabular-nums">
                              Requested: {formatNumber(c.requestedQuantity)}
                            </p>
                          )}
                        </td>
                        <td className="px-5 py-4">
                          <Badge variant={statusBadgeVariant(c.status)}>{c.status}</Badge>
                        </td>
                        <td className="px-5 py-4">
                          <div className="flex flex-wrap items-center justify-end gap-1.5">
                            <Button
                              variant="ghost"
                              size="sm"
                              onClick={() => handleViewDetail(c.id)}
                              disabled={detailLoading}
                            >
                              <Eye className="h-3.5 w-3.5" aria-hidden="true" />
                              Details
                            </Button>

                            {c.status === 'DRAFT' && (
                              <Button
                                variant="outline"
                                size="sm"
                                isLoading={isBusy}
                                disabled={Boolean(busyCampaignId)}
                                onClick={() => runLifecycleAction(c, 'schedule')}
                              >
                                <Calendar className="h-3.5 w-3.5" aria-hidden="true" />
                                Schedule
                              </Button>
                            )}

                            {(c.status === 'DRAFT' || c.status === 'SCHEDULED') && (
                              <Button
                                variant="primary"
                                size="sm"
                                isLoading={isBusy}
                                disabled={Boolean(busyCampaignId)}
                                onClick={() => runLifecycleAction(c, 'activate')}
                              >
                                <Play className="h-3.5 w-3.5" aria-hidden="true" />
                                Activate
                              </Button>
                            )}

                            {c.status === 'ACTIVE' && (
                              <Button
                                variant="secondary"
                                size="sm"
                                disabled={Boolean(busyCampaignId)}
                                onClick={() => setConfirmAction({ campaign: c, type: 'end' })}
                              >
                                <StopCircle className="h-3.5 w-3.5" aria-hidden="true" />
                                End
                              </Button>
                            )}

                            {(c.status === 'DRAFT' || c.status === 'SCHEDULED' || c.status === 'ACTIVE') && (
                              <Button
                                variant="ghost"
                                size="sm"
                                disabled={Boolean(busyCampaignId)}
                                onClick={() => setConfirmAction({ campaign: c, type: 'cancel' })}
                                className="text-rose-600 hover:bg-rose-50 hover:text-rose-700"
                              >
                                <XCircle className="h-3.5 w-3.5" aria-hidden="true" />
                                Cancel
                              </Button>
                            )}
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>

          <Pagination
            page={data.page}
            totalPages={data.totalPages}
            totalElements={data.totalElements}
            first={data.first}
            last={data.last}
            onPageChange={setPage}
          />
        </div>
      )}

      {/* Create Campaign Modal */}
      {createOpen && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 px-4 py-6 overflow-y-auto"
          role="dialog"
          aria-modal="true"
          aria-labelledby="create-campaign-title"
        >
          <div className="w-full max-w-lg rounded-2xl border border-slate-200 bg-white p-6 shadow-xl space-y-5">
            <div className="flex items-center justify-between">
              <h2 id="create-campaign-title" className="text-lg font-bold text-slate-900">
                Create Flash-Sale Campaign
              </h2>
              <button
                type="button"
                onClick={() => setCreateOpen(false)}
                className="rounded-lg p-1 text-slate-400 hover:bg-slate-100 hover:text-slate-600"
                aria-label="Close campaign form"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            {createError && (
              <Alert variant="error" message={createError.message} details={createError.details} />
            )}

            {productsLoading ? (
              <Spinner label="Loading your active products..." />
            ) : activeProducts.length === 0 ? (
              <Alert
                variant="info"
                message="You need at least one active product with initialized inventory before creating a flash-sale campaign."
              />
            ) : (
              <form onSubmit={handleCreateSubmit} className="space-y-4">
                <div className="space-y-1.5">
                  <label htmlFor="camp-product" className="block text-sm font-medium text-slate-700">
                    Active Product
                  </label>
                  <select
                    id="camp-product"
                    value={productId}
                    onChange={(e) => setProductId(e.target.value)}
                    required
                    className="block w-full rounded-lg border border-slate-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/20"
                  >
                    {activeProducts.map((p) => (
                      <option key={p.id} value={p.id}>
                        {p.name} ({p.sku}) — {formatCurrency(p.price)}
                      </option>
                    ))}
                  </select>
                  <p className="text-xs text-slate-500">
                    Inventory must be initialized on the selected product before campaign creation.
                  </p>
                </div>

                <Input
                  label="Campaign Name"
                  name="name"
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                  placeholder="Midnight Tech Drop"
                  required
                />

                <div className="space-y-1.5">
                  <label htmlFor="camp-desc" className="block text-sm font-medium text-slate-700">
                    Description (optional)
                  </label>
                  <textarea
                    id="camp-desc"
                    rows={2}
                    maxLength={2000}
                    value={description}
                    onChange={(e) => setDescription(e.target.value)}
                    className="block w-full rounded-lg border border-slate-300 px-3.5 py-2 text-sm text-slate-900 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/20"
                  />
                </div>

                <div className="grid grid-cols-3 gap-3">
                  <Input
                    label="Price (INR)"
                    name="campaignPrice"
                    type="number"
                    step="0.01"
                    min="0.00"
                    value={campaignPrice}
                    onChange={(e) => setCampaignPrice(e.target.value)}
                    required
                  />
                  <Input
                    label="Quantity"
                    name="requestedQuantity"
                    type="number"
                    min="1"
                    value={requestedQuantity}
                    onChange={(e) => setRequestedQuantity(e.target.value)}
                    required
                  />
                  <Input
                    label="Limit / User"
                    name="perCustomerLimit"
                    type="number"
                    min="1"
                    value={perCustomerLimit}
                    onChange={(e) => setPerCustomerLimit(e.target.value)}
                    required
                  />
                </div>

                <div className="grid sm:grid-cols-2 gap-3">
                  <Input
                    label="Starts At (Local / IST)"
                    name="startsAt"
                    type="datetime-local"
                    value={startsAtInput}
                    onChange={(e) => setStartsAtInput(e.target.value)}
                    required
                  />
                  <Input
                    label="Ends At (Local / IST)"
                    name="endsAt"
                    type="datetime-local"
                    value={endsAtInput}
                    onChange={(e) => setEndsAtInput(e.target.value)}
                    required
                  />
                </div>

                <div className="flex justify-end gap-2 pt-2">
                  <Button type="button" variant="outline" onClick={() => setCreateOpen(false)}>
                    Cancel
                  </Button>
                  <Button type="submit" isLoading={creating}>
                    Create Draft Campaign
                  </Button>
                </div>
              </form>
            )}
          </div>
        </div>
      )}

      {/* Campaign Detail Modal */}
      {detailCampaign && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 px-4"
          role="dialog"
          aria-modal="true"
          aria-labelledby="campaign-detail-title"
        >
          <div className="w-full max-w-lg rounded-2xl border border-slate-200 bg-white p-6 shadow-xl space-y-4">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <h2 id="campaign-detail-title" className="text-lg font-bold text-slate-900">
                  {detailCampaign.name}
                </h2>
                <Badge variant={statusBadgeVariant(detailCampaign.status)}>{detailCampaign.status}</Badge>
              </div>
              <button
                type="button"
                onClick={() => setDetailCampaign(null)}
                className="rounded-lg p-1 text-slate-400 hover:bg-slate-100 hover:text-slate-600"
                aria-label="Close campaign details"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <div className="grid grid-cols-2 sm:grid-cols-3 gap-3 text-center">
              <div className="rounded-xl border border-slate-200 p-3">
                <p className="text-xs text-slate-500">Requested</p>
                <p className="text-lg font-bold text-slate-900">{detailCampaign.requestedQuantity}</p>
              </div>
              <div className="rounded-xl border border-slate-200 p-3">
                <p className="text-xs text-slate-500">Allocated Total</p>
                <p className="text-lg font-bold text-slate-900">{detailCampaign.allocatedTotalQuantity}</p>
              </div>
              <div className="rounded-xl border border-slate-200 p-3">
                <p className="text-xs text-slate-500">Remaining</p>
                <p className="text-lg font-bold text-indigo-700">{detailCampaign.allocatedRemainingQuantity}</p>
              </div>
              <div className="rounded-xl border border-slate-200 p-3">
                <p className="text-xs text-slate-500">Pending Holds</p>
                <p className="text-lg font-bold text-amber-700">{detailCampaign.pendingQuantity}</p>
              </div>
              <div className="rounded-xl border border-slate-200 p-3">
                <p className="text-xs text-slate-500">Sold</p>
                <p className="text-lg font-bold text-emerald-700">{detailCampaign.soldQuantity}</p>
              </div>
              <div className="rounded-xl border border-slate-200 p-3">
                <p className="text-xs text-slate-500">Released</p>
                <p className="text-lg font-bold text-slate-700">{detailCampaign.releasedQuantity}</p>
              </div>
            </div>

            <dl className="space-y-1.5 text-xs text-slate-600 border-t border-slate-100 pt-3">
              <div className="flex justify-between">
                <dt>Product</dt>
                <dd className="font-medium text-slate-900">
                  {detailCampaign.productName} ({detailCampaign.productSku})
                </dd>
              </div>
              <div className="flex justify-between">
                <dt>Campaign Price</dt>
                <dd className="font-medium text-slate-900">
                  {detailCampaign.campaignPrice === 0
                    ? 'Free (₹0.00)'
                    : formatCurrency(detailCampaign.campaignPrice)}
                </dd>
              </div>
              <div className="flex justify-between">
                <dt>Per-Customer Limit</dt>
                <dd className="font-medium text-slate-900">{detailCampaign.perCustomerLimit}</dd>
              </div>
              <div className="flex justify-between">
                <dt>Window</dt>
                <dd className="text-slate-900">
                  {formatDateTime(detailCampaign.startsAt)} → {formatDateTime(detailCampaign.endsAt)}
                </dd>
              </div>
            </dl>

            <div className="flex justify-end pt-2">
              <Button variant="outline" size="sm" onClick={() => setDetailCampaign(null)}>
                Close
              </Button>
            </div>
          </div>
        </div>
      )}

      {/* Confirm Cancel / End Dialog */}
      <ConfirmDialog
        open={Boolean(confirmAction)}
        title={confirmAction?.type === 'end' ? 'End active campaign?' : 'Cancel this campaign?'}
        description={
          confirmAction?.type === 'end'
            ? `Ending "${confirmAction.campaign.name}" will cancel all pending reservations and release remaining allocated stock back to general inventory.`
            : confirmAction
            ? `Cancelling "${confirmAction.campaign.name}" will cancel any pending reservations and release any unconsumed allocated stock back to inventory.`
            : ''
        }
        confirmLabel={confirmAction?.type === 'end' ? 'Yes, End Campaign' : 'Yes, Cancel Campaign'}
        cancelLabel="Keep Campaign"
        isLoading={Boolean(confirmAction && busyCampaignId === confirmAction.campaign.id)}
        onConfirm={() => confirmAction && runLifecycleAction(confirmAction.campaign, confirmAction.type)}
        onCancel={() => setConfirmAction(null)}
      />
    </div>
  );
}
