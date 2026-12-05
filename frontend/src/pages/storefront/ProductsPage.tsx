import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Package, Search, X } from 'lucide-react';
import { ApiError } from '../../api/client';
import { productsApi } from '../../api/products';
import { ProductCard } from '../../components/storefront/ProductCard';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/EmptyState';
import { Pagination } from '../../components/ui/Pagination';
import type { PagedResponse } from '../../types/common';
import type { ProductResponse } from '../../types/product';

export function ProductsPage() {
  const [searchInput, setSearchInput] = useState('');
  const [categoryInput, setCategoryInput] = useState('');
  const [appliedSearch, setAppliedSearch] = useState('');
  const [appliedCategory, setAppliedCategory] = useState('');
  const [sort, setSort] = useState('createdAt,desc');
  const [page, setPage] = useState(0);

  const [data, setData] = useState<PagedResponse<ProductResponse> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const fetchProducts = useCallback(() => {
    setLoading(true);
    setError(null);
    productsApi
      .getPublicProducts({
        search: appliedSearch || undefined,
        category: appliedCategory || undefined,
        page,
        size: 12,
        sort,
      })
      .then((res) => setData(res))
      .catch((err) => {
        setError(err instanceof ApiError ? err.message : 'Unable to load products.');
      })
      .finally(() => setLoading(false));
  }, [appliedSearch, appliedCategory, page, sort]);

  useEffect(() => {
    fetchProducts();
  }, [fetchProducts]);

  function handleFilterSubmit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setPage(0);
    setAppliedSearch(searchInput.trim());
    setAppliedCategory(categoryInput.trim());
  }

  function handleClearFilters() {
    setSearchInput('');
    setCategoryInput('');
    setAppliedSearch('');
    setAppliedCategory('');
    setSort('createdAt,desc');
    setPage(0);
  }

  const hasFilters = Boolean(appliedSearch || appliedCategory);

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Product Catalog</h1>
          <p className="text-sm text-slate-600">Browse all active products and check live stock availability.</p>
        </div>

        <div className="flex items-center gap-2">
          <label htmlFor="product-sort" className="text-xs font-medium text-slate-600">
            Sort by
          </label>
          <select
            id="product-sort"
            value={sort}
            onChange={(e) => {
              setSort(e.target.value);
              setPage(0);
            }}
            className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-800 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/20"
          >
            <option value="createdAt,desc">Newest first</option>
            <option value="price,asc">Price: Low to High</option>
            <option value="price,desc">Price: High to Low</option>
            <option value="name,asc">Name: A to Z</option>
          </select>
        </div>
      </div>

      {/* Filter Bar */}
      <form
        onSubmit={handleFilterSubmit}
        className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm grid gap-3 sm:grid-cols-12"
      >
        <div className="sm:col-span-5 relative">
          <label htmlFor="product-search" className="sr-only">
            Search products
          </label>
          <Search className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 h-4 w-4 text-slate-400" />
          <input
            id="product-search"
            type="text"
            placeholder="Search by product name..."
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            className="w-full rounded-lg border border-slate-300 pl-9 pr-3 py-2 text-sm focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/20"
          />
        </div>

        <div className="sm:col-span-4">
          <label htmlFor="product-category" className="sr-only">
            Category
          </label>
          <input
            id="product-category"
            type="text"
            placeholder="Category (e.g. Electronics)"
            value={categoryInput}
            onChange={(e) => setCategoryInput(e.target.value)}
            className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/20"
          />
        </div>

        <div className="sm:col-span-3 flex gap-2">
          <Button type="submit" className="flex-1">
            Apply
          </Button>
          {hasFilters && (
            <Button type="button" variant="outline" onClick={handleClearFilters} aria-label="Clear filters">
              <X className="h-4 w-4" aria-hidden="true" />
            </Button>
          )}
        </div>
      </form>

      {/* Results */}
      {loading ? (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {[0, 1, 2, 3, 4, 5, 6, 7].map((i) => (
            <div key={i} className="h-64 rounded-2xl border border-slate-200 bg-white animate-pulse" />
          ))}
        </div>
      ) : error ? (
        <div className="space-y-3">
          <Alert variant="error" message={error} />
          <Button variant="outline" size="sm" onClick={fetchProducts}>
            Retry
          </Button>
        </div>
      ) : !data || data.content.length === 0 ? (
        <EmptyState
          icon={<Package className="h-6 w-6" aria-hidden="true" />}
          title={hasFilters ? 'No matching products found' : 'No products available'}
          description={
            hasFilters
              ? 'Try adjusting your search term or category filter.'
              : 'There are currently no active products in the catalog.'
          }
          action={
            hasFilters ? (
              <Button variant="outline" size="sm" onClick={handleClearFilters}>
                Clear filters
              </Button>
            ) : undefined
          }
        />
      ) : (
        <>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            {data.content.map((product) => (
              <ProductCard key={product.id} product={product} />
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
