-- sellers.country_code was CHAR(2); the service maps it as a 2-character varchar.
-- Expand only: same values, same length, no data change.
ALTER TABLE sellers ALTER COLUMN country_code TYPE VARCHAR(2);
