import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, Clock, Flame, Package, Users } from 'lucide-react';
import type { PublicCampaignResponse } from '../../types/flashSale';
import { formatCountdown, formatCurrency, formatDateTime, formatNumber } from '../../utils/format';
import { Badge } from '../ui/Badge';

interface FlashSaleCardProps {
  campaign: PublicCampaignResponse;
  nowMs: number;
}

export function FlashSaleCard({ campaign, nowMs }: FlashSaleCardProps) {
  const [imgError, setImgError] = useState(false);

  useEffect(() => {
    setImgError(false);
  }, [campaign.productImageUrl]);
  const countdown = formatCountdown(campaign.endsAt, nowMs);
  const soldOut = campaign.availableQuantity <= 0;
  const lowStock = !soldOut && campaign.availableQuantity <= 5;

  return (
    <Link
      to={`/flash-sales/${campaign.id}`}
      className="group rounded-2xl border border-slate-200/90 bg-white overflow-hidden shadow-sm transition-all duration-200 hover:-translate-y-0.5 hover:border-indigo-300 hover:shadow-md flex flex-col justify-between"
    >
      <div>
        <div className="relative aspect-[16/9] w-full bg-slate-100 overflow-hidden flex items-center justify-center">
          {campaign.productImageUrl && !imgError ? (
            <img
              src={campaign.productImageUrl}
              alt={campaign.productName}
              loading="lazy"
              onError={() => setImgError(true)}
              className="h-full w-full object-cover transition-transform duration-300 group-hover:scale-105"
            />
          ) : (
            <div className="flex flex-col items-center gap-1.5 text-slate-300">
              <Package className="h-9 w-9" aria-hidden="true" />
              <span className="text-[11px] font-medium text-slate-400">No image</span>
            </div>
          )}
          <div className="absolute top-3 left-3">
            <Badge variant={soldOut ? 'danger' : lowStock ? 'warning' : 'indigo'}>
              <Flame className="h-3 w-3" aria-hidden="true" />
              {soldOut ? 'Sold Out' : lowStock ? 'Low Stock' : 'Live Drop'}
            </Badge>
          </div>
          <span className="absolute top-3 right-3 inline-flex items-center gap-1 rounded-md bg-white/95 backdrop-blur px-2 py-0.5 text-xs font-semibold text-slate-700 tabular-nums shadow-sm">
            <Clock className="h-3.5 w-3.5 text-indigo-600" aria-hidden="true" />
            {countdown.expired ? 'Ended' : countdown.text}
          </span>
        </div>

        <div className="p-5 pb-3 space-y-1">
          <h3 className="text-lg font-semibold text-slate-900 group-hover:text-indigo-600 transition-colors line-clamp-1">
            {campaign.name}
          </h3>
          <p className="text-sm font-medium text-slate-600 line-clamp-1">{campaign.productName}</p>
          {campaign.description && (
            <p className="text-xs text-slate-500 line-clamp-2 pt-0.5 leading-relaxed">{campaign.description}</p>
          )}
        </div>
      </div>

      <div className="px-5 pb-5 pt-3.5 space-y-3 border-t border-slate-100">
        <div className="flex items-baseline justify-between">
          <span className="text-xl font-bold text-slate-900 tabular-nums">
            {campaign.campaignPrice === 0 ? 'Free (₹0.00)' : formatCurrency(campaign.campaignPrice)}
          </span>
          <span
            className={`text-xs font-semibold tabular-nums ${
              soldOut ? 'text-rose-600' : lowStock ? 'text-amber-700' : 'text-emerald-700'
            }`}
          >
            {formatNumber(campaign.availableQuantity)} left
          </span>
        </div>

        <div className="flex items-center justify-between text-xs text-slate-500">
          <span className="inline-flex items-center gap-1">
            <Users className="h-3.5 w-3.5" aria-hidden="true" />
            Limit {campaign.perCustomerLimit}/user
          </span>
          <span className="inline-flex items-center gap-1 font-medium text-indigo-600 group-hover:gap-1.5 transition-all">
            {formatDateTime(campaign.endsAt).split(',')[0]}
            <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
          </span>
        </div>
      </div>
    </Link>
  );
}
