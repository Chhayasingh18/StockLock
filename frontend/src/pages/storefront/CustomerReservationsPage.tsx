import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { CheckCircle2, Clock, Eye, RefreshCw, Ticket, X, XCircle } from 'lucide-react';
import { ApiError } from '../../api/client';
import { flashSalesApi } from '../../api/flashSales';
import { Alert } from '../../components/ui/Alert';
import { Badge } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { ConfirmDialog } from '../../components/ui/ConfirmDialog';
import { EmptyState } from '../../components/ui/EmptyState';
import { Pagination } from '../../components/ui/Pagination';
import { Spinner } from '../../components/ui/Spinner';
import type { PagedResponse } from '../../types/common';
import type { ReservationResponse, ReservationStatus } from '../../types/flashSale';
import { formatCountdown, formatDateTime } from '../../utils/format';

function statusBadgeVariant(status: ReservationStatus): 'warning' | 'success' | 'danger' | 'neutral' {
  switch (status) {
    case 'PENDING':
      return 'warning';
    case 'CONFIRMED':
      return 'success';
    case 'EXPIRED':
      return 'danger';
    case 'CANCELLED':
      return 'neutral';
  }
}

export function CustomerReservationsPage() {
  const [nowMs, setNowMs] = useState(() => Date.now());
  const [page, setPage] = useState(0);
  const [data, setData] = useState<PagedResponse<ReservationResponse> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [actionBusyId, setActionBusyId] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<{ variant: 'success' | 'error'; message: string } | null>(null);
  const [cancelTarget, setCancelTarget] = useState<ReservationResponse | null>(null);

  const [detailReservation, setDetailReservation] = useState<ReservationResponse | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);

  useEffect(() => {
    const timer = window.setInterval(() => setNowMs(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, []);

  const fetchReservations = useCallback(() => {
    setLoading(true);
    setError(null);
    flashSalesApi
      .getCustomerReservations({ page, size: 10, sort: 'createdAt,desc' })
      .then((res) => setData(res))
      .catch((err) => {
        setError(err instanceof ApiError ? err.message : 'Unable to load your reservations.');
      })
      .finally(() => setLoading(false));
  }, [page]);

  useEffect(() => {
    fetchReservations();
  }, [fetchReservations]);

  async function handleViewDetail(id: string) {
    setDetailLoading(true);
    setFeedback(null);
    try {
      const fresh = await flashSalesApi.getCustomerReservationById(id);
      setDetailReservation(fresh);
    } catch (err) {
      setFeedback({
        variant: 'error',
        message: err instanceof ApiError ? err.message : 'Failed to load reservation details.',
      });
    } finally {
      setDetailLoading(false);
    }
  }

  async function handleConfirm(reservation: ReservationResponse) {
    if (actionBusyId) {
      return;
    }
    setActionBusyId(reservation.id);
    setFeedback(null);

    try {
      const updated = await flashSalesApi.confirmReservation(reservation.id);
      setFeedback({
        variant: 'success',
        message: `Reservation for "${updated.campaignName}" (${updated.quantity} unit(s)) confirmed.`,
      });
      if (detailReservation?.id === updated.id) {
        setDetailReservation(updated);
      }
      fetchReservations();
    } catch (err) {
      setFeedback({
        variant: 'error',
        message: err instanceof ApiError ? err.message : 'Could not confirm reservation.',
      });
      // Refresh in case inline expiration updated status to EXPIRED on 409
      fetchReservations();
    } finally {
      setActionBusyId(null);
    }
  }

  async function handleCancelConfirmed() {
    if (!cancelTarget || actionBusyId) {
      return;
    }
    setActionBusyId(cancelTarget.id);
    setFeedback(null);

    try {
      const updated = await flashSalesApi.cancelReservation(cancelTarget.id);
      setFeedback({
        variant: 'success',
        message: `Reservation for "${updated.campaignName}" has been cancelled.`,
      });
      if (detailReservation?.id === updated.id) {
        setDetailReservation(updated);
      }
      setCancelTarget(null);
      fetchReservations();
    } catch (err) {
      setFeedback({
        variant: 'error',
        message: err instanceof ApiError ? err.message : 'Could not cancel reservation.',
      });
      setCancelTarget(null);
      fetchReservations();
    } finally {
      setActionBusyId(null);
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">My Reservations</h1>
          <p className="text-sm text-slate-600">
            Confirm pending holds before their expiration timer runs out, or cancel if no longer needed.
          </p>
        </div>

        <Button variant="outline" size="sm" onClick={fetchReservations} disabled={loading}>
          <RefreshCw className={`h-4 w-4 ${loading ? 'animate-spin' : ''}`} aria-hidden="true" />
          Refresh
        </Button>
      </div>

      {feedback && <Alert variant={feedback.variant} message={feedback.message} />}

      {loading && !data ? (
        <Spinner label="Loading your reservations..." />
      ) : error ? (
        <div className="space-y-3">
          <Alert variant="error" message={error} />
          <Button variant="outline" size="sm" onClick={fetchReservations}>
            Retry
          </Button>
        </div>
      ) : !data || data.content.length === 0 ? (
        <EmptyState
          icon={<Ticket className="h-6 w-6" aria-hidden="true" />}
          title="No reservations yet"
          description="Explore active flash sales and reserve limited-drop inventory to see your holds here."
          action={
            <Link to="/flash-sales">
              <Button size="sm">Explore Flash Sales</Button>
            </Link>
          }
        />
      ) : (
        <div className="space-y-4">
          <div className="grid gap-4">
            {data.content.map((res) => {
              const countdown = formatCountdown(res.expiresAt, nowMs);
              const isPending = res.status === 'PENDING';
              const canAct = isPending && !countdown.expired;
              const isBusy = actionBusyId === res.id;

              return (
                <div
                  key={res.id}
                  className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm flex flex-col md:flex-row md:items-center justify-between gap-4"
                >
                  <div className="space-y-2">
                    <div className="flex flex-wrap items-center gap-2.5">
                      <Badge variant={statusBadgeVariant(res.status)}>{res.status}</Badge>
                      <Link
                        to={`/flash-sales/${res.campaignId}`}
                        className="font-semibold text-slate-900 hover:text-indigo-600 transition-colors"
                      >
                        {res.campaignName}
                      </Link>
                    </div>

                    <div className="flex flex-wrap items-center gap-x-5 gap-y-1 text-xs text-slate-600">
                      <span>
                        Quantity: <strong className="text-slate-900">{res.quantity}</strong>
                      </span>
                      <span>Created: {formatDateTime(res.createdAt)}</span>
                      <span>Expires: {formatDateTime(res.expiresAt)}</span>
                      {isPending && (
                        <span
                          className={`inline-flex items-center gap-1 font-semibold ${
                            countdown.expired ? 'text-rose-600' : 'text-amber-700'
                          }`}
                        >
                          <Clock className="h-3.5 w-3.5" aria-hidden="true" />
                          {countdown.expired ? 'Expired — awaiting sweep' : `${countdown.text} remaining`}
                        </span>
                      )}
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center gap-2">
                    <Button
                      variant="ghost"
                      size="sm"
                      onClick={() => handleViewDetail(res.id)}
                      disabled={detailLoading}
                    >
                      <Eye className="h-4 w-4" aria-hidden="true" />
                      Details
                    </Button>

                    {isPending && (
                      <>
                        <Button
                          variant="primary"
                          size="sm"
                          isLoading={isBusy}
                          disabled={!canAct || Boolean(actionBusyId)}
                          onClick={() => handleConfirm(res)}
                        >
                          <CheckCircle2 className="h-4 w-4" aria-hidden="true" />
                          Confirm
                        </Button>
                        <Button
                          variant="outline"
                          size="sm"
                          disabled={!canAct || Boolean(actionBusyId)}
                          onClick={() => setCancelTarget(res)}
                        >
                          <XCircle className="h-4 w-4" aria-hidden="true" />
                          Cancel
                        </Button>
                      </>
                    )}
                  </div>
                </div>
              );
            })}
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

      {/* Detail Modal */}
      {detailReservation && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 px-4"
          role="dialog"
          aria-modal="true"
          aria-labelledby="reservation-detail-title"
        >
          <div className="w-full max-w-md rounded-2xl border border-slate-200 bg-white p-6 shadow-xl space-y-4">
            <div className="flex items-center justify-between">
              <h2 id="reservation-detail-title" className="text-lg font-bold text-slate-900">
                Reservation Details
              </h2>
              <button
                type="button"
                onClick={() => setDetailReservation(null)}
                className="rounded-lg p-1 text-slate-400 hover:bg-slate-100 hover:text-slate-600"
                aria-label="Close reservation details"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <dl className="space-y-2.5 text-sm">
              <div className="flex justify-between gap-2">
                <dt className="text-slate-500">Campaign</dt>
                <dd className="font-medium text-slate-900 text-right">{detailReservation.campaignName}</dd>
              </div>
              <div className="flex justify-between gap-2">
                <dt className="text-slate-500">Status</dt>
                <dd>
                  <Badge variant={statusBadgeVariant(detailReservation.status)}>
                    {detailReservation.status}
                  </Badge>
                </dd>
              </div>
              <div className="flex justify-between gap-2">
                <dt className="text-slate-500">Quantity</dt>
                <dd className="font-medium text-slate-900">{detailReservation.quantity}</dd>
              </div>
              <div className="flex justify-between gap-2">
                <dt className="text-slate-500">Expires At</dt>
                <dd className="text-slate-900">{formatDateTime(detailReservation.expiresAt)}</dd>
              </div>
              <div className="flex justify-between gap-2">
                <dt className="text-slate-500">Created At</dt>
                <dd className="text-slate-900">{formatDateTime(detailReservation.createdAt)}</dd>
              </div>
              <div className="flex justify-between gap-2">
                <dt className="text-slate-500">Reservation ID</dt>
                <dd className="font-mono text-xs text-slate-700">{detailReservation.id}</dd>
              </div>
            </dl>

            <div className="flex justify-end pt-2">
              <Button variant="outline" size="sm" onClick={() => setDetailReservation(null)}>
                Close
              </Button>
            </div>
          </div>
        </div>
      )}

      {/* Cancel Confirmation Dialog */}
      <ConfirmDialog
        open={Boolean(cancelTarget)}
        title="Cancel this reservation?"
        description={
          cancelTarget
            ? `This will release your hold of ${cancelTarget.quantity} unit(s) for "${cancelTarget.campaignName}". This action cannot be undone.`
            : ''
        }
        confirmLabel="Yes, Cancel Reservation"
        cancelLabel="Keep Reservation"
        isLoading={Boolean(cancelTarget && actionBusyId === cancelTarget.id)}
        onConfirm={handleCancelConfirmed}
        onCancel={() => setCancelTarget(null)}
      />
    </div>
  );
}
