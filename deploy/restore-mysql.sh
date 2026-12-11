#!/usr/bin/env bash
set -euo pipefail

if [ "$#" -ne 3 ]; then echo '用法: restore-mysql.sh 客户端配置文件 空目标数据库名 备份.sql.gz' >&2; exit 2; fi
config=$1
database=$2
input=$3
[[ -f "$config" && -r "$config" ]] || { echo '无法读取 MySQL 客户端配置' >&2; exit 2; }
[[ "$database" =~ ^[A-Za-z0-9_]+$ && ${#database} -le 64 ]] || { echo '数据库名无效' >&2; exit 2; }
[[ -f "$input" && -f "$input.sha256" ]] || { echo '备份或校验文件不存在' >&2; exit 2; }
expected=$(cat -- "$input.sha256")
[[ "$expected" =~ ^[0-9a-f]{64}$ ]] || { echo '校验文件格式无效' >&2; exit 2; }
actual=$(sha256sum -- "$input" | awk '{print $1}')
[[ "$actual" == "$expected" ]] || { echo '备份校验失败' >&2; exit 2; }
gzip -t -- "$input"
state=$(mysql --defaults-extra-file="$config" --batch --skip-column-names -e "SELECT IF((SELECT COUNT(DISTINCT privilege_type) FROM information_schema.schema_privileges WHERE grantee=CONCAT(QUOTE(SUBSTRING_INDEX(CURRENT_USER(),'@',1)),'@',QUOTE(SUBSTRING_INDEX(CURRENT_USER(),'@',-1))) AND table_schema='$database' AND privilege_type IN ('CREATE','CREATE ROUTINE','EVENT'))=3, IF(EXISTS(SELECT 1 FROM information_schema.schemata WHERE schema_name='$database'), (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$database')+(SELECT COUNT(*) FROM information_schema.routines WHERE routine_schema='$database')+(SELECT COUNT(*) FROM information_schema.events WHERE event_schema='$database'), -1), -2)")
[[ "$state" == 0 ]] || { echo '目标库不存在、不为空或账号缺少直接授予的元数据检查权限，拒绝恢复' >&2; exit 2; }
gzip -dc -- "$input" | mysql --defaults-extra-file="$config" "$database"
echo '数据库已导入空目标库，请验证数据和权限。'
