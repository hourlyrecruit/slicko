# init — database bootstrap

SQL executed by the PostgreSQL container **only when its data volume is first created**
(mounted at `/docker-entrypoint-initdb.d`).

`01-create-databases.sql` creates one database per business service:

| Database | Owner |
|---|---|
| `auth_db` | slicko-auth |
| `user_db` | slicko-user |
| `seller_db` | slicko-seller |
| `catalog_db` | slicko-catalog |
| `inventory_db` | slicko-inventory |
| `cart_db` | slicko-cart |
| `order_db` | slicko-order |
| `payment_db` | slicko-payment |
| `commission_db` | slicko-commission |
| `shipping_db` | slicko-shipping |
| `notification_db` | slicko-notification |

It also enables `pg_trgm` in `catalog_db` and `seller_db` for the documented search indexes.

## Rules

- Tables are **not** created here. Each service owns its schema through Flyway migrations.
- No service may read another service's database.
- Changing this script does not affect an existing volume. To start clean:
  `docker compose down -v` (this deletes local data) and bring the stack up again.
