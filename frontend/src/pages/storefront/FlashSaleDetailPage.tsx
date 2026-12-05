import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { ArrowLeft, Clock, Flame, Package, RefreshCw, ShieldCheck, Ticket, Users } from 'lucide-react';
import { ApiError } from '../../api/client';
import { flashSalesApi } from '../../api/flashSales';
import { Alert } from '../../components/ui/Alert';
import { Badge } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { Spinner } from '../../components/ui/Spinner';
import { useAuth } from '../../context/AuthContext';
import type { PublicCampaignResponse, ReservationResponse } from '../../types/flashSale';
import { formatCountdown, formatCurrency, formatDateTime, formatNumber } from '../../utils/format';

export function FlashSaleDetailPage() {
  const { id } = useParams<{ id: string }>();
  const location = useLocation();
  const navigate = useNavigate();
  const { isAuthenticated, user } = useAuth();

  const [nowMs, setNowMs] = useState(() => Date.now());
  const [campaign, setCampaign] = useState<PublicCampaignResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [notFound, setNotFound] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);

  const [quantity, setQuantity] = useState(1);
  const [submitting, setSubmitting] = useState(false);
  const [imgError, setImgError] = useState(false);
  const [submitError, setSubmitError] = useState<{ message: string; details?: string[] } | null>(null);
  const [reservationResult, setReservationResult] = useState<{
    reservation: ReservationResponse;
    isReplay: boolean;
  } | null>(null);

  useEffect(() => {
    const timer = window.setInterval(() => setNowMs(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, []);

  const fetchCampaign = useCallback(async () => {
    if (!id) {
      setNotFound(true);
      setLoading(false);
      return;
    }

    setLoading(true);
    setNotFound(false);
    setLoadError(null);

    try {
      const data = await flashSalesApi.getPublicCampaignById(id);
      setCampaign(data);
    } catch (err) {
      if (err instanceof ApiError && err.status === 404) {
        setNotFound(true);
      } else {
        setLoadError(err instanceof ApiError ? err.message : 'Unable to load campaign details.');
      }
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    fetchCampaign();
  }, [fetchCampaign]);

  async function handleReserve(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!campaign || submitting) {
      return;
    }

    setSubmitError(null);
    setReservationResult(null);
    setSubmitting(true);

    try {
      const idempotencyKey = crypto.randomUUID();
      const { data, status } = await flashSalesApi.createReservation({
        campaignId: campaign.id,
        quantity,
        idempotencyKey,
      });

      setReservationResult({
        reservation: data,
        isReplay: status === 200,
      });

      // Refresh campaign availability from backend
      const updated = await flashSalesApi.getPublicCampaignById(campaign.id);
      setCampaign(updated);
    } catch (err) {
      if (err instanceof ApiError) {
        setSubmitError({ message: err.message, details: err.details });
      } else {
        setSubmitError({ message: 'Failed to create reservation. Please try again.' });
      }
    } finally {
      setSubmitting(false);
    }
  }

  if (loading) {
    return <Spinner label="Loading flash sale details..." />;
  }

  if (notFound || !campaign) {
    return (
      <div className="max-w-xl mx-auto rounded-2xl border border-slate-200 bg-white p-8 text-center space-y-4">
        <Flame className="mx-auto h-10 w-10 text-slate-400" aria-hidden="true" />
        <h1 className="text-xl font-bold text-slate-900">Flash sale not available</h1>
        <p className="text-sm text-slate-600">
          This campaign may have ended, been cancelled, or is not currently active.
        </p>
        <Link to="/flash-sales">
          <Button variant="outline">Browse Active Flash Sales</Button>
        </Link>
      </div>
    );
  }

  if (loadError) {
    return (
      <div className="space-y-4">
        <Alert variant="error" message={loadError} />
        <Button variant="outline" size="sm" onClick={fetchCampaign}>
          <RefreshCw className="h-4 w-4" aria-hidden="true" />
          Retry
        </Button>
      </div>
    );
  }

  const countdown = formatCountdown(campaign.endsAt, nowMs);
  const maxSelectable = Math.max(1, Math.min(campaign.perCustomerLimit, campaign.availableQuantity));
  const isOutOfStock = campaign.availableQuantity <= 0 || countdown.expired;

  return (
    <div className="space-y-6">
      <Link
        to="/flash-sales"
        className="inline-flex items-center gap-1.5 text-sm font-medium text-slate-600 hover:text-slate-900"
      >
        <ArrowLeft className="h-4 w-4" aria-hidden="true" />
        Back to Flash Sales
      </Link>

      <div className="grid gap-6 lg:grid-cols-12">
        {/* Campaign Info */}
        <div className="lg:col-span-7 rounded-2xl border border-slate-200 bg-white p-6 sm:p-8 shadow-sm space-y-6">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <Badge variant={isOutOfStock ? 'danger' : 'indigo'}>
              <Flame className="h-3.5 w-3.5" aria-hidden="true" />
              {countdown.expired ? 'Ended' : campaign.availableQuantity <= 0 ? 'Sold Out' : 'Active Drop'}
            </Badge>
            <span className="inline-flex items-center gap-1.5 text-sm font-semibold text-slate-700">
              <Clock className="h-4 w-4 text-indigo-600" aria-hidden="true" />
              {countdown.expired ? 'Campaign window ended' : `Ends in ${countdown.text}`}
            </span>
          </div>

          <div className="space-y-2">
            <h1 className="text-2xl sm:text-3xl font-bold text-slate-900">{campaign.name}</h1>
            {campaign.description && (
              <p className="text-sm text-slate-600 leading-relaxed">{campaign.description}</p>
            )}
          </div>

          <div className="rounded-xl border border-slate-200 bg-slate-50 p-4 flex flex-col sm:flex-row gap-4 items-start">
            <div className="h-24 w-24 shrink-0 rounded-lg border border-slate-200 bg-white overflow-hidden flex items-center justify-center">
              {campaign.productImageUrl && !imgError ? (
                <img
                  src={campaign.productImageUrl}
                  alt={campaign.productName}
                  onError={() => setImgError(true)}
                  className="h-full w-full object-cover"
                />
              ) : (
                <Package className="h-8 w-8 text-slate-300" aria-hidden="true" />
              )}
            </div>
            <div className="flex-1 min-w-0 space-y-2 w-full">
              <div className="flex items-center justify-between gap-2">
                <span className="inline-flex items-center gap-1.5 text-sm font-semibold text-slate-900 truncate">
                  {campaign.productName}
                </span>
                <Link
                  to={`/products/${campaign.productId}`}
                  className="text-xs font-semibold text-indigo-600 hover:text-indigo-500 shrink-0"
                >
                  View Product
                </Link>
              </div>
              {campaign.productDescription && (
                <p className="text-xs text-slate-600">{campaign.productDescription}</p>
              )}
            </div>
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-3 gap-4 border-t border-slate-100 pt-5">
            <div>
              <p className="text-xs text-slate-500">Campaign Price</p>
              <p className="text-xl font-bold text-slate-900">
                {campaign.campaignPrice === 0 ? 'Free (₹0.00)' : formatCurrency(campaign.campaignPrice)}
              </p>
            </div>
            <div>
              <p className="text-xs text-slate-500">Available Stock</p>
              <p className={`text-xl font-bold ${isOutOfStock ? 'text-rose-600' : 'text-emerald-700'}`}>
                {formatNumber(campaign.availableQuantity)}
              </p>
            </div>
            <div>
              <p className="text-xs text-slate-500">Per-Customer Limit</p>
              <p className="text-xl font-bold text-slate-900 inline-flex items-center gap-1">
                <Users className="h-4 w-4 text-slate-400" aria-hidden="true" />
                {formatNumber(campaign.perCustomerLimit)}
              </p>
            </div>
          </div>

          <div className="grid sm:grid-cols-2 gap-3 text-xs text-slate-500 border-t border-slate-100 pt-4">
            <p>Starts: {formatDateTime(campaign.startsAt)}</p>
            <p>Ends: {formatDateTime(campaign.endsAt)}</p>
          </div>
        </div>

        {/* Reservation Panel */}
        <div className="lg:col-span-5 rounded-2xl border border-slate-200 bg-white p-6 sm:p-8 shadow-sm space-y-5 h-fit">
          <div className="space-y-1">
            <h2 className="text-lg font-bold text-slate-900">Reserve Stock</h2>
            <p className="text-xs text-slate-500">
              Reservations temporarily hold stock until you confirm or cancel.
            </p>
          </div>

          {!isAuthenticated || !user ? (
            <div className="space-y-4">
              <Alert
                variant="info"
                message="Sign in with a Customer account to reserve items from this flash sale."
              />
              <Button
                className="w-full"
                size="lg"
                onClick={() => navigate('/login', { state: { from: location.pathname } })}
              >
                Sign in to Reserve
              </Button>
            </div>
          ) : user.role !== 'CUSTOMER' ? (
            <Alert
              variant="info"
              message={`You are signed in as ${user.role}. Only Customer accounts can create flash-sale reservations.`}
            />
          ) : (
            <form onSubmit={handleReserve} className="space-y-4">
              {submitError && (
                <Alert variant="error" message={submitError.message} details={submitError.details} />
              )}

              {reservationResult && (
                <div className="space-y-3">
                  <Alert
                    variant="success"
                    title={reservationResult.isReplay ? 'Existing Reservation Returned' : 'Reservation Created'}
                    message={`Reserved ${reservationResult.reservation.quantity} unit(s). Expires at ${formatDateTime(
                      reservationResult.reservation.expiresAt
                    )}.`}
                  />
                  <Link to="/reservations" className="block">
                    <Button variant="secondary" className="w-full" type="button">
                      <Ticket className="h-4 w-4" aria-hidden="true" />
                      Go to My Reservations to Confirm
                    </Button>
                  </Link>
                </div>
              )}

              <div className="space-y-1.5">
                <label htmlFor="reserve-quantity" className="block text-sm font-medium text-slate-700">
                  Quantity
                </label>
                <input
                  id="reserve-quantity"
                  type="number"
                  min={1}
                  max={maxSelectable}
                  value={quantity}
                  disabled={isOutOfStock || submitting}
                  onChange={(e) => {
                    const parsed = Number.parseInt(e.target.value, 10);
                    setQuantity(Number.isNaN(parsed) ? 1 : Math.max(1, Math.min(maxSelectable, parsed)));
                  }}
                  className="block w-full rounded-lg border border-slate-300 px-3.5 py-2.5 text-sm text-slate-900 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/20 disabled:bg-slate-100"
                />
                <p className="text-xs text-slate-500">
                  Maximum {campaign.perCustomerLimit} per customer ({campaign.availableQuantity} available).
                </p>
              </div>

              <Button
                type="submit"
                size="lg"
                className="w-full"
                isLoading={submitting}
                disabled={isOutOfStock || submitting}
              >
                <ShieldCheck className="h-4 w-4" aria-hidden="true" />
                {isOutOfStock ? 'Unavailable' : 'Reserve Now'}
              </Button>
            </form>
          )}
        </div>
      </div>
    </div>
  );
}
