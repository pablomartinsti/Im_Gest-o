#!/usr/bin/env bash
set -euo pipefail
umask 077

diretorio="${BACKUP_DIR:-backups}"
mkdir -p -- "$diretorio"
data="$(date -u +%Y%m%dT%H%M%SZ)"
temporario="$(mktemp "$diretorio/.im_gestao_${data}_XXXXXXXX")"
trap 'rm -f -- "$temporario"' EXIT

docker compose exec -T postgres sh -c 'exec pg_dump -Fc -U "$POSTGRES_USER" "$POSTGRES_DB"' > "$temporario"
arquivo="$diretorio/${temporario##*/.}.dump"
mv -- "$temporario" "$arquivo"
printf 'Backup criado: %s\n' "$arquivo"
