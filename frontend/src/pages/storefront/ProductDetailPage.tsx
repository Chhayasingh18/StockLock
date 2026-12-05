import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ArrowLeft, CheckCircle2, Flame, Package, RefreshCw, XCircle } from 'lucide-react';
import { ApiError } from '../../api/client';
import { productsApi } from '../../api/products';
import { Alert } from '../../components/ui/Alert';
import { Badge } from '../../components/ui/Badge';
import { Button } from '../../components/ui/Button';
import { Spinner } from '../../components/ui/Spinner';
import type { ProductResponse, PublicStockResponse } from '../../types/product';
import { formatCurrency, formatNumber } from '../../utils/format';

export function ProductDetailPage() {
  const { id } = useParams<{ id: string }>();

  const [product, setProduct] = useState<ProductResponse | null>(null);
  const [stock, setStock] = useState<PublicStockResponse | null>(null);
  const [stockUnavailable, setStockUnavailable] = useState(false);
  const [loading, setLoading] = useState(true);
  const [notFound, setNotFound] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [imgError, setImgError] = useState(false);

  const loadProduct = useCallback(async () => {
    if (!id) {
      setNotFound(true);
      setLoading(false);
      return;
    }

    setLoading(true);
    setError(null);
    setNotFound(false);
    setStockUnavailable(false);

    try {
      const productData = await productsApi.getPublicProductById(id);
      setProduct(productData);

      try {
        const stockData = await productsApi.getPublicProductStock(id);
        setStock(stockData);
      } catch (stockErr) {
        if (stockErr instanceof ApiError && stockErr.status === 404) {
          setStockUnavailable(true);
          setStock(null);
        } else {
          throw stockErr;
        }
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 404) {
        setNotFound(true);
      } else {
        setError(err instanceof ApiError ? err.message : 'Unable to load product details.');
      }
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    loadProduct();
  }, [loadProduct]);

  if (loading) {
    return <Spinner label="Loading product details..." />;
  }

  if (notFound || !product) {
    return (
      <div className="max-w-xl mx-auto rounded-2xl border border-slate-200 bg-white p-8 text-center space-y-4">
        <Package className="mx-auto h-10 w-10 text-slate-400" aria-hidden="true" />
        <h1 className="text-xl font-bold text-slate-900">Product not found</h1>
        <p className="text-sm text-slate-600">
          This product may have been deactivated or the link is invalid.
        </p>
        <Link to="/products">
          <Button variant="outline">Back to Catalog</Button>
        </Link>
      </div>
    );
  }

  if (error) {
    return (
      <div className="space-y-4">
        <Alert variant="error" message={error} />
        <Button variant="outline" size="sm" onClick={loadProduct}>
          <RefreshCw className="h-4 w-4" aria-hidden="true" />
          Retry
        </Button>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      <Link
        to="/products"
        className="inline-flex items-center gap-1.5 text-sm font-medium text-slate-600 hover:text-slate-900"
      >
        <ArrowLeft className="h-4 w-4" aria-hidden="true" />
        Back to Products
      </Link>

      <div className="rounded-2xl border border-slate-200 bg-white overflow-hidden shadow-sm grid md:grid-cols-2">
        <div className="aspect-square md:aspect-auto bg-slate-100 flex items-center justify-center min-h-[300px]">
          {product.imageUrl && !imgError ? (
            <img
              src={product.imageUrl}
              alt={product.name}
              onError={() => setImgError(true)}
              className="h-full w-full object-cover"
            />
          ) : (
            <Package className="h-16 w-16 text-slate-300" aria-hidden="true" />
          )}
        </div>

        <div className="p-6 sm:p-8 flex flex-col justify-between gap-6">
          <div className="space-y-4">
            <div className="flex flex-wrap items-center gap-2">
              <Badge variant="indigo">{product.category}</Badge>
              <span className="text-xs font-mono text-slate-500">SKU: {product.sku}</span>
            </div>

            <div className="space-y-1">
              <h1 className="text-2xl sm:text-3xl font-bold text-slate-900">{product.name}</h1>
              <p className="text-sm text-slate-500">Sold by {product.sellerName}</p>
            </div>

            <p className="text-3xl font-bold text-slate-900">{formatCurrency(product.price)}</p>

            {product.description && (
              <p className="text-sm leading-relaxed text-slate-600">{product.description}</p>
            )}
          </div>

          <div className="border-t border-slate-100 pt-5 space-y-4">
            <div className="flex items-center justify-between">
              <span className="text-sm font-medium text-slate-700">Live Stock Status</span>
              {stockUnavailable ? (
                <Badge variant="neutral">Inventory Not Initialized</Badge>
              ) : stock?.inStock ? (
                <Badge variant="success">
                  <CheckCircle2 className="h-3.5 w-3.5" aria-hidden="true" />
                  In Stock ({formatNumber(stock.availableQuantity)} available)
                </Badge>
              ) : (
                <Badge variant="danger">
                  <XCircle className="h-3.5 w-3.5" aria-hidden="true" />
                  Out of Stock
                </Badge>
              )}
            </div>

            <Link to="/flash-sales" className="block">
              <Button variant="outline" className="w-full">
                <Flame className="h-4 w-4 text-indigo-600" aria-hidden="true" />
                Check Active Flash Sales
              </Button>
            </Link>
          </div>
        </div>
      </div>
    </div>
  );
}
