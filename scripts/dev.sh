#!/bin/sh
set -eu
cd "$(dirname "$0")/.."

for cmd in docker mvn node npm curl openssl; do
  command -v "$cmd" >/dev/null 2>&1 || { echo "缺少命令 $cmd，请先安装。"; exit 1; }
done
docker info >/dev/null 2>&1 || { echo '请先启动 Docker Desktop 或 Docker Engine。'; exit 1; }
./scripts/init-env.sh
port=${SERVER_PORT:-$(sed -n 's/^SERVER_PORT=//p' .env | head -1)}
port=${port:-8088}
case "$port" in *[!0-9]*) echo 'SERVER_PORT 应当为端口号'; exit 1;; esac
export MOCKROUND_API_ORIGIN="http://127.0.0.1:$port"

if curl -fsS --max-time 2 "$MOCKROUND_API_ORIGIN/api/health" 2>/dev/null | grep -q '"UP"' &&
   curl -fsS --max-time 2 http://127.0.0.1:5173/ 2>/dev/null | grep -q 'MockRound'; then
  echo '服务已经运行，访问 http://127.0.0.1:5173/'
  exit 0
fi

mkdir -p .run
docker compose up --wait -d
if [ ! -x frontend/node_modules/.bin/vite ] || [ frontend/package-lock.json -nt frontend/node_modules/.package-lock.json ]; then
  (cd frontend && npm ci --no-audit --no-fund)
fi

# Use the same JDK Maven compiled with, even if the shell defaults to another java.
java_bin=java
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then java_bin="$JAVA_HOME/bin/java"; fi
(cd backend && mvn -B -ntp package)

api_pid=
web_pid=
stop_dev() {
  if [ -n "$web_pid" ]; then kill "$web_pid" 2>/dev/null || true; fi
  if [ -n "$api_pid" ]; then kill "$api_pid" 2>/dev/null || true; fi
}
trap stop_dev EXIT
trap 'exit 0' INT TERM HUP
(cd backend && exec "$java_bin" -jar target/mockround-api-*.jar) >.run/backend.log 2>&1 &
api_pid=$!
count=0
until curl -fsS --max-time 2 "$MOCKROUND_API_ORIGIN/api/health" 2>/dev/null | grep -q '"UP"'; do
  count=$((count+1))
  if ! kill -0 "$api_pid" 2>/dev/null || [ "$count" -gt 60 ]; then
    echo '后端启动失败，请检查 .run/backend.log'
    exit 1
  fi
  sleep 1
done
echo "接口文档 $MOCKROUND_API_ORIGIN/doc.html"
(cd frontend && exec ./node_modules/.bin/vite) &
web_pid=$!
wait "$web_pid"
