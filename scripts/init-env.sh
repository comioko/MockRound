#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
if [ -e .env ]; then
    echo '保留已有 .env'
    exit 0
fi
umask 077
set -C
while IFS= read -r line; do
    case "$line" in
        MYSQL_ROOT_PASSWORD=|MYSQL_PASSWORD=|REDIS_PASSWORD=|JWT_SECRET=|ADMIN_PASSWORD=)
            printf '%s%s\n' "$line" "$(openssl rand -hex 32)" ;;
        *) printf '%s\n' "$line" ;;
    esac
done < .env.example > .env
echo '已在 .env 生成本地配置。初始管理员为 admin，密码见 ADMIN_PASSWORD。'
