#!/bin/sh
set -eu

KEY_DIR="${APP_JWT_KEY_DIR:-/var/lib/fmp-keys}"
PROFILE="${SPRING_PROFILES_ACTIVE:-local}"

# 仅在外部未显式注入密钥时，从持久化挂载目录加载或首次原子生成，重启容器不再重置密钥。
if [ -z "${APP_JWT_PRIVATE_KEY:-}" ]; then
    umask 077
    mkdir -p "$KEY_DIR"
    chmod 700 "$KEY_DIR"
    PRIV_FILE="$KEY_DIR/jwt-private.pem"
    PUB_FILE="$KEY_DIR/jwt-public.pem"
    if [ ! -s "$PRIV_FILE" ] || [ ! -s "$PUB_FILE" ]; then
        TMP_PRIV="$KEY_DIR/.jwt-private.pem.tmp.$$"
        TMP_PUB="$KEY_DIR/.jwt-public.pem.tmp.$$"
        openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$TMP_PRIV" 2>/dev/null
        openssl pkey -in "$TMP_PRIV" -pubout -out "$TMP_PUB" 2>/dev/null
        chmod 600 "$TMP_PRIV" "$TMP_PUB"
        mv -f "$TMP_PRIV" "$PRIV_FILE"
        mv -f "$TMP_PUB" "$PUB_FILE"
    fi
    APP_JWT_PRIVATE_KEY="$(cat "$PRIV_FILE")"
    APP_JWT_PUBLIC_KEY="$(cat "$PUB_FILE")"
elif [ -z "${APP_JWT_PUBLIC_KEY:-}" ]; then
    APP_JWT_PUBLIC_KEY="$(printf '%s\n' "$APP_JWT_PRIVATE_KEY" | openssl pkey -pubout 2>/dev/null)"
fi

if [ -z "${APP_CSRF_SECRET:-}" ]; then
    umask 077
    mkdir -p "$KEY_DIR"
    chmod 700 "$KEY_DIR"
    CSRF_FILE="$KEY_DIR/csrf.secret"
    if [ ! -s "$CSRF_FILE" ]; then
        TMP_CSRF="$KEY_DIR/.csrf.secret.tmp.$$"
        openssl rand -base64 32 > "$TMP_CSRF"
        chmod 600 "$TMP_CSRF"
        mv -f "$TMP_CSRF" "$CSRF_FILE"
    fi
    APP_CSRF_SECRET="$(tr -d '\r\n' < "$CSRF_FILE")"
fi

export APP_JWT_PRIVATE_KEY APP_JWT_PUBLIC_KEY APP_CSRF_SECRET

exec java -jar /app/app.jar "--spring.profiles.active=${PROFILE}"
