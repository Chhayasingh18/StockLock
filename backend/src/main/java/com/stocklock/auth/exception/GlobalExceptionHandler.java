package com.stocklock.auth.exception;

import com.stocklock.auth.dto.ApiErrorResponse;
import com.stocklock.flashsale.exception.CampaignNotFoundException;
import com.stocklock.flashsale.exception.ConflictingIdempotencyKeyException;
import com.stocklock.flashsale.exception.CustomerNotEligibleException;
import com.stocklock.flashsale.exception.CustomerPurchaseLimitExceededException;
import com.stocklock.flashsale.exception.DuplicateCampaignException;
import com.stocklock.flashsale.exception.IllegalCampaignAllocationException;
import com.stocklock.flashsale.exception.InsufficientCampaignStockException;
import com.stocklock.flashsale.exception.InvalidCampaignStateException;
import com.stocklock.flashsale.exception.InvalidCampaignTimeWindowException;
import com.stocklock.flashsale.exception.InvalidReservationQuantityException;
import com.stocklock.flashsale.exception.InvalidReservationStateException;
import com.stocklock.flashsale.exception.ReservationExpiredException;
import com.stocklock.flashsale.exception.ReservationNotFoundException;
import com.stocklock.inventory.exception.IllegalInventoryAdjustmentException;
import com.stocklock.inventory.exception.InsufficientInventoryException;
import com.stocklock.inventory.exception.InventoryAlreadyExistsException;
import com.stocklock.inventory.exception.InventoryNotFoundException;
import com.stocklock.product.exception.DuplicateSkuException;
import com.stocklock.product.exception.ImageStorageException;
import com.stocklock.product.exception.InvalidProductImageException;
import com.stocklock.product.exception.ProductNotFoundException;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final String GENERIC_AUTH_ERROR = "Invalid email or password";

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidationException(MethodArgumentNotValidException ex) {
        List<String> details = ex.getBindingResult().getFieldErrors().stream()
                .map(DefaultMessageSourceResolvable::getDefaultMessage)
                .toList();

        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                "Validation failed",
                details
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler(ProductNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleProductNotFound(ProductNotFoundException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.NOT_FOUND.value(),
                HttpStatus.NOT_FOUND.getReasonPhrase(),
                ex.getMessage()
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
    }

    @ExceptionHandler(InventoryNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleInventoryNotFound(InventoryNotFoundException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.NOT_FOUND.value(),
                HttpStatus.NOT_FOUND.getReasonPhrase(),
                ex.getMessage()
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
    }

    @ExceptionHandler(DuplicateSkuException.class)
    public ResponseEntity<ApiErrorResponse> handleDuplicateSku(DuplicateSkuException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.CONFLICT.value(),
                HttpStatus.CONFLICT.getReasonPhrase(),
                ex.getMessage()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    @ExceptionHandler({
            InventoryAlreadyExistsException.class,
            InsufficientInventoryException.class,
            IllegalInventoryAdjustmentException.class
    })
    public ResponseEntity<ApiErrorResponse> handleInventoryConflict(RuntimeException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.CONFLICT.value(),
                HttpStatus.CONFLICT.getReasonPhrase(),
                ex.getMessage()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> handleIllegalArgument(IllegalArgumentException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                ex.getMessage()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler(EmailAlreadyExistsException.class)
    public ResponseEntity<ApiErrorResponse> handleEmailAlreadyExists(EmailAlreadyExistsException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.CONFLICT.value(),
                HttpStatus.CONFLICT.getReasonPhrase(),
                ex.getMessage()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    @ExceptionHandler(CampaignNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleCampaignNotFound(CampaignNotFoundException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.NOT_FOUND.value(), HttpStatus.NOT_FOUND.getReasonPhrase(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
    }

    @ExceptionHandler({InvalidCampaignStateException.class, InvalidCampaignTimeWindowException.class, IllegalCampaignAllocationException.class})
    public ResponseEntity<ApiErrorResponse> handleInvalidCampaignOperation(RuntimeException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.CONFLICT.value(), HttpStatus.CONFLICT.getReasonPhrase(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    @ExceptionHandler(DuplicateCampaignException.class)
    public ResponseEntity<ApiErrorResponse> handleDuplicateCampaign(DuplicateCampaignException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.CONFLICT.value(), HttpStatus.CONFLICT.getReasonPhrase(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    @ExceptionHandler(ReservationNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleReservationNotFound(ReservationNotFoundException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.NOT_FOUND.value(), HttpStatus.NOT_FOUND.getReasonPhrase(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
    }

    @ExceptionHandler(CustomerNotEligibleException.class)
    public ResponseEntity<ApiErrorResponse> handleCustomerNotEligible(CustomerNotEligibleException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.FORBIDDEN.value(), HttpStatus.FORBIDDEN.getReasonPhrase(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(error);
    }

    @ExceptionHandler(InvalidReservationQuantityException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidReservationQuantity(InvalidReservationQuantityException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(), HttpStatus.BAD_REQUEST.getReasonPhrase(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler({
            InsufficientCampaignStockException.class,
            CustomerPurchaseLimitExceededException.class,
            ConflictingIdempotencyKeyException.class,
            InvalidReservationStateException.class,
            ReservationExpiredException.class
    })
    public ResponseEntity<ApiErrorResponse> handleReservationConflict(RuntimeException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.CONFLICT.value(), HttpStatus.CONFLICT.getReasonPhrase(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        String message = "Database constraint violation occurred";
        String exMsg = ex.getMessage() != null ? ex.getMessage() : "";
        if (exMsg.contains("uk_products_seller_sku")) {
            message = "A product with this SKU already exists for this seller";
        } else if (exMsg.contains("app_users_email") || exMsg.contains("uq_app_users_email_lower")) {
            message = "An account with this email address already exists";
        } else if (exMsg.contains("inventory_pkey")) {
            message = "Inventory has already been initialized for this product";
        } else if (exMsg.contains("chk_inventory_reserved_lte_on_hand")) {
            message = "Cannot reduce on-hand quantity below reserved quantity";
        } else if (exMsg.contains("uk_flash_sale_campaigns_seller_idempotency")) {
            message = "A campaign with this idempotency key already exists for this seller";
        } else if (exMsg.contains("uk_flash_sale_reservations_customer_idempotency")) {
            message = "A reservation with this idempotency key already exists for this customer";
        }
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.CONFLICT.value(),
                HttpStatus.CONFLICT.getReasonPhrase(),
                message
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    @ExceptionHandler({
            InvalidCredentialsException.class,
            BadCredentialsException.class,
            UsernameNotFoundException.class,
            DisabledException.class
    })
    public ResponseEntity<ApiErrorResponse> handleAuthenticationException(Exception ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.UNAUTHORIZED.value(),
                HttpStatus.UNAUTHORIZED.getReasonPhrase(),
                GENERIC_AUTH_ERROR
        );
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccessDenied(AccessDeniedException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.FORBIDDEN.value(),
                HttpStatus.FORBIDDEN.getReasonPhrase(),
                "Access is denied"
        );
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(error);
    }

    @ExceptionHandler(InvalidProductImageException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidProductImage(InvalidProductImageException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                ex.getMessage()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiErrorResponse> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.getReasonPhrase(),
                "Image file size must not exceed 2 MB"
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler(ImageStorageException.class)
    public ResponseEntity<ApiErrorResponse> handleImageStorageException(ImageStorageException ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.SERVICE_UNAVAILABLE.value(),
                HttpStatus.SERVICE_UNAVAILABLE.getReasonPhrase(),
                ex.getMessage()
        );
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(error);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleGenericException(Exception ex) {
        ApiErrorResponse error = ApiErrorResponse.of(
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                HttpStatus.INTERNAL_SERVER_ERROR.getReasonPhrase(),
                "An unexpected internal error occurred"
        );
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
    }
}
