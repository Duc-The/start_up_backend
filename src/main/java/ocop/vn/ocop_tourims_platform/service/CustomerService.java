package ocop.vn.ocop_tourims_platform.service;

import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.common.*;
import ocop.vn.ocop_tourims_platform.dto.request.CustomerRequest.*;
import ocop.vn.ocop_tourims_platform.dto.response.CustomerResponse;
import ocop.vn.ocop_tourims_platform.dto.response.HomeResponse.PageData;
import ocop.vn.ocop_tourims_platform.entity.*;
import ocop.vn.ocop_tourims_platform.repository.*;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What a visitor does with products and places: save products with the heart button, order the
 * cart (cash on delivery), and register for an experience at a place.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CustomerService {
  private final UserRepository users;
  private final PoiRepository pois;
  private final DiscoveryProductRepository products;
  private final ProductListingRepository listings;
  private final FavoriteProductRepository favorites;
  private final CustomerOrderRepository orders;
  private final ExperienceRegistrationRepository registrations;
  private final jakarta.persistence.EntityManager em;

  // ---- Favorite products ----

  @Transactional(readOnly = true)
  public PageData<CustomerResponse.FavoriteProduct> favoriteProducts(UUID user, int page, int size) {
    var data =
        favorites.visible(
            user,
            PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id"))));
    return new PageData<>(
        data.getContent().stream()
            .map(
                f -> {
                  Product p = f.getProduct();
                  Poi maker = p.getManufacturerPoi();
                  return new CustomerResponse.FavoriteProduct(
                      p.getId(),
                      p.getName(),
                      image(p),
                      maker == null ? null : maker.getId(),
                      maker == null ? null : maker.getName(),
                      f.getCreatedAt());
                })
            .toList(),
        data.getTotalElements(),
        page,
        size);
  }

  @Transactional(readOnly = true)
  public List<UUID> favoriteProductIds(UUID user) {
    return favorites.productIds(user);
  }

  public void favoriteProduct(UUID userId, UUID productId) {
    Product product =
        products
            .findById(productId)
            .filter(CustomerService::visible)
            .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    if (favorites.existsByUserIdAndProductId(userId, productId)) return;
    var favorite = new UserFavoriteProduct(user(userId), product);
    favorite.setCreatedBy(userId);
    favorites.save(favorite);
  }

  public void unfavoriteProduct(UUID userId, UUID productId) {
    favorites.remove(userId, productId);
  }

  // ---- Orders ----

  /**
   * Turns the cart into one order paid in cash on delivery. Prices come from the listings now, not
   * from the browser; stock is checked and taken under a lock.
   */
  public CustomerResponse.Order placeOrder(UUID userId, OrderForm form) {
    User buyer = user(userId);
    // The same listing twice in the cart counts as one line.
    Map<UUID, Integer> quantities = new LinkedHashMap<>();
    for (var line : form.items()) quantities.merge(line.listingId(), line.quantity(), Integer::sum);
    var locked =
        listings.lockAll(quantities.keySet()).stream()
            .collect(Collectors.toMap(ProductListing::getId, l -> l));
    var order =
        new Order(
            buyer,
            form.recipientName().strip(),
            form.recipientPhone().strip(),
            form.deliveryAddress().strip(),
            0);
    order.payOnDelivery();
    for (var entry : quantities.entrySet()) {
      ProductListing listing = locked.get(entry.getKey());
      int quantity = entry.getValue();
      if (listing == null
          || !listing.isActive()
          || listing.getPriceVnd() <= 0
          || !visible(listing.getProduct())
          || !visible(listing.getPoi()))
        throw new IllegalArgumentException(
            "Một sản phẩm trong giỏ đã ngừng bán. Xóa sản phẩm đó khỏi giỏ rồi đặt lại.");
      String name = listing.getProduct().getName();
      if (listing.getStockStatus() == ProductListing.StockStatus.OUT_OF_STOCK
          || (listing.getStockQuantity() != null && listing.getStockQuantity() < quantity))
        throw new IllegalArgumentException(
            listing.getStockQuantity() != null && listing.getStockQuantity() > 0
                ? "\"" + name + "\" chỉ còn " + listing.getStockQuantity() + " sản phẩm."
                : "\"" + name + "\" đã hết hàng.");
      order.addItem(listing, quantity);
      if (listing.getStockQuantity() != null)
        listing.setStockQuantity(listing.getStockQuantity() - quantity);
    }
    order.setCreatedBy(userId);
    var saved = orders.saveAndFlush(order);
    em.refresh(saved); // reads the code the database generated (ORD-…)
    return view(saved);
  }

  @Transactional(readOnly = true)
  public PageData<CustomerResponse.Order> myOrders(UUID user, int page, int size) {
    var data =
        orders.findByBuyerId(
            user,
            PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id"))));
    return new PageData<>(
        data.getContent().stream().map(CustomerService::view).toList(),
        data.getTotalElements(),
        page,
        size);
  }

  // ---- Experience registration ----

  /** Anyone may register; a signed-in visitor is linked to the registration. */
  public CustomerResponse.Registration register(UUID poiId, UUID userId, ExperienceForm form) {
    Poi poi =
        pois.findById(poiId)
            .filter(CustomerService::visible)
            .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    User user = userId == null ? null : users.findById(userId).orElse(null);
    var registration =
        new ExperienceRegistration(
            poi,
            user,
            form.fullName(),
            form.phone(),
            form.visitDate(),
            form.timeSlot(),
            form.participants(),
            form.audience(),
            form.note());
    registration.setCreatedBy(userId);
    return registration(registrations.save(registration));
  }

  /** Registrations the signed-in visitor sent, newest first. */
  @Transactional(readOnly = true)
  public PageData<CustomerResponse.Registration> myRegistrations(UUID user, int page, int size) {
    var data =
        registrations.findByUserId(
            user,
            PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id"))));
    return new PageData<>(
        data.getContent().stream().map(CustomerService::registration).toList(),
        data.getTotalElements(),
        page,
        size);
  }

  public static CustomerResponse.Registration registration(ExperienceRegistration r) {
    return new CustomerResponse.Registration(
        r.getId(),
        r.getPoi().getId(),
        r.getPoi().getName(),
        r.getFullName(),
        r.getPhone(),
        r.getVisitDate(),
        r.getTimeSlot(),
        r.getParticipants(),
        r.getAudience().name(),
        r.getNote(),
        r.getStatus().name(),
        r.getCreatedAt());
  }

  // ---- helpers ----

  private User user(UUID id) {
    return users.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED));
  }

  private static boolean visible(Product p) {
    return p.isActive() && (p.getBusiness() == null || p.getBusiness().isActive());
  }

  private static boolean visible(Poi p) {
    return p.isActive()
        && p.getPublicationStatus() == PublicationStatus.PUBLISHED
        && (p.getBusiness() == null || p.getBusiness().isActive());
  }

  private static String image(Product p) {
    return p.getImages().stream().findFirst().map(ProductImage::getImageUrl).orElse(null);
  }

  private static CustomerResponse.Order view(Order o) {
    return new CustomerResponse.Order(
        o.getId(),
        o.getOrderId(),
        o.getStatus().name(),
        o.isCashOnDelivery(),
        o.getRecipientName(),
        o.getRecipientPhone(),
        o.getDeliveryAddress(),
        o.getSubtotalVnd(),
        o.getShippingFeeVnd(),
        o.getTotalVnd(),
        o.getCreatedAt(),
        o.getItems().stream()
            .map(
                i -> {
                  var listing = i.getProductListing();
                  return new CustomerResponse.OrderLine(
                      listing.getId(),
                      listing.getProduct().getId(),
                      i.getProductName(),
                      image(listing.getProduct()),
                      listing.getPoi().getName(),
                      i.getQuantity(),
                      i.getUnitPriceVnd(),
                      i.getLineTotalVnd());
                })
            .toList());
  }
}
