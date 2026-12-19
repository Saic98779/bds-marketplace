#!/usr/bin/env bash
# One-time (idempotent) server setup for the marketplace.metaversedu.in deployment.
# Generates secrets and writes the container env file for Jenkins.
# No database container is needed — the app connects to MongoDB Atlas.
#
# Usage: sudo bash bds-backend/deploy/setup-marketplace.sh
set -euo pipefail

ENV_FILE=/etc/marketplace/backend.env
CONTAINER_ENV_FILE=/etc/marketplace/backend.container.env
NETWORK=marketplace-net

[ "$(id -u)" -eq 0 ] || { echo "Run with sudo"; exit 1; }

echo "==> Docker network"
if ! command -v docker >/dev/null; then
    curl -fsSL https://get.docker.com | sh
fi
systemctl enable --now docker
docker network inspect "$NETWORK" >/dev/null 2>&1 || docker network create "$NETWORK"
echo "    network '$NETWORK' ready"

echo "==> Secrets"
mkdir -p /etc/marketplace
if [ ! -f "$ENV_FILE" ]; then
    gen() { openssl rand -base64 48 | tr -d '\n/+=' | cut -c1-48; }
    ADMIN_PASSWORD="Adm$(openssl rand -hex 6)@1"
    cat > "$ENV_FILE" <<EOF
# Edit MONGODB_URI before the first deploy if you want a dedicated database.
# Default points to the Atlas cluster defined in application.yml.
MONGODB_URI=mongodb+srv://saichaitanya550_db_user:IaDmgX55XJ5STsOd@bds.zczyuen.mongodb.net/marketplace?retryWrites=true&w=majority
BDS_JWT_SECRET=$(gen)
BDS_DATA_KEY=$(gen)
BDS_HASH_KEY=$(gen)
BDS_ADMIN_PASSWORD=$ADMIN_PASSWORD
BDS_EXPOSE_OTP=true
BDS_ALLOWED_ORIGINS=https://marketplace.metaversedu.in
EOF
    chmod 600 "$ENV_FILE"
    echo "    generated $ENV_FILE"
    echo "    admin password: $ADMIN_PASSWORD"
    echo ""
    echo "    IMPORTANT: back up $ENV_FILE now."
    echo "    BDS_DATA_KEY and BDS_HASH_KEY encrypt database fields."
    echo "    If you lose them, that data cannot be recovered."
fi

# shellcheck disable=SC1090
set -a; . "$ENV_FILE"; set +a

# Write the container env file (what Jenkins passes to 'docker run --env-file')
grep -vE '^#|^$' "$ENV_FILE" > "$CONTAINER_ENV_FILE"
chmod 600 "$CONTAINER_ENV_FILE"

if getent group jenkins >/dev/null; then
    chown root:jenkins /etc/marketplace "$CONTAINER_ENV_FILE"
    chmod 750 /etc/marketplace
    chmod 640 "$CONTAINER_ENV_FILE"
    echo "    container env file: $CONTAINER_ENV_FILE (readable by Jenkins)"
else
    echo "    container env file: $CONTAINER_ENV_FILE"
    echo "    NOTE: install Jenkins and re-run so it can read this file"
fi

echo ""
echo "Done. Next steps:"
echo "  1. Verify Jenkins can read the env file:"
echo "       sudo -u jenkins test -r $CONTAINER_ENV_FILE && echo OK"
echo "  2. Create Jenkins jobs 'marketplace-backend' and 'marketplace-frontend'"
echo "     pointing to Jenkinsfile.marketplace in each repo."
echo "  3. Set up the nginx vhost (see deploy/nginx-marketplace.conf)."
echo "  4. Run: sudo certbot --nginx -d marketplace.metaversedu.in"
