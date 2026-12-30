---
paths:
  - "src/main/resources/db/migrations/**"
---
Append-only: never edit an existing `Vxxx__name.sql`. Next file is `V027__...` as of 2026-12-30 (check the highest number first). Keep migrations idempotent-safe for data (use `IF NOT EXISTS` where the existing ones do), backfill before adding NOT NULL, and mention that the DB must be backed up before first start.
