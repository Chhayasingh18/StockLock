import { Navigate, Route, Routes } from 'react-router-dom';
import { ProtectedRoute } from './components/layout/ProtectedRoute';
import { SellerLayout } from './components/layout/SellerLayout';
import { StorefrontLayout } from './components/layout/StorefrontLayout';
import { AuthProvider } from './context/AuthContext';
import { LoginPage } from './pages/auth/LoginPage';
import { RegisterPage } from './pages/auth/RegisterPage';
import { RegisterCustomerPage, RegisterSellerPage } from './pages/auth/RegisterRolePages';
import { SellerCampaignsPage } from './pages/seller/SellerCampaignsPage';
import { SellerOverviewPage } from './pages/seller/SellerOverviewPage';
import { SellerProductsPage } from './pages/seller/SellerProductsPage';
import { CustomerReservationsPage } from './pages/storefront/CustomerReservationsPage';
import { FlashSaleDetailPage } from './pages/storefront/FlashSaleDetailPage';
import { FlashSalesPage } from './pages/storefront/FlashSalesPage';
import { ProductDetailPage } from './pages/storefront/ProductDetailPage';
import { ProductsPage } from './pages/storefront/ProductsPage';
import { StorefrontHomePage } from './pages/storefront/StorefrontHomePage';

export function App() {
  return (
    <AuthProvider>
      <Routes>
        {/* Auth Routes */}
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
        <Route path="/register/customer" element={<RegisterCustomerPage />} />
        <Route path="/register/seller" element={<RegisterSellerPage />} />

        {/* Public Storefront + Customer Routes */}
        <Route element={<StorefrontLayout />}>
          <Route path="/" element={<StorefrontHomePage />} />
          <Route path="/products" element={<ProductsPage />} />
          <Route path="/products/:id" element={<ProductDetailPage />} />
          <Route path="/flash-sales" element={<FlashSalesPage />} />
          <Route path="/flash-sales/:id" element={<FlashSaleDetailPage />} />

          <Route element={<ProtectedRoute allowedRoles={['CUSTOMER']} />}>
            <Route path="/reservations" element={<CustomerReservationsPage />} />
          </Route>
        </Route>

        {/* Seller Dashboard Routes */}
        <Route element={<ProtectedRoute allowedRoles={['SELLER']} />}>
          <Route path="/seller" element={<SellerLayout />}>
            <Route index element={<SellerOverviewPage />} />
            <Route path="products" element={<SellerProductsPage />} />
            <Route path="campaigns" element={<SellerCampaignsPage />} />
          </Route>
        </Route>

        {/* Fallback */}
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </AuthProvider>
  );
}

export default App;
