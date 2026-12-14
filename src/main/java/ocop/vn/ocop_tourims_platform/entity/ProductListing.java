package ocop.vn.ocop_tourims_platform.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.Generated;

@Getter
@Entity
@BatchSize(size = 100)
@Table(name = "product_listings", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"product_ref_id", "poi_ref_id"})
}, check = {
    @CheckConstraint(constraint = "price_vnd > 0"),
    @CheckConstraint(constraint = "stock_quantity >= 0")
})
public class ProductListing extends BaseEntity {

    @Generated
    @ColumnDefault("'PLS-' || nextval('product_listings_product_listing_id_seq')::text")
    @Column(name = "product_listing_id", nullable = false, unique = true,
            insertable = false, updatable = false)
    private String productListingId;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_ref_id", nullable = false)
    private Product product;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "poi_ref_id", nullable = false)
    private Poi poi;

    /** Lowest price ("Giá thấp nhất"); orders and carts use this price. */
    @Setter
    @Column(name = "price_vnd", nullable = false)
    private long priceVnd;

    /** Highest price ("Giá cao nhất"); null when the listing has a single price. */
    @Column(name = "price_max_vnd")
    private Long priceMaxVnd;

    /** "Tình trạng kho"; null when not stated. */
    @Setter
    @Enumerated(EnumType.STRING)
    @Column(name = "stock_status")
    private StockStatus stockStatus;

    public enum StockStatus {
        IN_STOCK,
        LIMITED,
        OUT_OF_STOCK
    }

    public void setPriceMaxVnd(Long priceMaxVnd) {
        if (priceMaxVnd != null && priceMaxVnd < priceVnd)
            throw new IllegalArgumentException("Giá cao nhất không được thấp hơn giá thấp nhất");
        this.priceMaxVnd = priceMaxVnd;
    }

    /** Units in stock; null when unknown (the dataset only gives stockStatus). */
    @Setter
    @Column(name = "stock_quantity")
    private Integer stockQuantity;

    @Setter
    @Column(name = "is_active", nullable = false)
    @ColumnDefault("true")
    private boolean active = true;
}
