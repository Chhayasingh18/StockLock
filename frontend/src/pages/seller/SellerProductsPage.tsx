import { useCallback, useEffect, useRef, useState, type ChangeEvent, type FormEvent } from 'react';
import { Boxes, Camera, Edit3, Eye, Package, Plus, Power, RefreshCw, Trash2, Upload, X } from 'lucide-react';
import { ApiError } from '../../api/client';
import { inventoryApi } from '../../api/inventory';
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
import type { InventoryResponse } from '../../types/inventory';
import type { CreateProductRequest, ProductResponse } from '../../types/product';
import { formatCurrency, formatDateTime } from '../../utils/format';

interface ProductFormState {
  sku: string;
  name: string;
  description: string;
  category: string;
  price: string;
  imageUrl: string;
}

const emptyForm: ProductFormState = {
  sku: '',
  name: '',
  description: '',
  category: '',
  price: '',
  imageUrl: '',
};

const ALLOWED_IMAGE_MIME_TYPES = new Set(['image/jpeg', 'image/png', 'image/webp']);
const MAX_IMAGE_SIZE_BYTES = 2 * 1024 * 1024;

export function SellerProductsPage() {
  const [page, setPage] = useState(0);
  const [data, setData] = useState<PagedResponse<ProductResponse> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<{ variant: 'success' | 'error'; message: string } | null>(null);

  // Create / Edit modal state
  const [formModalOpen, setFormModalOpen] = useState(false);
  const [editingProduct, setEditingProduct] = useState<ProductResponse | null>(null);
  const [formState, setFormState] = useState<ProductFormState>(emptyForm);
  const [formError, setFormError] = useState<{ message: string; details?: string[] } | null>(null);
  const [formSubmitting, setFormSubmitting] = useState(false);

  // Product image upload & preview state (uses ObjectURL, never Base64)
  const [selectedImageFile, setSelectedImageFile] = useState<File | null>(null);
  const [imagePreviewUrl, setImagePreviewUrl] = useState<string | null>(null);
  const [imageBusy, setImageBusy] = useState(false);
  const [imageFeedback, setImageFeedback] = useState<{ variant: 'success' | 'error'; message: string } | null>(null);
  const [previewImgError, setPreviewImgError] = useState(false);
  const [failedThumbIds, setFailedThumbIds] = useState<Record<string, boolean>>({});
  const deviceFileInputRef = useRef<HTMLInputElement | null>(null);
  const cameraInputRef = useRef<HTMLInputElement | null>(null);

  // Deactivate confirm state
  const [deactivateTarget, setDeactivateTarget] = useState<ProductResponse | null>(null);
  const [statusBusyId, setStatusBusyId] = useState<string | null>(null);

  // Detail & Inventory modal state
  const [detailProduct, setDetailProduct] = useState<ProductResponse | null>(null);
  const [inventory, setInventory] = useState<InventoryResponse | null>(null);
  const [inventoryMissing, setInventoryMissing] = useState(false);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState<{ message: string; details?: string[] } | null>(null);

  const [initQty, setInitQty] = useState('100');
  const [adjustQty, setAdjustQty] = useState('');
  const [adjustReason, setAdjustReason] = useState('');
  const [invSubmitting, setInvSubmitting] = useState(false);

  const fetchProducts = useCallback(() => {
    setLoading(true);
    setError(null);
    productsApi
      .getSellerProducts({ page, size: 10, sort: 'createdAt,desc' })
      .then((res) => setData(res))
      .catch((err) => {
        setError(err instanceof ApiError ? err.message : 'Unable to load your products.');
      })
      .finally(() => setLoading(false));
  }, [page]);

  useEffect(() => {
    fetchProducts();
  }, [fetchProducts]);

  useEffect(() => {
    return () => {
      if (imagePreviewUrl) {
        URL.revokeObjectURL(imagePreviewUrl);
      }
    };
  }, [imagePreviewUrl]);

  function clearPendingImageSelection() {
    setSelectedImageFile(null);
    setImagePreviewUrl((prev) => {
      if (prev) URL.revokeObjectURL(prev);
      return null;
    });
    if (deviceFileInputRef.current) deviceFileInputRef.current.value = '';
    if (cameraInputRef.current) cameraInputRef.current.value = '';
  }

  function handleFileSelected(e: ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0];
    if (!file) return;

    setImageFeedback(null);
    setPreviewImgError(false);

    if (!ALLOWED_IMAGE_MIME_TYPES.has(file.type)) {
      setImageFeedback({
        variant: 'error',
        message: 'Unsupported format. Please select a JPEG, PNG, or WebP image.',
      });
      e.target.value = '';
      return;
    }

    if (file.size > MAX_IMAGE_SIZE_BYTES) {
      setImageFeedback({
        variant: 'error',
        message: 'Image file size must not exceed 2 MB.',
      });
      e.target.value = '';
      return;
    }

    setSelectedImageFile(file);
    const objectUrl = URL.createObjectURL(file);
    setImagePreviewUrl((prev) => {
      if (prev) URL.revokeObjectURL(prev);
      return objectUrl;
    });
  }

  async function handleUploadSelectedImageForExisting() {
    if (!editingProduct || !selectedImageFile) return;
    setImageBusy(true);
    setImageFeedback(null);
    try {
      const updated = await productsApi.uploadSellerProductImage(editingProduct.id, selectedImageFile);
      setEditingProduct(updated);
      setFormState((s) => ({ ...s, imageUrl: updated.imageUrl ?? '' }));
      setPreviewImgError(false);
      clearPendingImageSelection();
      setImageFeedback({ variant: 'success', message: 'Product image uploaded successfully.' });
      fetchProducts();
    } catch (err) {
      setImageFeedback({
        variant: 'error',
        message: err instanceof ApiError ? err.message : 'Failed to upload product image.',
      });
    } finally {
      setImageBusy(false);
    }
  }

  async function handleRemoveProductImage() {
    if (!editingProduct) return;
    setImageBusy(true);
    setImageFeedback(null);
    try {
      const updated = await productsApi.deleteSellerProductImage(editingProduct.id);
      setEditingProduct(updated);
      setFormState((s) => ({ ...s, imageUrl: '' }));
      setPreviewImgError(false);
      clearPendingImageSelection();
      setImageFeedback({ variant: 'success', message: 'Product image removed.' });
      fetchProducts();
    } catch (err) {
      setImageFeedback({
        variant: 'error',
        message: err instanceof ApiError ? err.message : 'Failed to remove product image.',
      });
    } finally {
      setImageBusy(false);
    }
  }

  function openCreateModal() {
    setEditingProduct(null);
    setFormState(emptyForm);
    setFormError(null);
    setImageFeedback(null);
    setPreviewImgError(false);
    clearPendingImageSelection();
    setFormModalOpen(true);
  }

  function openEditModal(product: ProductResponse) {
    setEditingProduct(product);
    setFormState({
      sku: product.sku,
      name: product.name,
      description: product.description ?? '',
      category: product.category,
      price: String(product.price),
      imageUrl: product.imageUrl ?? '',
    });
    setFormError(null);
    setImageFeedback(null);
    setPreviewImgError(false);
    clearPendingImageSelection();
    setFormModalOpen(true);
  }

  async function handleFormSubmit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setFormError(null);

    const parsedPrice = Number.parseFloat(formState.price);
    if (!formState.sku.trim() || !formState.name.trim() || !formState.category.trim() || Number.isNaN(parsedPrice)) {
      setFormError({ message: 'Please fill in SKU, name, category, and a valid price.' });
      return;
    }

    const payload: CreateProductRequest = {
      sku: formState.sku.trim(),
      name: formState.name.trim(),
      description: formState.description.trim() || undefined,
      category: formState.category.trim(),
      price: parsedPrice,
      imageUrl: formState.imageUrl.trim() || undefined,
    };

    setFormSubmitting(true);
    try {
      if (editingProduct) {
        let updated = await productsApi.updateSellerProduct(editingProduct.id, payload);
        if (selectedImageFile) {
          updated = await productsApi.uploadSellerProductImage(updated.id, selectedImageFile);
        }
        setFeedback({ variant: 'success', message: `Product "${updated.name}" updated.` });
      } else {
        const created = await productsApi.createSellerProduct(payload);
        if (selectedImageFile) {
          try {
            await productsApi.uploadSellerProductImage(created.id, selectedImageFile);
            setFeedback({ variant: 'success', message: `Product "${created.name}" created with image.` });
          } catch (uploadErr) {
            const msg = uploadErr instanceof ApiError ? uploadErr.message : 'Image upload failed.';
            setFeedback({
              variant: 'error',
              message: `Product "${created.name}" created, but image upload failed: ${msg}`,
            });
          }
        } else {
          setFeedback({ variant: 'success', message: `Product "${created.name}" created.` });
        }
      }
      clearPendingImageSelection();
      setFormModalOpen(false);
      fetchProducts();
    } catch (err) {
      if (err instanceof ApiError) {
        setFormError({ message: err.message, details: err.details });
      } else {
        setFormError({ message: 'Failed to save product.' });
      }
    } finally {
      setFormSubmitting(false);
    }
  }

  async function handleActivate(product: ProductResponse) {
    if (statusBusyId) {
      return;
    }
    setStatusBusyId(product.id);
    setFeedback(null);
    try {
      const updated = await productsApi.updateSellerProductStatus(product.id, { active: true });
      setFeedback({ variant: 'success', message: `Product "${updated.name}" activated.` });
      fetchProducts();
    } catch (err) {
      setFeedback({
        variant: 'error',
        message: err instanceof ApiError ? err.message : 'Failed to activate product.',
      });
    } finally {
      setStatusBusyId(null);
    }
  }

  async function handleConfirmDeactivate() {
    if (!deactivateTarget || statusBusyId) {
      return;
    }
    setStatusBusyId(deactivateTarget.id);
    setFeedback(null);
    try {
      await productsApi.deleteSellerProduct(deactivateTarget.id);
      setFeedback({ variant: 'success', message: `Product "${deactivateTarget.name}" deactivated.` });
      setDeactivateTarget(null);
      fetchProducts();
    } catch (err) {
      setFeedback({
        variant: 'error',
        message: err instanceof ApiError ? err.message : 'Failed to deactivate product.',
      });
      setDeactivateTarget(null);
    } finally {
      setStatusBusyId(null);
    }
  }

  async function openDetailAndInventory(productId: string) {
    setDetailLoading(true);
    setDetailError(null);
    setInventory(null);
    setInventoryMissing(false);
    setAdjustQty('');
    setAdjustReason('');

    try {
      const freshProduct = await productsApi.getSellerProductById(productId);
      setDetailProduct(freshProduct);

      try {
        const inv = await inventoryApi.getSellerInventory(productId);
        setInventory(inv);
      } catch (invErr) {
        if (invErr instanceof ApiError && invErr.status === 404) {
          setInventoryMissing(true);
        } else {
          throw invErr;
        }
      }
    } catch (err) {
      setFeedback({
        variant: 'error',
        message: err instanceof ApiError ? err.message : 'Unable to load product details.',
      });
    } finally {
      setDetailLoading(false);
    }
  }

  async function handleInitializeInventory(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!detailProduct || invSubmitting) {
      return;
    }
    setDetailError(null);

    const qty = Number.parseInt(initQty, 10);
    if (Number.isNaN(qty) || qty < 0) {
      setDetailError({ message: 'On-hand quantity must be 0 or greater.' });
      return;
    }

    setInvSubmitting(true);
    try {
      const inv = await inventoryApi.initializeInventory(detailProduct.id, { onHandQuantity: qty });
      setInventory(inv);
      setInventoryMissing(false);
      setFeedback({ variant: 'success', message: `Inventory initialized for "${detailProduct.name}".` });
    } catch (err) {
      if (err instanceof ApiError) {
        setDetailError({ message: err.message, details: err.details });
      } else {
        setDetailError({ message: 'Failed to initialize inventory.' });
      }
    } finally {
      setInvSubmitting(false);
    }
  }

  async function handleAdjustInventory(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!detailProduct || invSubmitting) {
      return;
    }
    setDetailError(null);

    const delta = Number.parseInt(adjustQty, 10);
    if (Number.isNaN(delta) || delta === 0) {
      setDetailError({ message: 'Adjustment quantity must be a non-zero integer (positive or negative).' });
      return;
    }
    if (!adjustReason.trim()) {
      setDetailError({ message: 'Please provide a reason for the stock adjustment.' });
      return;
    }

    setInvSubmitting(true);
    try {
      const inv = await inventoryApi.adjustInventory(detailProduct.id, {
        adjustmentQuantity: delta,
        reason: adjustReason.trim(),
      });
      setInventory(inv);
      setAdjustQty('');
      setAdjustReason('');
      setFeedback({ variant: 'success', message: `Inventory adjusted for "${detailProduct.name}".` });
    } catch (err) {
      if (err instanceof ApiError) {
        setDetailError({ message: err.message, details: err.details });
      } else {
        setDetailError({ message: 'Failed to adjust inventory.' });
      }
    } finally {
      setInvSubmitting(false);
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Products & Inventory</h1>
          <p className="text-sm text-slate-600">
            Create and manage your products, initialize stock, and adjust on-hand inventory.
          </p>
        </div>

        <div className="flex flex-wrap sm:flex-nowrap items-center gap-2 shrink-0">
          <Button variant="outline" size="sm" onClick={fetchProducts} disabled={loading} className="whitespace-nowrap">
            <RefreshCw className={`h-4 w-4 ${loading ? 'animate-spin' : ''}`} aria-hidden="true" />
            Refresh
          </Button>
          <Button size="sm" onClick={openCreateModal} className="whitespace-nowrap">
            <Plus className="h-4 w-4" aria-hidden="true" />
            New Product
          </Button>
        </div>
      </div>

      {feedback && <Alert variant={feedback.variant} message={feedback.message} />}

      {loading && !data ? (
        <Spinner label="Loading your products..." />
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
          title="No products yet"
          description="Create your first product to initialize inventory and launch flash-sale campaigns."
          action={
            <Button size="sm" onClick={openCreateModal}>
              <Plus className="h-4 w-4" aria-hidden="true" />
              Create Product
            </Button>
          }
        />
      ) : (
        <div className="space-y-4">
          <div className="rounded-2xl border border-slate-200 bg-white shadow-sm overflow-hidden">
            {/* Mobile card list (prevents horizontal product-name clipping at 390px) */}
            <div className="sm:hidden divide-y divide-slate-100">
              {data.content.map((product) => (
                <div key={product.id} className="p-4 space-y-3">
                  <div className="flex items-start gap-3">
                    <div className="h-12 w-12 shrink-0 rounded-lg border border-slate-200 bg-slate-100 overflow-hidden flex items-center justify-center">
                      {product.imageUrl && !failedThumbIds[product.id] ? (
                        <img
                          src={product.imageUrl}
                          alt={product.name}
                          loading="lazy"
                          onError={() => setFailedThumbIds((prev) => ({ ...prev, [product.id]: true }))}
                          className="h-full w-full object-cover"
                        />
                      ) : (
                        <Package className="h-5 w-5 text-slate-400" aria-hidden="true" />
                      )}
                    </div>
                    <div className="min-w-0 flex-1 space-y-1">
                      <p className="font-semibold text-slate-900 leading-snug break-words">{product.name}</p>
                      <p className="text-xs font-mono text-slate-500">SKU: {product.sku}</p>
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <Badge variant="neutral">{product.category}</Badge>
                      <Badge variant={product.active ? 'success' : 'neutral'}>
                        {product.active ? 'Active' : 'Inactive'}
                      </Badge>
                    </div>
                    <span className="text-sm font-semibold text-slate-900 tabular-nums">
                      {formatCurrency(product.price)}
                    </span>
                  </div>

                  <div className="flex flex-wrap items-center gap-2 pt-1">
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={() => openDetailAndInventory(product.id)}
                      disabled={detailLoading}
                    >
                      <Boxes className="h-3.5 w-3.5" aria-hidden="true" />
                      Inventory
                    </Button>
                    <Button variant="ghost" size="sm" onClick={() => openEditModal(product)}>
                      <Edit3 className="h-3.5 w-3.5" aria-hidden="true" />
                      Edit
                    </Button>
                    {product.active ? (
                      <Button
                        variant="ghost"
                        size="sm"
                        disabled={statusBusyId === product.id}
                        onClick={() => setDeactivateTarget(product)}
                        className="text-rose-600 hover:bg-rose-50 hover:text-rose-700"
                      >
                        <Power className="h-3.5 w-3.5" aria-hidden="true" />
                        Deactivate
                      </Button>
                    ) : (
                      <Button
                        variant="ghost"
                        size="sm"
                        disabled={statusBusyId === product.id}
                        onClick={() => handleActivate(product)}
                        className="text-emerald-700 hover:bg-emerald-50"
                      >
                        <Power className="h-3.5 w-3.5" aria-hidden="true" />
                        Activate
                      </Button>
                    )}
                  </div>
                </div>
              ))}
            </div>

            {/* Tablet & Desktop table */}
            <div className="hidden sm:block overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="bg-slate-50 border-b border-slate-200 text-xs font-semibold uppercase tracking-wider text-slate-500">
                  <tr>
                    <th className="px-5 py-3.5">Product</th>
                    <th className="px-5 py-3.5">Category</th>
                    <th className="px-5 py-3.5">Price</th>
                    <th className="px-5 py-3.5">Status</th>
                    <th className="px-5 py-3.5 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {data.content.map((product) => (
                    <tr key={product.id} className="hover:bg-slate-50/70">
                      <td className="px-5 py-4">
                        <div className="flex items-center gap-3">
                          <div className="h-10 w-10 shrink-0 rounded-lg border border-slate-200 bg-slate-100 overflow-hidden flex items-center justify-center">
                            {product.imageUrl && !failedThumbIds[product.id] ? (
                              <img
                                src={product.imageUrl}
                                alt={product.name}
                                loading="lazy"
                                onError={() => setFailedThumbIds((prev) => ({ ...prev, [product.id]: true }))}
                                className="h-full w-full object-cover"
                              />
                            ) : (
                              <Package className="h-4 w-4 text-slate-400" aria-hidden="true" />
                            )}
                          </div>
                          <div className="min-w-0">
                            <p className="font-semibold text-slate-900 truncate">{product.name}</p>
                            <p className="text-xs font-mono text-slate-500">SKU: {product.sku}</p>
                          </div>
                        </div>
                      </td>
                      <td className="px-5 py-4">
                        <Badge variant="neutral">{product.category}</Badge>
                      </td>
                      <td className="px-5 py-4 font-semibold text-slate-900">
                        {formatCurrency(product.price)}
                      </td>
                      <td className="px-5 py-4">
                        <Badge variant={product.active ? 'success' : 'neutral'}>
                          {product.active ? 'Active' : 'Inactive'}
                        </Badge>
                      </td>
                      <td className="px-5 py-4">
                        <div className="flex items-center justify-end gap-2">
                          <Button
                            variant="outline"
                            size="sm"
                            onClick={() => openDetailAndInventory(product.id)}
                            disabled={detailLoading}
                          >
                            <Boxes className="h-3.5 w-3.5" aria-hidden="true" />
                            Inventory
                          </Button>
                          <Button variant="ghost" size="sm" onClick={() => openEditModal(product)}>
                            <Edit3 className="h-3.5 w-3.5" aria-hidden="true" />
                            Edit
                          </Button>
                          {product.active ? (
                            <Button
                              variant="ghost"
                              size="sm"
                              disabled={statusBusyId === product.id}
                              onClick={() => setDeactivateTarget(product)}
                              className="text-rose-600 hover:bg-rose-50 hover:text-rose-700"
                            >
                              <Power className="h-3.5 w-3.5" aria-hidden="true" />
                              Deactivate
                            </Button>
                          ) : (
                            <Button
                              variant="ghost"
                              size="sm"
                              isLoading={statusBusyId === product.id}
                              onClick={() => handleActivate(product)}
                              className="text-emerald-700 hover:bg-emerald-50"
                            >
                              <Power className="h-3.5 w-3.5" aria-hidden="true" />
                              Activate
                            </Button>
                          )}
                        </div>
                      </td>
                    </tr>
                  ))}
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

      {/* Create / Edit Product Modal */}
      {formModalOpen && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 px-4 py-6 overflow-y-auto"
          role="dialog"
          aria-modal="true"
          aria-labelledby="product-form-title"
        >
          <div className="w-full max-w-lg rounded-2xl border border-slate-200 bg-white p-6 shadow-xl space-y-5">
            <div className="flex items-center justify-between">
              <h2 id="product-form-title" className="text-lg font-bold text-slate-900">
                {editingProduct ? 'Edit Product' : 'Create Product'}
              </h2>
              <button
                type="button"
                onClick={() => setFormModalOpen(false)}
                className="rounded-lg p-1 text-slate-400 hover:bg-slate-100 hover:text-slate-600"
                aria-label="Close product form"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            {formError && <Alert variant="error" message={formError.message} details={formError.details} />}

            <form onSubmit={handleFormSubmit} className="space-y-4">
              <div className="grid sm:grid-cols-2 gap-4">
                <Input
                  label="SKU"
                  name="sku"
                  value={formState.sku}
                  onChange={(e) => setFormState((s) => ({ ...s, sku: e.target.value }))}
                  placeholder="SKU-1001"
                  required
                />
                <Input
                  label="Category"
                  name="category"
                  value={formState.category}
                  onChange={(e) => setFormState((s) => ({ ...s, category: e.target.value }))}
                  placeholder="Electronics"
                  required
                />
              </div>

              <Input
                label="Product Name"
                name="name"
                value={formState.name}
                onChange={(e) => setFormState((s) => ({ ...s, name: e.target.value }))}
                placeholder="Wireless Noise-Cancelling Headphones"
                required
              />

              <div className="space-y-1.5">
                <label htmlFor="product-desc" className="block text-sm font-medium text-slate-700">
                  Description (optional)
                </label>
                <textarea
                  id="product-desc"
                  rows={3}
                  maxLength={2000}
                  value={formState.description}
                  onChange={(e) => setFormState((s) => ({ ...s, description: e.target.value }))}
                  placeholder="Key product specifications..."
                  className="block w-full rounded-lg border border-slate-300 px-3.5 py-2 text-sm text-slate-900 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/20"
                />
              </div>

              <div className="grid sm:grid-cols-2 gap-4">
                <Input
                  label="Price (INR)"
                  name="price"
                  type="number"
                  step="0.01"
                  min="0.01"
                  value={formState.price}
                  onChange={(e) => setFormState((s) => ({ ...s, price: e.target.value }))}
                  placeholder="1999.00"
                  required
                />
                <Input
                  label="Image URL (optional)"
                  name="imageUrl"
                  type="url"
                  value={formState.imageUrl}
                  onChange={(e) => {
                    setPreviewImgError(false);
                    setFormState((s) => ({ ...s, imageUrl: e.target.value }));
                  }}
                  placeholder="https://example.com/image.jpg"
                />
              </div>

              {/* Product Image Upload & Camera Capture */}
              <div className="rounded-xl border border-slate-200 bg-slate-50 p-4 space-y-3">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-sm font-medium text-slate-800">Product Image</span>
                  <span className="text-xs text-slate-500">JPEG, PNG, WebP • Max 2 MB</span>
                </div>

                <div className="flex flex-col sm:flex-row items-start sm:items-center gap-4">
                  <div className="h-20 w-20 shrink-0 rounded-xl border border-slate-200 bg-white overflow-hidden flex items-center justify-center">
                    {(imagePreviewUrl || (formState.imageUrl.trim() && !previewImgError)) ? (
                      <img
                        src={imagePreviewUrl ?? formState.imageUrl.trim()}
                        alt="Product preview"
                        onError={() => setPreviewImgError(true)}
                        className="h-full w-full object-cover"
                      />
                    ) : (
                      <Package className="h-7 w-7 text-slate-300" aria-hidden="true" />
                    )}
                  </div>

                  <div className="flex-1 space-y-2 w-full">
                    <input
                      ref={deviceFileInputRef}
                      type="file"
                      accept="image/jpeg,image/png,image/webp"
                      onChange={handleFileSelected}
                      className="hidden"
                      aria-label="Choose product image from device"
                    />
                    <input
                      ref={cameraInputRef}
                      type="file"
                      accept="image/jpeg,image/png,image/webp"
                      capture="environment"
                      onChange={handleFileSelected}
                      className="hidden"
                      aria-label="Capture product image using camera"
                    />

                    <div className="flex flex-wrap gap-2">
                      <Button
                        type="button"
                        variant="outline"
                        size="sm"
                        disabled={imageBusy || formSubmitting}
                        onClick={() => deviceFileInputRef.current?.click()}
                      >
                        <Upload className="h-3.5 w-3.5" aria-hidden="true" />
                        {formState.imageUrl || imagePreviewUrl ? 'Replace Image' : 'Choose Image'}
                      </Button>

                      <Button
                        type="button"
                        variant="outline"
                        size="sm"
                        disabled={imageBusy || formSubmitting}
                        onClick={() => cameraInputRef.current?.click()}
                      >
                        <Camera className="h-3.5 w-3.5" aria-hidden="true" />
                        Take Photo
                      </Button>

                      {editingProduct && selectedImageFile && (
                        <Button
                          type="button"
                          size="sm"
                          isLoading={imageBusy}
                          disabled={formSubmitting}
                          onClick={handleUploadSelectedImageForExisting}
                        >
                          Upload Now
                        </Button>
                      )}

                      {selectedImageFile && (
                        <Button
                          type="button"
                          variant="ghost"
                          size="sm"
                          disabled={imageBusy || formSubmitting}
                          onClick={clearPendingImageSelection}
                        >
                          Clear
                        </Button>
                      )}

                      {editingProduct && formState.imageUrl && !selectedImageFile && (
                        <Button
                          type="button"
                          variant="ghost"
                          size="sm"
                          disabled={imageBusy || formSubmitting}
                          onClick={handleRemoveProductImage}
                          className="text-rose-600 hover:bg-rose-50 hover:text-rose-700"
                        >
                          <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                          Remove
                        </Button>
                      )}
                    </div>

                    <p className="text-xs text-slate-500">
                      {selectedImageFile
                        ? `Selected: ${selectedImageFile.name} (${(selectedImageFile.size / 1024).toFixed(0)} KB) — ${
                            editingProduct ? 'click "Upload Now" or "Save Changes".' : 'will upload automatically when product is created.'
                          }`
                        : 'Select an image from your device or take a photo on mobile.'}
                    </p>
                  </div>
                </div>

                {imageFeedback && (
                  <Alert variant={imageFeedback.variant} message={imageFeedback.message} />
                )}
              </div>

              <div className="flex justify-end gap-2 pt-2">
                <Button type="button" variant="outline" onClick={() => setFormModalOpen(false)}>
                  Cancel
                </Button>
                <Button type="submit" isLoading={formSubmitting}>
                  {editingProduct ? 'Save Changes' : 'Create Product'}
                </Button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Product Detail & Inventory Modal */}
      {detailProduct && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 px-4 py-6 overflow-y-auto"
          role="dialog"
          aria-modal="true"
          aria-labelledby="product-detail-title"
        >
          <div className="w-full max-w-lg rounded-2xl border border-slate-200 bg-white p-6 shadow-xl space-y-5">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <Eye className="h-5 w-5 text-indigo-600" aria-hidden="true" />
                <h2 id="product-detail-title" className="text-lg font-bold text-slate-900">
                  {detailProduct.name}
                </h2>
              </div>
              <button
                type="button"
                onClick={() => setDetailProduct(null)}
                className="rounded-lg p-1 text-slate-400 hover:bg-slate-100 hover:text-slate-600"
                aria-label="Close inventory dialog"
              >
                <X className="h-5 w-5" />
              </button>
            </div>

            <div className="rounded-xl bg-slate-50 border border-slate-200 p-4 text-xs text-slate-600 space-y-1">
              <p>
                <strong>SKU:</strong> {detailProduct.sku} • <strong>Category:</strong> {detailProduct.category}
              </p>
              <p>
                <strong>Price:</strong> {formatCurrency(detailProduct.price)} •{' '}
                <strong>Status:</strong> {detailProduct.active ? 'Active' : 'Inactive'}
              </p>
              {detailProduct.description && <p className="pt-1">{detailProduct.description}</p>}
            </div>

            {detailError && (
              <Alert variant="error" message={detailError.message} details={detailError.details} />
            )}

            {inventoryMissing ? (
              <form onSubmit={handleInitializeInventory} className="space-y-4 border-t border-slate-100 pt-4">
                <Alert
                  variant="info"
                  message="Inventory has not been initialized for this product yet. Initialize on-hand stock before activating flash sales."
                />
                <Input
                  label="Initial On-Hand Quantity"
                  name="initQty"
                  type="number"
                  min={0}
                  value={initQty}
                  onChange={(e) => setInitQty(e.target.value)}
                  required
                />
                <div className="flex justify-end gap-2">
                  <Button type="button" variant="outline" onClick={() => setDetailProduct(null)}>
                    Close
                  </Button>
                  <Button type="submit" isLoading={invSubmitting}>
                    Initialize Inventory
                  </Button>
                </div>
              </form>
            ) : inventory ? (
              <div className="space-y-5 border-t border-slate-100 pt-4">
                <div className="grid grid-cols-3 gap-3 text-center">
                  <div className="rounded-xl border border-slate-200 p-3">
                    <p className="text-xs text-slate-500">On Hand</p>
                    <p className="text-xl font-bold text-slate-900 tabular-nums">{inventory.onHandQuantity}</p>
                  </div>
                  <div className="rounded-xl border border-slate-200 p-3">
                    <p className="text-xs text-slate-500">Reserved</p>
                    <p className="text-xl font-bold text-amber-700 tabular-nums">{inventory.reservedQuantity}</p>
                  </div>
                  <div className="rounded-xl border border-slate-200 p-3">
                    <p className="text-xs text-slate-500">Available</p>
                    <p className="text-xl font-bold text-emerald-700 tabular-nums">{inventory.availableQuantity}</p>
                  </div>
                </div>
                {inventory.onHandQuantity > 0 && (
                  <div className="space-y-1">
                    <div className="h-2 w-full rounded-full bg-slate-100 overflow-hidden flex">
                      <div
                        className="bg-emerald-500 h-full"
                        style={{
                          width: `${Math.min(100, (inventory.availableQuantity / inventory.onHandQuantity) * 100)}%`,
                        }}
                      />
                      <div
                        className="bg-amber-400 h-full"
                        style={{
                          width: `${Math.min(100, (inventory.reservedQuantity / inventory.onHandQuantity) * 100)}%`,
                        }}
                      />
                    </div>
                    <div className="flex justify-between text-[11px] text-slate-500">
                      <span>Available ({inventory.availableQuantity})</span>
                      <span>Reserved ({inventory.reservedQuantity})</span>
                    </div>
                  </div>
                )}
                <p className="text-xs text-slate-500">Last updated: {formatDateTime(inventory.updatedAt)}</p>

                <form onSubmit={handleAdjustInventory} className="space-y-3 border-t border-slate-100 pt-4">
                  <h3 className="text-sm font-semibold text-slate-900">Adjust Stock</h3>
                  <div className="grid sm:grid-cols-2 gap-3">
                    <Input
                      label="Adjustment (+/-)"
                      name="adjustQty"
                      type="number"
                      placeholder="e.g. 25 or -5"
                      value={adjustQty}
                      onChange={(e) => setAdjustQty(e.target.value)}
                      required
                    />
                    <Input
                      label="Reason"
                      name="adjustReason"
                      placeholder="Restock shipment"
                      value={adjustReason}
                      onChange={(e) => setAdjustReason(e.target.value)}
                      required
                    />
                  </div>
                  <div className="flex justify-end gap-2 pt-1">
                    <Button type="button" variant="outline" onClick={() => setDetailProduct(null)}>
                      Close
                    </Button>
                    <Button type="submit" isLoading={invSubmitting}>
                      Apply Adjustment
                    </Button>
                  </div>
                </form>
              </div>
            ) : null}
          </div>
        </div>
      )}

      {/* Deactivate Confirmation Dialog */}
      <ConfirmDialog
        open={Boolean(deactivateTarget)}
        title="Deactivate this product?"
        description={
          deactivateTarget
            ? `"${deactivateTarget.name}" will be hidden from the public catalog and cannot be used for new flash-sale campaigns while inactive.`
            : ''
        }
        confirmLabel="Deactivate Product"
        cancelLabel="Cancel"
        isLoading={Boolean(deactivateTarget && statusBusyId === deactivateTarget.id)}
        onConfirm={handleConfirmDeactivate}
        onCancel={() => setDeactivateTarget(null)}
      />
    </div>
  );
}
