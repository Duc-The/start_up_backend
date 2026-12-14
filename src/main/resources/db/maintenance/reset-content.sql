-- Removes ALL business data (content, media records, reviews, orders, imports, audits) and keeps
-- only accounts: users, roles, user_roles, user_identities.
-- Never run automatically. Run by hand against the intended database, e.g.:
--   docker exec -i ocop_tourims_platform-postgres-1 psql -U ocop -d ocop_tourism -v ON_ERROR_STOP=1 \
--     < src/main/resources/db/maintenance/reset-content.sql
-- Afterwards clear caches: docker exec ocop_tourims_platform-redis-1 redis-cli FLUSHDB
-- Cloudinary files are not deleted by this script.
BEGIN;

TRUNCATE TABLE
    activities,
    amenities,
    areas,
    business_members,
    businesses,
    certifications,
    import_batches,
    management_audits,
    media_assets,
    media_links,
    notifications,
    order_items,
    orders,
    payments,
    poi_activities,
    poi_amenities,
    poi_categories,
    poi_category_links,
    poi_geometries,
    poi_media,
    poi_review_media,
    poi_reviews,
    pois,
    product_images,
    product_listings,
    product_review_media,
    product_reviews,
    product_types,
    products,
    stories,
    tour_route_segments,
    tour_stops,
    tourism_events,
    tours,
    user_favorite_pois
CASCADE;

COMMIT;
