-- One database per microservice. Ownership is exclusive: no service reads another's database.
-- See docs/slicko/03-DATABASE-DESIGN/database-ownership.md.
-- This script runs only when the postgres volume is first initialised.

CREATE DATABASE auth_db;
CREATE DATABASE user_db;
CREATE DATABASE seller_db;
CREATE DATABASE catalog_db;
CREATE DATABASE inventory_db;
CREATE DATABASE cart_db;
CREATE DATABASE order_db;
CREATE DATABASE payment_db;
CREATE DATABASE commission_db;
CREATE DATABASE shipping_db;
CREATE DATABASE notification_db;

-- Trigram search indexes used by catalog (product and category name search).
\connect catalog_db
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Trigram index used by the seller directory lookup.
\connect seller_db
CREATE EXTENSION IF NOT EXISTS pg_trgm;
