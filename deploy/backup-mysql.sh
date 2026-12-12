#!/usr/bin/env bash
set -euo pipefail
umask 077

if [ "$#" -ne 3 ]; then echo '用法: backup-mysql.sh 客户端配置文件 数据库名 输出.sql.gz' >&2; exit 2; fi
config=$1
database=$2
output=$3
[[ -f "$config" && -r "$config" ]] || { echo '无法读取 MySQL 客户端配置' >&2; exit 2; }
[[ "$database" =~ ^[A-Za-z0-9_]+$ && ${#database} -le 64 ]] || { echo '数据库名无效' >&2; exit 2; }
[[ "$output" == *.sql.gz && ! -e "$output" && ! -e "$output.sha256" ]] || { echo '输出路径无效或已存在' >&2; exit 2; }

partial=$(mktemp "${output}.partial.XXXXXXXX")
checksum_tmp=$(mktemp "${output}.checksum.XXXXXXXX")
cleanup() {
  local result=$?
  if (( result != 0 )); then
    # Remove only links to this run's temporary files; never remove a replacement.
    [[ "$output" -ef "$partial" ]] && rm -f -- "$output"
    [[ "$output.sha256" -ef "$checksum_tmp" ]] && rm -f -- "$output.sha256"
  fi
  rm -f -- "$partial" "$checksum_tmp"
}
trap cleanup EXIT
mysqldump --defaults-extra-file="$config" --single-transaction --quick --skip-lock-tables --no-tablespaces \
  --set-gtid-purged=OFF --routines --events --triggers --skip-add-drop-table "$database" | gzip -c > "$partial"
gzip -t -- "$partial"
sha256sum -- "$partial" | awk '{print $1}' > "$checksum_tmp"
# Hard links provide no-clobber publication on the same filesystem.
ln -- "$partial" "$output"
ln -- "$checksum_tmp" "$output.sha256"
echo '数据库备份已完成，并生成 SHA-256 校验文件。'
