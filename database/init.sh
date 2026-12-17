#!/usr/bin/env bash
# Emit a single SQL batch. Only run against a new database without --force.
set -euo pipefail
cd "$(dirname "$0")"
if [[ $# -ne 1 || ! $1 =~ ^[a-zA-Z][a-zA-Z0-9_]{0,63}$ ]]; then
  echo "Usage: bash database/init.sh NEW_DATABASE > init.sql" >&2
  exit 2
fi
files=(
  migrations/001-core.sql
  migrations/003-production-industries.sql
  migrations/004-welcome.sql
  migrations/callback-schema.sql
  migrations/baseline-schema.sql
  migrations/group-join-way.sql
  migrations/005-industry-delete.sql
  migrations/006-merchant.sql
  migrations/007-wechat-binding.sql
  migrations/008-promoter-profile.sql
  migrations/009-promotions.sql
  migrations/010-admin-accounts.sql
  migrations/011-staff-settings.sql
  migrations/012-admin-roles.sql
  migrations/013-staff.sql
  migrations/014-channel-staff.sql
  migrations/015-relations.sql
  migrations/016-claim-state.sql
  migrations/017-relations-history.sql
  verify.sql
)
for file in "${files[@]}"; do
  [[ -s "$file" ]] || { echo "Missing SQL file: $file" >&2; exit 1; }
done
# Existing databases must be migrated explicitly. Never drop, reset or overwrite.
printf 'SET NAMES utf8mb4 COLLATE utf8mb4_bin;\n'
printf 'CREATE DATABASE `%s` CHARACTER SET utf8mb4 COLLATE utf8mb4_bin;\nUSE `%s`;\n' "$1" "$1"
for file in "${files[@]}"; do
  printf '\n-- %s\n' "$file"
  cat "$file"
  printf '\n'
done
