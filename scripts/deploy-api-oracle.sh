#!/usr/bin/env bash
# Deploy LEVE da API de casamento na Oracle Always Free.
# Compila no Mac, envia o jar, recria o container sem Maven na VM.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
HOST="${CASAMENTO_ORACLE_HOST:-ubuntu@147.15.60.47}"
KEY="${CASAMENTO_ORACLE_KEY:-$HOME/.ssh/loven-oracle.key}"
REMOTE_DIR="${CASAMENTO_ORACLE_DIR:-~/loven-api}"
JAR_NAME="backend-0.0.1-SNAPSHOT.jar"
API_HEALTH_URL="${CASAMENTO_API_HEALTH_URL:-https://api.somosloven.com.br/api/health}"

if [[ ! -f "$KEY" ]]; then
  echo "Chave SSH não encontrada: $KEY" >&2
  exit 1
fi

echo "→ compilando jar no Mac…"
cd "$ROOT"
./mvnw -q -DskipTests package 2>/dev/null || mvn -q -DskipTests package
JAR="$ROOT/target/$JAR_NAME"
if [[ ! -f "$JAR" ]]; then
  echo "Jar não gerado: $JAR" >&2
  exit 1
fi
ls -lh "$JAR"

echo "→ enviando jar + Dockerfile.prebuilt + compose + Caddyfile…"
scp -i "$KEY" -o ConnectTimeout=20 "$JAR" "$HOST:$REMOTE_DIR/app.jar"
scp -i "$KEY" -o ConnectTimeout=20 \
  "$ROOT/Dockerfile.prebuilt" \
  "$ROOT/docker-compose.oracle.yml" \
  "$ROOT/Caddyfile" \
  "$HOST:$REMOTE_DIR/"

echo "→ reiniciando API na Oracle…"
ssh -i "$KEY" -o ConnectTimeout=20 "$HOST" "bash -s" <<REMOTE
set -euo pipefail
cd $REMOTE_DIR
# Para o Postgres das surpresas se ainda estiver no ar (casamento usa Neon)
sudo docker compose -f docker-compose.oracle.yml stop db 2>/dev/null || true
sudo docker rm -f loven-db 2>/dev/null || true
sudo docker compose -f docker-compose.oracle.yml build api
sudo docker compose -f docker-compose.oracle.yml up -d --force-recreate
echo "containers recriados; Spring sobe em ~60–90s"
REMOTE

echo "→ aguardando health público…"
ok=0
for i in $(seq 1 40); do
  if curl -sf -m 5 "$API_HEALTH_URL" >/dev/null; then
    echo "health_ok após ${i} tentativas"
    curl -sS -m 5 "$API_HEALTH_URL"
    echo
    ok=1
    break
  fi
  sleep 3
done
if [[ "$ok" != "1" ]]; then
  echo "health_timeout — logs recentes:" >&2
  ssh -i "$KEY" -o ConnectTimeout=20 "$HOST" "sudo docker logs --tail 80 loven-api" >&2 || true
  exit 1
fi

echo "OK — API de casamento em $API_HEALTH_URL"
