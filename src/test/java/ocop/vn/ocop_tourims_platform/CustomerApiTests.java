package ocop.vn.ocop_tourims_platform;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.persistence.*;
import java.net.URI;
import java.net.http.*;
import java.time.LocalDate;
import java.util.*;
import ocop.vn.ocop_tourims_platform.entity.*;
import ocop.vn.ocop_tourims_platform.repository.RoleRepository;
import ocop.vn.ocop_tourims_platform.service.JWTService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.*;

/** Favorite products, ordering the cart (cash on delivery) and experience registration. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CustomerApiTests {
  @Value("${local.server.port}")
  int port;

  @Autowired TransactionTemplate tx;
  @PersistenceContext EntityManager em;
  @Autowired JWTService jwt;
  @Autowired ObjectMapper json;
  @Autowired RoleRepository roles;

  String suffix, customer, admin;
  UUID customerId, adminId, areaId, typeId, poiId, productId, listingId;

  @BeforeEach
  void setup() {
    suffix = UUID.randomUUID().toString().replace("-", "");
    tx.executeWithoutResult(
        s -> {
          customerId = user("khach", "CUSTOMER").getId();
          adminId = user("admin", "ADMIN").getId();
          Area area = new Area();
          area.setName("Khu vực thử");
          area.setCode("C" + suffix.toUpperCase());
          em.persist(area);
          areaId = area.getId();
          ProductType type = new ProductType();
          type.setName("Nhóm thử");
          type.setSlug("customer-" + suffix);
          type.setIconUrl("/icon");
          em.persist(type);
          typeId = type.getId();
          Poi poi = new Poi();
          poi.setName("Cơ sở thử " + suffix);
          poi.setAddress("Đà Nẵng");
          poi.setArea(area);
          poi.setCoordinates(16, 108);
          poi.setCreatedBy(adminId);
          em.persist(poi);
          poiId = poi.getId();
          Product product = new Product();
          product.setName("Bánh thử " + suffix);
          product.setDescription("Mô tả");
          product.setProductType(type);
          product.setManufacturerPoi(poi);
          product.setCreatedBy(adminId);
          em.persist(product);
          productId = product.getId();
          ProductListing listing = new ProductListing();
          listing.setProduct(product);
          listing.setPoi(poi);
          listing.setPriceVnd(50000);
          listing.setStockQuantity(3);
          listing.setCreatedBy(adminId);
          em.persist(listing);
          listingId = listing.getId();
        });
    customer = jwt.createSession(customerId, List.of("CUSTOMER")).accessToken();
    admin = jwt.createSession(adminId, List.of("ADMIN")).accessToken();
  }

  private User user(String name, String role) {
    User u = new User();
    u.setEmail(name + suffix + "@test.local");
    u.setDisplayName(name);
    u.addRole(roles.findByCode(role).orElseThrow(), null);
    em.persist(u);
    return u;
  }

  @AfterEach
  void clean() {
    jwt.logout(customer);
    jwt.logout(admin);
    tx.executeWithoutResult(
        s -> {
          var ids = List.of(customerId, adminId);
          for (String sql :
              List.of(
                  "delete from experience_registrations where poi_ref_id=:poi",
                  "delete from order_items where order_ref_id in (select id from orders where"
                      + " user_ref_id=:customer)",
                  "delete from orders where user_ref_id=:customer",
                  "delete from user_favorite_products where user_ref_id=:customer"))
            bind(em.createNativeQuery(sql), sql).executeUpdate();
          em.createNativeQuery("delete from product_listings where id=:id")
              .setParameter("id", listingId)
              .executeUpdate();
          em.createNativeQuery("delete from products where id=:id")
              .setParameter("id", productId)
              .executeUpdate();
          em.flush();
          em.remove(em.find(Poi.class, poiId));
          em.flush();
          em.remove(em.find(ProductType.class, typeId));
          em.remove(em.find(Area.class, areaId));
          em.createNativeQuery("delete from management_audits where created_by in (:ids)")
              .setParameter("ids", ids)
              .executeUpdate();
          em.createNativeQuery("delete from user_roles where user_ref_id in (:ids)")
              .setParameter("ids", ids)
              .executeUpdate();
          em.createNativeQuery("delete from users where id in (:ids)")
              .setParameter("ids", ids)
              .executeUpdate();
        });
  }

  private Query bind(Query q, String sql) {
    if (sql.contains(":poi")) q.setParameter("poi", poiId);
    if (sql.contains(":customer")) q.setParameter("customer", customerId);
    return q;
  }

  @Test
  void savesAndRemovesFavoriteProducts() throws Exception {
    String path = "/me/favorite-products/" + productId;
    send("PUT", path, null, "", 401);
    send("PUT", path, customer, "", 200);
    send("PUT", path, customer, "", 200); // saving twice keeps one
    var list = send("GET", "/me/favorite-products", customer, null, 200).path("data");
    assertEquals(1, list.path("total").asInt());
    assertEquals(productId.toString(), list.path("items").get(0).path("id").asText());
    assertTrue(
        send("GET", "/me/favorite-products/ids", customer, null, 200)
            .path("data")
            .toString()
            .contains(productId.toString()));
    send("PUT", "/me/favorite-products/" + UUID.randomUUID(), customer, "", 404);
    send("DELETE", path, customer, null, 200);
    assertEquals(
        0, send("GET", "/me/favorite-products", customer, null, 200).path("data").path("total").asInt());
  }

  @Test
  void ordersTheCartWithServerPricesAndStock() throws Exception {
    String order =
        "{\"recipientName\":\"Khách thử\",\"recipientPhone\":\"0905123456\","
            + "\"deliveryAddress\":\"12 Bạch Đằng, Đà Nẵng\",\"items\":["
            + "{\"listingId\":\""
            + listingId
            + "\",\"quantity\":1},{\"listingId\":\""
            + listingId
            + "\",\"quantity\":1}]}";
    send("POST", "/me/orders", null, order, 401);
    send("POST", "/me/orders", customer, order.replace("0905123456", "123"), 400);
    var placed = send("POST", "/me/orders", customer, order, 201).path("data");
    // Two lines of the same listing become one line of 2; price from the server.
    assertEquals(1, placed.path("items").size());
    assertEquals(2, placed.path("items").get(0).path("quantity").asInt());
    assertEquals(100000, placed.path("totalVnd").asLong());
    assertEquals("PENDING_PAYMENT", placed.path("status").asText());
    assertTrue(placed.path("cashOnDelivery").asBoolean());
    assertTrue(placed.path("code").asText().startsWith("ORD-"), placed.toString());
    // Only 1 left in stock now.
    var tooMany = send("POST", "/me/orders", customer, order, 400);
    assertTrue(tooMany.toString().contains("chỉ còn 1"), tooMany.toString());
    assertEquals(
        1, send("GET", "/me/orders", customer, null, 200).path("data").path("total").asInt());
    // Cash on delivery: the shop can ship before payment.
    String itemId =
        send("GET", "/management/orders/" + placed.path("id").asText(), admin, null, 200)
            .path("data")
            .path("items")
            .get(0)
            .path("id")
            .asText();
    send(
        "PATCH",
        "/management/orders/" + placed.path("id").asText() + "/items/" + itemId + "/fulfillment",
        admin,
        "{\"status\":\"SHIPPED\"}",
        200);
  }

  @Test
  void registersForAnExperienceWithOrWithoutAccount() throws Exception {
    String path = "/pois/" + poiId + "/experience-registrations";
    String form =
        "{\"fullName\":\"Nguyễn Văn A\",\"phone\":\"0905123456\",\"visitDate\":\""
            + LocalDate.now().plusDays(3)
            + "\",\"timeSlot\":\"09:30\",\"participants\":4,\"audience\":\"FAMILY\","
            + "\"note\":\"Có trẻ nhỏ\"}";
    var guest = send("POST", path, null, form, 201).path("data");
    assertEquals("NEW", guest.path("status").asText());
    assertEquals("FAMILY", guest.path("audience").asText());
    send("POST", path, customer, form, 201);
    // The signed-in visitor sees their own registration; the guest one is not theirs.
    var mine = send("GET", "/me/experience-registrations", customer, null, 200).path("data");
    assertEquals(1, mine.path("total").asInt());
    send("GET", "/me/experience-registrations", null, null, 401);
    send("POST", path, null, form.replace("\"participants\":4", "\"participants\":0"), 400);
    send("POST", path, null, form.replace("\"fullName\":\"Nguyễn Văn A\"", "\"fullName\":\"\""), 400);
    send(
        "POST",
        path,
        null,
        form.replace(LocalDate.now().plusDays(3).toString(), LocalDate.now().minusDays(1).toString()),
        400);
    send("POST", "/pois/" + UUID.randomUUID() + "/experience-registrations", null, form, 404);

    var list = send("GET", "/management/experience-registrations?keyword=Nguyễn", admin, null, 200);
    assertTrue(list.path("data").path("total").asInt() >= 2);
    var confirmed =
        send(
            "PATCH",
            "/management/experience-registrations/" + guest.path("id").asText() + "/status",
            admin,
            "{\"status\":\"CONFIRMED\"}",
            200);
    assertEquals("CONFIRMED", confirmed.path("data").path("status").asText());
    send("GET", "/management/experience-registrations", customer, null, 403);
  }

  private JsonNode send(String method, String path, String access, String body, int expected)
      throws Exception {
    var request =
        HttpRequest.newBuilder(
                URI.create(
                    "http://localhost:"
                        + port
                        + "/api/v1"
                        + path.replace("Nguyễn", "Nguy%E1%BB%85n")))
            .header("Content-Type", "application/json")
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body));
    if (access != null) request.header("Authorization", "Bearer " + access);
    var response =
        HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    assertEquals(expected, response.statusCode(), method + " " + path + " -> " + response.body());
    return json.readTree(response.body());
  }
}
