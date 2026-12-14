-- Apply to an existing database after Hibernate has created the management tables.
-- New installations also use this script for the indexes below.
BEGIN;
ALTER TABLE certifications ALTER COLUMN expires_on DROP NOT NULL;
CREATE INDEX IF NOT EXISTS ix_pois_management ON pois(business_ref_id, publication_status, created_at DESC);
CREATE INDEX IF NOT EXISTS ix_products_management ON products(business_ref_id, publication_status, created_at DESC);
CREATE INDEX IF NOT EXISTS ix_certifications_management ON certifications(business_ref_id, publication_status, expires_on);
CREATE INDEX IF NOT EXISTS ix_tours_management ON tours(business_ref_id, publication_status, created_at DESC);
CREATE INDEX IF NOT EXISTS ix_stories_management ON stories(business_ref_id, publication_status, created_at DESC);
CREATE INDEX IF NOT EXISTS ix_events_management ON tourism_events(business_ref_id, publication_status, starts_at);
CREATE INDEX IF NOT EXISTS ix_members_user_business ON business_members(user_id, business_id);
CREATE INDEX IF NOT EXISTS ix_media_business_created ON media_assets(business_id, created_at DESC);
CREATE INDEX IF NOT EXISTS ix_media_links_asset ON media_links(asset_id);
CREATE INDEX IF NOT EXISTS ix_audits_target ON management_audits(target_type, target_id, created_at DESC);
CREATE INDEX IF NOT EXISTS ix_listing_poi_product ON product_listings(poi_ref_id, product_ref_id);

-- Public pages (tour page, trip plan, map, place card, reviews, cart, orders). Each index matches
-- the WHERE/ORDER BY of a query in DiscoveryContentRepository, HomeService, TripService,
-- CustomerService or PoiReviewService.
CREATE INDEX IF NOT EXISTS ix_tours_public ON tours(publication_status, status, created_at DESC);
CREATE INDEX IF NOT EXISTS ix_tour_stops_poi ON tour_stops(poi_ref_id);
CREATE INDEX IF NOT EXISTS ix_media_links_target ON media_links(target_id, sort_order);
CREATE INDEX IF NOT EXISTS ix_events_poi_time ON tourism_events(poi_id, starts_at, ends_at);
CREATE INDEX IF NOT EXISTS ix_stories_poi ON stories(poi_id);
CREATE INDEX IF NOT EXISTS ix_certifications_poi ON certifications(poi_ref_id);
CREATE INDEX IF NOT EXISTS ix_certifications_product ON certifications(product_ref_id);
CREATE INDEX IF NOT EXISTS ix_products_manufacturer ON products(manufacturer_poi_ref_id);
CREATE INDEX IF NOT EXISTS ix_poi_reviews_poi ON poi_reviews(poi_ref_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS ix_orders_buyer ON orders(user_ref_id, created_at DESC);
CREATE INDEX IF NOT EXISTS ix_order_items_order ON order_items(order_ref_id);
CREATE INDEX IF NOT EXISTS ix_order_items_listing ON order_items(product_listing_ref_id);
CREATE INDEX IF NOT EXISTS ix_favorite_products_product ON user_favorite_products(product_ref_id);
CREATE INDEX IF NOT EXISTS ix_experience_registrations_status ON experience_registrations(status, created_at DESC);

-- Dataset import (DATASET.xlsx). Hibernate adds the new columns; it never relaxes NOT NULL or
-- rewrites CHECK constraints on an existing table, so those changes live here. Every statement is
-- idempotent: this script runs on each startup. DO bodies are single-quoted because the script
-- runner splits statements on semicolons outside quotes.

-- Recurring events may have no dates; events and media may have no host POI / owning business.
ALTER TABLE tourism_events ALTER COLUMN starts_at DROP NOT NULL;
ALTER TABLE tourism_events ALTER COLUMN ends_at DROP NOT NULL;
ALTER TABLE tourism_events ALTER COLUMN poi_id DROP NOT NULL;
ALTER TABLE media_assets ALTER COLUMN business_id DROP NOT NULL;
ALTER TABLE product_listings ALTER COLUMN stock_quantity DROP NOT NULL;
ALTER TABLE product_listings ALTER COLUMN stock_quantity DROP DEFAULT;

-- Drop the Hibernate-generated checks replaced below, found by definition (their generated names
-- depend on annotation order). Named ck_* constraints are never touched by this block.
DO 'DECLARE r record;
BEGIN
  FOR r IN
    SELECT conrelid::regclass::text AS tbl, conname
    FROM pg_constraint
    WHERE contype = ''c''
      AND conname NOT LIKE ''ck\_%''
      AND ((conrelid = ''certifications''::regclass
            AND (pg_get_constraintdef(oid) LIKE ''%ocop_stars%''
                 OR pg_get_constraintdef(oid) LIKE ''%(certificate_type)::text = ANY%''))
        OR (conrelid = ''product_types''::regclass
            AND pg_get_constraintdef(oid) LIKE ''%icon_url%''))
  LOOP
    EXECUTE format(''ALTER TABLE %I DROP CONSTRAINT %I'', r.tbl, r.conname);
  END LOOP;
END';

ALTER TABLE certifications DROP CONSTRAINT IF EXISTS ck_certifications_type;
ALTER TABLE certifications ADD CONSTRAINT ck_certifications_type
  CHECK (certificate_type IN ('OCOP', 'ISO', 'AWARD', 'OTHER'));
ALTER TABLE certifications DROP CONSTRAINT IF EXISTS ck_certifications_type_stars;
ALTER TABLE certifications ADD CONSTRAINT ck_certifications_type_stars
  CHECK ((certificate_type = 'OCOP' AND product_ref_id IS NOT NULL AND ocop_stars BETWEEN 3 AND 5)
      OR (certificate_type <> 'OCOP' AND ocop_stars IS NULL));

ALTER TABLE product_types DROP CONSTRAINT IF EXISTS ck_product_types_sort_order;
ALTER TABLE product_types ADD CONSTRAINT ck_product_types_sort_order CHECK (sort_order >= 0);

ALTER TABLE product_listings DROP CONSTRAINT IF EXISTS ck_product_listings_price_range;
ALTER TABLE product_listings ADD CONSTRAINT ck_product_listings_price_range
  CHECK (price_max_vnd IS NULL OR price_max_vnd >= price_vnd);

ALTER TABLE pois DROP CONSTRAINT IF EXISTS ck_pois_price_range;
ALTER TABLE pois ADD CONSTRAINT ck_pois_price_range
  CHECK ((price_min_vnd IS NULL OR price_min_vnd >= 0)
     AND (price_max_vnd IS NULL OR price_max_vnd >= 0)
     AND (price_min_vnd IS NULL OR price_max_vnd IS NULL OR price_max_vnd >= price_min_vnd));
ALTER TABLE pois DROP CONSTRAINT IF EXISTS ck_pois_external_rating;
ALTER TABLE pois ADD CONSTRAINT ck_pois_external_rating
  CHECK ((external_rating IS NULL OR external_rating BETWEEN 1 AND 5)
     AND (external_rating_count IS NULL OR external_rating_count >= 0));

ALTER TABLE businesses DROP CONSTRAINT IF EXISTS ck_businesses_ocop_rank;
ALTER TABLE businesses ADD CONSTRAINT ck_businesses_ocop_rank
  CHECK (ocop_rank IS NULL OR ocop_rank BETWEEN 3 AND 5);

ALTER TABLE tourism_events DROP CONSTRAINT IF EXISTS ck_tourism_events_schedule;
ALTER TABLE tourism_events ADD CONSTRAINT ck_tourism_events_schedule
  CHECK ((starts_at IS NULL) = (ends_at IS NULL)
     AND (starts_at IS NOT NULL OR is_recurring)
     AND (starts_at IS NULL OR ends_at > starts_at)
     AND (ticket_price_vnd IS NULL OR ticket_price_vnd >= 0));
COMMIT;
