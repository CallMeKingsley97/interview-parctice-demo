#!/usr/bin/env bash
# 本地同时启动 Agent :8000、后端 :8080、前端 :5173。已有 .env 时优先使用其中的变量。
#
#   ./dev.sh start      启动并占住当前终端，Ctrl+C 停止
#   ./dev.sh stop       停止这三个服务并释放端口
#   ./dev.sh restart    先停止再启动
#   ./dev.sh status     查看三个端口是否在监听
#   ./dev.sh            等同于 start
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LOG_DIR="$ROOT/data/logs"
PID_DIR="$ROOT/data/pids"
PID_FILE="$PID_DIR/dev.pids"
stopping=0

if [[ -f "$ROOT/.env" ]]; then
  set -a
  # shellcheck disable=SC1091
  source "$ROOT/.env"
  set +a
fi

: "${SERVER_PORT:=8080}"
: "${AGENT_PORT:=8000}"
: "${WEB_PORT:=5173}"
: "${DB_URL:=jdbc:postgresql://127.0.0.1:5432/interview}"
: "${DB_USER:=interview}"
if [[ -z "${DB_PASSWORD:-}" || "$DB_PASSWORD" == "replace-with-local-password" ]]; then
  DB_PASSWORD="interview_local"
fi
: "${AGENT_BASE_URL:=http://127.0.0.1:${AGENT_PORT}}"
if [[ -z "${PUBLIC_BASE_URL:-}" ]]; then
  PUBLIC_BASE_URL="ws://127.0.0.1:${SERVER_PORT}"
fi

export DB_URL DB_USER DB_PASSWORD AGENT_BASE_URL SERVER_PORT PUBLIC_BASE_URL

find_java_home() {
  if [[ -n "${JAVA_HOME:-}" && -x "${JAVA_HOME}/bin/java" ]]; then
    return
  fi
  local candidate
  for candidate in \
    /opt/homebrew/opt/openjdk@21 \
    /usr/local/opt/openjdk@21 \
    "$HOME/.sdkman/candidates/java/current"
  do
    if [[ -x "$candidate/bin/java" ]]; then
      JAVA_HOME="$candidate"
      return
    fi
  done
  if command -v /usr/libexec/java_home >/dev/null 2>&1; then
    JAVA_HOME="$(/usr/libexec/java_home -v 21 2>/dev/null || true)"
  fi
  if [[ -z "${JAVA_HOME:-}" || ! -x "${JAVA_HOME}/bin/java" ]]; then
    echo "找不到 JDK 21。请安装 openjdk@21，或设置 JAVA_HOME。" >&2
    exit 1
  fi
}

find_psql() {
  if command -v psql >/dev/null 2>&1; then
    command -v psql
    return
  fi
  local candidate
  for candidate in \
    /opt/homebrew/opt/postgresql@18/bin/psql \
    /opt/homebrew/opt/postgresql@16/bin/psql \
    /opt/homebrew/opt/postgresql/bin/psql \
    /usr/local/opt/postgresql@18/bin/psql
  do
    if [[ -x "$candidate" ]]; then
      echo "$candidate"
      return
    fi
  done
  return 1
}

ensure_node() {
  if command -v npm >/dev/null 2>&1; then
    return
  fi
  local nvm="${NVM_DIR:-$HOME/.nvm}/nvm.sh"
  if [[ -s "$nvm" ]]; then
    # shellcheck disable=SC1090
    source "$nvm"
  fi
  if ! command -v npm >/dev/null 2>&1; then
    echo "找不到 npm。请先安装 Node.js。" >&2
    exit 1
  fi
}

db_parts() {
  local rest="${DB_URL#jdbc:postgresql://}"
  local hostport="${rest%%/*}"
  DB_NAME="${rest#*/}"
  DB_NAME="${DB_NAME%%\?*}"
  DB_HOST="${hostport%%:*}"
  if [[ "$hostport" == *:* ]]; then
    DB_PORT="${hostport##*:}"
  else
    DB_PORT="5432"
  fi
}

check_database() {
  local psql
  if ! psql="$(find_psql)"; then
    echo "找不到 psql，跳过数据库连通检查。后端启动时如果连不上库会直接失败。" >&2
    return
  fi
  db_parts
  if ! PGPASSWORD="$DB_PASSWORD" "$psql" -h "$DB_HOST" -p "$DB_PORT" -U "$DB_USER" -d "$DB_NAME" -c 'select 1' >/dev/null 2>&1; then
    echo "连不上 PostgreSQL：$DB_USER@$DB_HOST:$DB_PORT/$DB_NAME" >&2
    echo "本机联调库的默认账号是 interview / interview_local。请确认库和角色存在，或在 .env 里改 DB_URL、DB_USER、DB_PASSWORD。" >&2
    exit 1
  fi
}

port_busy() {
  lsof -nP -iTCP:"$1" -sTCP:LISTEN >/dev/null 2>&1
}

port_pids() {
  lsof -nP -t -iTCP:"$1" -sTCP:LISTEN 2>/dev/null || true
}

usage() {
  cat <<EOF
用法：
  $0 start      启动 Agent、后端、前端，并占住当前终端
  $0 stop       停止这三个服务并释放端口
  $0 restart    先停止再启动
  $0 status     查看三个端口是否在监听
  $0            等同于 start

启动后按 Ctrl+C 停止。也可以另开一个终端执行 $0 stop。
EOF
}

show_status() {
  local name port state
  for spec in "Agent:${AGENT_PORT}" "后端:${SERVER_PORT}" "前端:${WEB_PORT}"; do
    name="${spec%%:*}"
    port="${spec##*:}"
    if port_busy "$port"; then
      state="运行中"
    else
      state="未启动"
    fi
    echo "$name  :$port  $state"
  done
}

stop_pid() {
  local pid="$1"
  local pgid self_pgid
  [[ -z "${pid:-}" ]] && return 0
  if ! kill -0 "$pid" >/dev/null 2>&1; then
    return 0
  fi
  pgid="$(ps -o pgid= -p "$pid" 2>/dev/null | tr -d '[:space:]' || true)"
  self_pgid="$(ps -o pgid= -p "$$" 2>/dev/null | tr -d '[:space:]' || true)"
  if [[ -n "$pgid" && "$pgid" != "0" && "$pgid" != "1" && "$pgid" != "$self_pgid" ]]; then
    kill -TERM -"$pgid" >/dev/null 2>&1 || kill -TERM "$pid" >/dev/null 2>&1 || true
  else
    kill -TERM "$pid" >/dev/null 2>&1 || true
  fi
}

require_free_port() {
  if port_busy "$1"; then
    echo "端口 $1 已被占用。先执行 $0 stop，或停掉占用该端口的进程。" >&2
    lsof -nP -iTCP:"$1" -sTCP:LISTEN >&2 || true
    exit 1
  fi
}

stop_all() {
  if [[ "$stopping" == 1 ]]; then
    return
  fi
  stopping=1
  local pid listener port found=0
  if [[ -f "$PID_FILE" ]]; then
    while read -r pid; do
      [[ -z "$pid" ]] && continue
      found=1
      stop_pid "$pid"
    done < "$PID_FILE"
    rm -f "$PID_FILE"
  fi
  for port in "$AGENT_PORT" "$SERVER_PORT" "$WEB_PORT"; do
    for listener in $(port_pids "$port"); do
      found=1
      stop_pid "$listener"
    done
  done
  local i busy
  for ((i = 1; i <= 10; i++)); do
    busy=0
    for port in "$AGENT_PORT" "$SERVER_PORT" "$WEB_PORT"; do
      if port_busy "$port"; then
        busy=1
      fi
    done
    if [[ "$busy" == 0 ]]; then
      break
    fi
    sleep 0.5
  done
  for port in "$AGENT_PORT" "$SERVER_PORT" "$WEB_PORT"; do
    for listener in $(port_pids "$port"); do
      kill -KILL "$listener" >/dev/null 2>&1 || true
    done
  done
  if [[ "$found" == 1 ]]; then
    echo "已停止 Agent :${AGENT_PORT}、后端 :${SERVER_PORT}、前端 :${WEB_PORT}。"
  else
    echo "没有正在运行的 Agent、后端或前端。"
  fi
}

start_bg() {
  local name="$1"
  local workdir="$2"
  shift 2
  mkdir -p "$LOG_DIR" "$PID_DIR"
  (
    cd "$workdir"
    exec "$@"
  ) >"$LOG_DIR/$name.log" 2>&1 &
  local pid=$!
  echo "$pid" >> "$PID_FILE"
  echo "$name pid=$pid  日志 $LOG_DIR/$name.log"
}

wait_http() {
  local url="$1"
  local seconds="$2"
  local i
  for ((i = 1; i <= seconds; i++)); do
    if curl -fsS --max-time 2 "$url" >/dev/null 2>&1; then
      return 0
    fi
    sleep 1
  done
  return 1
}

command="${1:-start}"
case "$command" in
  start|restart) ;;
  stop)
    stop_all
    exit 0
    ;;
  status)
    show_status
    exit 0
    ;;
  help|-h|--help)
    usage
    exit 0
    ;;
  *)
    usage >&2
    exit 1
    ;;
esac

if [[ "$command" == "restart" ]]; then
  stop_all
  stopping=0
fi

cd "$ROOT"
set -m
mkdir -p "$LOG_DIR" "$PID_DIR"
rm -f "$PID_FILE"
trap stop_all INT TERM

find_java_home
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"
ensure_node

if [[ ! -x "$ROOT/agent/.venv/bin/python" ]]; then
  echo "缺少 agent/.venv。请在 agent 目录执行 uv sync 后再启动。" >&2
  exit 1
fi
if [[ ! -d "$ROOT/frontend/node_modules" ]]; then
  echo "缺少 frontend/node_modules。请在 frontend 目录执行 npm install 后再启动。" >&2
  exit 1
fi

require_free_port "$AGENT_PORT"
require_free_port "$SERVER_PORT"
require_free_port "$WEB_PORT"
check_database

echo "JAVA_HOME=$JAVA_HOME"
echo "数据库 $DB_URL"
start_bg agent "$ROOT/agent" \
  "$ROOT/agent/.venv/bin/python" -m uvicorn app.main:app --host 127.0.0.1 --port "$AGENT_PORT"
start_bg backend "$ROOT/backend" \
  ./mvnw spring-boot:run -Dspring-boot.run.profiles=local
start_bg frontend "$ROOT/frontend" \
  npm run dev -- --host 127.0.0.1 --port "$WEB_PORT"

if ! wait_http "http://127.0.0.1:${AGENT_PORT}/healthz" 30; then
  echo "Agent 未在 30 秒内就绪。最近日志：" >&2
  tail -n 40 "$LOG_DIR/agent.log" >&2 || true
  stop_all
  exit 1
fi
if ! wait_http "http://127.0.0.1:${WEB_PORT}/" 30; then
  echo "前端未在 30 秒内就绪。最近日志：" >&2
  tail -n 40 "$LOG_DIR/frontend.log" >&2 || true
  stop_all
  exit 1
fi
if ! wait_http "http://127.0.0.1:${SERVER_PORT}/actuator/health" 180; then
  echo "后端未在 180 秒内就绪。最近日志：" >&2
  tail -n 60 "$LOG_DIR/backend.log" >&2 || true
  stop_all
  exit 1
fi

echo
echo "已启动："
echo "  前端  http://127.0.0.1:${WEB_PORT}"
echo "  后端  http://127.0.0.1:${SERVER_PORT}/actuator/health"
echo "  Agent http://127.0.0.1:${AGENT_PORT}/healthz"
echo "按 Ctrl+C 停止，或另开终端执行 $0 stop。日志在 data/logs/。"
echo

while [[ -f "$PID_FILE" ]]; do
  pid=""
  while read -r pid; do
    if [[ -n "$pid" ]] && ! kill -0 "$pid" >/dev/null 2>&1; then
      echo "进程 $pid 已退出。请查看 data/logs/。" >&2
      stop_all
      exit 1
    fi
  done < "$PID_FILE"
  sleep 2
done
