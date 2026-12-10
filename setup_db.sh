#!/usr/bin/env bash
# Recreate the AISC database from scratch: schema + sample data.
#
#   ./setup_db.sh                 # uses PGHOST/PGPORT/PGUSER/PGDATABASE if set
#   PGDATABASE=aisc PGPORT=5432 ./setup_db.sh
#
# The database itself must exist (createdb aisc). Both scripts drop/empty
# their own objects first, so this is safe to re-run before a demo.
set -euo pipefail
cd "$(dirname "$0")/sql"
DB="${PGDATABASE:-aisc}"
echo "Building schema in database '$DB' ..."
psql -d "$DB" -q -v ON_ERROR_STOP=1 -f 01_schema.sql
echo "Loading sample data ..."
psql -d "$DB" -q -v ON_ERROR_STOP=1 -f aisc_data.sql
psql -d "$DB" -c "SELECT 'member' AS table_name, count(*) FROM member
  UNION ALL SELECT 'board_member', count(*) FROM board_member
  UNION ALL SELECT 'event', count(*) FROM event
  UNION ALL SELECT 'attends', count(*) FROM attends
  UNION ALL SELECT 'project_cycle', count(*) FROM project_cycle
  UNION ALL SELECT 'participates_in', count(*) FROM participates_in
  UNION ALL SELECT 'task', count(*) FROM task
  UNION ALL SELECT 'document', count(*) FROM document;"
echo "Done."
