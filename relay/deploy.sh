#!/usr/bin/env bash
# Deploys the relay to Cloud Run. Usage: relay/deploy.sh PROJECT_ID [REGION]
# The app calls it without a Google sign-in (the org blocks allUsers, so the invoker check is off);
# the relay token and the caps in Server.kt guard it.
# Needs two Secret Manager secrets in that project, created by you:
#   sightline-anthropic-key  (a Claude API key)
#   sightline-relay-token    (any long random string; the app sends it as X-Sightline-Token)
set -euo pipefail
PROJECT="${1:?project id}"; REGION="${2:-us-central1}"
cd "$(dirname "$0")/.."
./gradlew :relay:installDist -q
STAGE="$(mktemp -d)"; trap 'rm -rf "$STAGE"' EXIT
cp -R relay/build/install/relay "$STAGE/relay"
cp relay/Dockerfile "$STAGE/Dockerfile"
gcloud run deploy sightline-relay --project "$PROJECT" --region "$REGION" --source "$STAGE" \
  --no-invoker-iam-check --max-instances 1 --concurrency 4 --memory 512Mi --timeout 120 \
  --set-secrets ANTHROPIC_API_KEY=sightline-anthropic-key:latest,SIGHTLINE_RELAY_TOKEN=sightline-relay-token:latest \
  --quiet
gcloud run services describe sightline-relay --project "$PROJECT" --region "$REGION" --format 'value(status.url)'
