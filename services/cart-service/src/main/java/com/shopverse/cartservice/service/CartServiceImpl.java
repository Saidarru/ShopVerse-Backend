package com.shopverse.cartservice.service;

import com.shopverse.cartservice.client.OrderClient;
import com.shopverse.cartservice.client.ProductClient;
import com.shopverse.cartservice.client.dto.BatchProductItemDto;
import com.shopverse.cartservice.client.dto.BatchProductResponseDto;
import com.shopverse.cartservice.client.dto.CreateOrderDto;
import com.shopverse.cartservice.client.dto.ExpectedOrderItemDto;
import com.shopverse.cartservice.client.dto.OrderItemDto;
import com.shopverse.cartservice.client.dto.OrderResponseDto;
import com.shopverse.cartservice.client.dto.ProductDto;
import com.shopverse.cartservice.dto.AddToCartRequest;
import com.shopverse.cartservice.dto.CartItemResponse;
import com.shopverse.cartservice.dto.CartResponse;
import com.shopverse.cartservice.dto.CheckoutRequest;
import com.shopverse.cartservice.dto.UpdateCartItemRequest;
import com.shopverse.cartservice.entity.Cart;
import com.shopverse.cartservice.entity.CartItem;
import com.shopverse.cartservice.entity.CartStatus;
import com.shopverse.cartservice.exception.CartItemNotFoundException;
import com.shopverse.cartservice.exception.CartNotFoundException;
import com.shopverse.cartservice.exception.CartUnavailableItemsException;
import com.shopverse.cartservice.exception.EmptyCartException;
import com.shopverse.cartservice.exception.InsufficientStockException;
import com.shopverse.cartservice.exception.ProductInactiveException;
import com.shopverse.cartservice.repository.CartRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class CartServiceImpl implements CartService {

    private static final Logger log = LoggerFactory.getLogger(CartServiceImpl.class);

    private final CartRepository cartRepository;
    private final ProductClient productClient;
    private final OrderClient orderClient;
    private final CartPersistenceService cartPersistenceService;

    @Autowired
    public CartServiceImpl(
            CartRepository cartRepository,
            ProductClient productClient,
            OrderClient orderClient,
            CartPersistenceService cartPersistenceService) {
        this.cartRepository = cartRepository;
        this.productClient = productClient;
        this.orderClient = orderClient;
        this.cartPersistenceService = cartPersistenceService;
    }

    public CartServiceImpl(
            CartRepository cartRepository,
            ProductClient productClient,
            OrderClient orderClient) {
        this(cartRepository, productClient, orderClient, new CartPersistenceService(cartRepository));
    }

    @Override
    @Transactional(readOnly = true)
    public CartResponse getCart(Long userId) {
        Optional<Cart> cartOpt = cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE);
        if (cartOpt.isEmpty()) {
            return new CartResponse(
                    null,
                    userId,
                    CartStatus.ACTIVE,
                    Collections.emptyList(),
                    BigDecimal.ZERO,
                    0,
                    null,
                    null
            );
        }

        return buildCartResponse(cartOpt.get());
    }

    @Override
    @Transactional
    public CartResponse addItemToCart(Long userId, AddToCartRequest request) {
        log.info("Adding item to cart: userId={}, productId={}, quantity={}",
                userId, request.productId(), request.quantity());

        // 1. Validate product existence and active status in Product Service
        ProductDto product = productClient.getProductById(request.productId());
        if (!product.isActive()) {
            log.warn("Attempt to add inactive product {} to cart for user {}", request.productId(), userId);
            throw new ProductInactiveException(request.productId());
        }

        // Validate early stock availability
        int availableStock = product.stockQuantity() != null ? product.stockQuantity() : 0;
        if (availableStock <= 0) {
            log.warn("Attempt to add out-of-stock product {} to cart for user {}: available={}",
                    request.productId(), userId, availableStock);
            throw new InsufficientStockException(request.productId(), request.quantity(), availableStock);
        }

        // Check existing cart item quantity to validate total requested quantity
        Optional<Cart> cartOpt = cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE);
        int currentCartQuantity = 0;
        if (cartOpt.isPresent()) {
            Optional<CartItem> existingItemOpt = cartOpt.get().findItemByProductId(request.productId());
            if (existingItemOpt.isPresent()) {
                currentCartQuantity = existingItemOpt.get().getQuantity();
            }
        }
        int targetQuantity = currentCartQuantity + request.quantity();
        if (targetQuantity > availableStock) {
            log.warn("Requested quantity {} (current cart {} + add {}) exceeds available stock {} for product {}",
                    targetQuantity, currentCartQuantity, request.quantity(), availableStock, request.productId());
            throw new InsufficientStockException(request.productId(), targetQuantity, availableStock);
        }

        // 2. Find or create active cart for user
        Cart cart = cartOpt.orElseGet(() -> {
            log.info("Creating new active cart for user {}", userId);
            return cartRepository.save(Cart.create(userId));
        });

        // 3. Upsert item (update quantity if already exists, else create row)
        Optional<CartItem> existingItemOpt = cart.findItemByProductId(request.productId());
        if (existingItemOpt.isPresent()) {
            CartItem existingItem = existingItemOpt.get();
            log.info("Product {} already in cart. Updating quantity from {} to {}",
                    request.productId(), existingItem.getQuantity(), targetQuantity);
            existingItem.setQuantity(targetQuantity);
        } else {
            CartItem newItem = CartItem.create(cart, request.productId(), request.quantity());
            cart.addItem(newItem);
        }

        Cart savedCart = cartRepository.save(cart);
        return buildCartResponse(savedCart);
    }

    @Override
    @Transactional
    public CartResponse updateItemQuantity(Long userId, Long productId, UpdateCartItemRequest request) {
        log.info("Updating cart item quantity: userId={}, productId={}, newQuantity={}",
                userId, productId, request.quantity());

        // 1. Validate product existence and active status in Product Service
        ProductDto product = productClient.getProductById(productId);
        if (!product.isActive()) {
            throw new ProductInactiveException(productId);
        }

        int availableStock = product.stockQuantity() != null ? product.stockQuantity() : 0;
        if (availableStock <= 0 || request.quantity() > availableStock) {
            log.warn("Requested quantity {} exceeds available stock {} for product {}",
                    request.quantity(), availableStock, productId);
            throw new InsufficientStockException(productId, request.quantity(), availableStock);
        }

        // 2. Find active cart
        Cart cart = cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)
                .orElseThrow(() -> new CartNotFoundException("Active cart not found for user ID: " + userId));

        // 3. Find and update item
        CartItem item = cart.findItemByProductId(productId)
                .orElseThrow(() -> new CartItemNotFoundException(productId));

        item.setQuantity(request.quantity());
        Cart savedCart = cartRepository.save(cart);
        return buildCartResponse(savedCart);
    }

    @Override
    @Transactional
    public CartResponse removeItemFromCart(Long userId, Long productId) {
        log.info("Removing item from cart: userId={}, productId={}", userId, productId);

        Cart cart = cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)
                .orElseThrow(() -> new CartNotFoundException("Active cart not found for user ID: " + userId));

        CartItem item = cart.findItemByProductId(productId)
                .orElseThrow(() -> new CartItemNotFoundException(productId));

        cart.removeItem(item);
        Cart savedCart = cartRepository.save(cart);
        return buildCartResponse(savedCart);
    }

    @Override
    @Transactional
    public CartResponse clearCart(Long userId) {
        log.info("Clearing active cart for user: {}", userId);

        Optional<Cart> cartOpt = cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE);
        if (cartOpt.isPresent()) {
            Cart cart = cartOpt.get();
            cart.clearItems();
            cartRepository.save(cart);
        }

        return new CartResponse(
                null,
                userId,
                CartStatus.ACTIVE,
                Collections.emptyList(),
                BigDecimal.ZERO,
                0,
                null,
                null
        );
    }

    @Override
    public OrderResponseDto checkout(Long userId, CheckoutRequest request, String idempotencyKey, String jwtToken) {
        log.info("Initiating checkout for user {}: idempotencyKey={}", userId, idempotencyKey);

        // 1. Load active cart
        Cart cart = cartRepository.findByUserIdAndStatus(userId, CartStatus.ACTIVE)
                .orElseThrow(() -> new EmptyCartException("Cannot checkout: Active cart does not exist for user " + userId));

        // 2. Reject empty cart
        if (cart.getItems() == null || cart.getItems().isEmpty()) {
            log.warn("Checkout rejected for user {}: Cart is empty", userId);
            throw new EmptyCartException("Cannot checkout an empty shopping cart. Please add items before checking out.");
        }

        // 3. Batch validate product availability before checkout
        List<Long> productIds = cart.getItems().stream()
                .map(CartItem::getProductId)
                .distinct()
                .toList();

        BatchProductResponseDto batchResponse = productClient.getProductsBatch(productIds);
        Map<Long, BatchProductItemDto> productMap = (batchResponse != null && batchResponse.products() != null)
                ? batchResponse.products().stream().collect(Collectors.toMap(BatchProductItemDto::id, p -> p, (a, b) -> a))
                : Collections.emptyMap();

        List<Long> unavailableIds = new ArrayList<>();
        for (CartItem item : cart.getItems()) {
            BatchProductItemDto prod = productMap.get(item.getProductId());
            if (prod == null || !prod.isAvailable()) {
                unavailableIds.add(item.getProductId());
            }
        }

        if (!unavailableIds.isEmpty()) {
            log.warn("Checkout rejected for user {}: Cart contains unavailable or inactive items: {}", userId, unavailableIds);
            throw new CartUnavailableItemsException(unavailableIds);
        }

        // 4. Build order items payload and forward expected pricing snapshot
        List<OrderItemDto> orderItems = cart.getItems().stream()
                .map(item -> new OrderItemDto(item.getProductId(), item.getQuantity()))
                .toList();

        String shippingAddress = (request.shippingAddress() != null && !request.shippingAddress().isBlank())
                ? request.shippingAddress().trim()
                : null;
        String billingAddress = (request.billingAddress() != null && !request.billingAddress().isBlank())
                ? request.billingAddress().trim()
                : null;
        if (billingAddress == null && request.billingAddressId() == null && request.shippingAddressId() == null) {
            billingAddress = shippingAddress;
        }

        List<ExpectedOrderItemDto> expectedOrderItems = request.expectedItems() != null
                ? request.expectedItems().stream()
                        .map(i -> new ExpectedOrderItemDto(i.productId(), i.quantity(), i.expectedUnitPrice()))
                        .toList()
                : null;

        CreateOrderDto createOrderDto = new CreateOrderDto(
                orderItems,
                shippingAddress,
                billingAddress,
                request.expectedTotalAmount(),
                request.expectedCurrency(),
                expectedOrderItems,
                request.shippingAddressId(),
                request.billingAddressId()
        );

        String effectiveIdempotencyKey = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? idempotencyKey.trim()
                : UUID.randomUUID().toString();

        // 5. Forward order creation to Order Service (HTTP call executes outside local database transaction)
        OrderResponseDto orderResponse = orderClient.createOrder(createOrderDto, effectiveIdempotencyKey, jwtToken);

        // 6. If successful, mark active cart as CHECKED_OUT in local transaction via Spring-managed persistence service
        cartPersistenceService.markCartCheckedOut(cart.getId());

        log.info("Checkout completed successfully for user {}: orderNumber={}, cartId={}",
                userId, orderResponse.orderNumber(), cart.getId());

        return orderResponse;
    }

    /**
     * Delegates cart checkout transition to the Spring-managed CartPersistenceService
     * to guarantee that transactional boundaries are properly established via Spring AOP proxy.
     */
    public void markCartCheckedOut(Long cartId) {
        cartPersistenceService.markCartCheckedOut(cartId);
    }

    private CartResponse buildCartResponse(Cart cart) {
        if (cart.getItems() == null || cart.getItems().isEmpty()) {
            return new CartResponse(
                    cart.getId(),
                    cart.getUserId(),
                    cart.getStatus(),
                    Collections.emptyList(),
                    BigDecimal.ZERO,
                    0,
                    cart.getCreatedAt(),
                    cart.getUpdatedAt()
            );
        }

        // 1. Collect distinct product IDs for a single batch lookup
        List<Long> productIds = cart.getItems().stream()
                .map(CartItem::getProductId)
                .distinct()
                .toList();

        // 2. Execute single batch HTTP lookup to Product Service
        BatchProductResponseDto batchResponse = productClient.getProductsBatch(productIds);
        Map<Long, BatchProductItemDto> productMap = (batchResponse != null && batchResponse.products() != null)
                ? batchResponse.products().stream().collect(Collectors.toMap(BatchProductItemDto::id, p -> p, (a, b) -> a))
                : Collections.emptyMap();

        List<CartItemResponse> itemResponses = new ArrayList<>(cart.getItems().size());
        BigDecimal subtotal = BigDecimal.ZERO;
        int totalItems = 0;

        for (CartItem item : cart.getItems()) {
            BatchProductItemDto product = productMap.get(item.getProductId());

            if (product != null && product.isAvailable()) {
                BigDecimal unitPrice = product.price();
                BigDecimal lineTotal = unitPrice != null
                        ? unitPrice.multiply(BigDecimal.valueOf(item.getQuantity()))
                        : BigDecimal.ZERO;

                subtotal = subtotal.add(lineTotal);
                totalItems += item.getQuantity();

                itemResponses.add(new CartItemResponse(
                        item.getId(),
                        item.getProductId(),
                        product.name(),
                        product.sku(),
                        unitPrice,
                        item.getQuantity(),
                        lineTotal,
                        product.stockQuantity(),
                        product.status(),
                        true,
                        null
                ));
            } else if (product != null && product.isInactive()) {
                // Inactive product remains visible in cart with details, marked UNAVAILABLE, and excluded from monetary totals.
                // unitPrice and lineTotal are set to null (never 0.00) to avoid falsely implying the product is free.
                String reason = product.reason() != null && !product.reason().isBlank()
                        ? product.reason()
                        : "Product is currently inactive and unavailable for purchase";

                itemResponses.add(new CartItemResponse(
                        item.getId(),
                        item.getProductId(),
                        product.name(),
                        product.sku(),
                        null,
                        item.getQuantity(),
                        null,
                        product.stockQuantity() != null ? product.stockQuantity() : 0,
                        product.status() != null ? product.status() : "INACTIVE",
                        false,
                        reason
                ));
            } else {
                // Product was deleted or not found in catalogue; remains visible by ID, marked UNAVAILABLE, excluded from totals.
                // unitPrice and lineTotal are set to null (never 0.00) to avoid falsely implying the product is free.
                String reason = (product != null && product.reason() != null && !product.reason().isBlank())
                        ? product.reason()
                        : "Product with ID " + item.getProductId() + " does not exist in catalogue";

                itemResponses.add(new CartItemResponse(
                        item.getId(),
                        item.getProductId(),
                        null,
                        null,
                        null,
                        item.getQuantity(),
                        null,
                        0,
                        "NOT_FOUND",
                        false,
                        reason
                ));
            }
        }

        return new CartResponse(
                cart.getId(),
                cart.getUserId(),
                cart.getStatus(),
                itemResponses,
                subtotal,
                totalItems,
                cart.getCreatedAt(),
                cart.getUpdatedAt()
        );
    }
}
