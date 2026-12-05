import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowUpRight, Package } from 'lucide-react';
import type { ProductResponse } from '../../types/product';
import { formatCurrency } from '../../utils/format';
import { Badge } from '../ui/Badge';

interface ProductCardProps {
  product: ProductResponse;
}

export function ProductCard({ product }: ProductCardProps) {
  const [imgError, setImgError] = useState(false);

  useEffect(() => {
    setImgError(false);
  }, [product.imageUrl]);

  return (
    <Link
      to={`/products/${product.id}`}
      className="group rounded-2xl border border-slate-200/90 bg-white overflow-hidden shadow-sm transition-all duration-200 hover:-translate-y-0.5 hover:border-indigo-300 hover:shadow-md flex flex-col"
    >
      <div className="relative aspect-[4/3] w-full bg-slate-100 overflow-hidden flex items-center justify-center">
        {product.imageUrl && !imgError ? (
          <img
            src={product.imageUrl}
            alt={product.name}
            loading="lazy"
            onError={() => setImgError(true)}
            className="h-full w-full object-cover transition-transform duration-300 group-hover:scale-105"
          />
        ) : (
          <div className="flex flex-col items-center gap-1.5 text-slate-300">
            <Package className="h-10 w-10" aria-hidden="true" />
            <span className="text-[11px] font-medium text-slate-400">No image</span>
          </div>
        )}
        <span className="absolute top-3 right-3 rounded-full bg-white/90 backdrop-blur p-1.5 text-slate-500 opacity-0 group-hover:opacity-100 transition-opacity shadow-sm">
          <ArrowUpRight className="h-3.5 w-3.5 text-indigo-600" aria-hidden="true" />
        </span>
      </div>

      <div className="p-4 flex-1 flex flex-col justify-between gap-3">
        <div className="space-y-1.5">
          <Badge variant="neutral">{product.category}</Badge>
          <h3 className="font-semibold text-slate-900 line-clamp-1 group-hover:text-indigo-600 transition-colors">
            {product.name}
          </h3>
          {product.description && (
            <p className="text-xs text-slate-500 line-clamp-2 leading-relaxed">{product.description}</p>
          )}
        </div>

        <div className="flex items-center justify-between border-t border-slate-100 pt-3">
          <span className="text-base font-bold text-slate-900 tabular-nums">
            {formatCurrency(product.price)}
          </span>
          <span className="text-xs text-slate-500 truncate max-w-[140px]">by {product.sellerName}</span>
        </div>
      </div>
    </Link>
  );
}
