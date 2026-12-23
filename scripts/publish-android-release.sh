#!/usr/bin/env bash
# Called only by the main release job after signing and APK metadata verification.
set -euo pipefail

: "${GH_TOKEN:?Missing GitHub token}"
: "${GITHUB_REPOSITORY:?Missing repository}"
: "${GITHUB_SHA:?Missing commit}"
: "${RELEASE_TAG:?Missing release tag}"
: "${APK_PATH:?Missing APK path}"
[[ "$APK_PATH" == "car-service-tracker-$RELEASE_TAG.apk" ]]
[[ -s "$APK_PATH" && -s "$APK_PATH.sha256" ]]

# Never move a tag. Both first publication and retry must target the tested SHA.
remote_tag=$(git ls-remote --tags --refs origin "refs/tags/$RELEASE_TAG")
if [[ -z "$remote_tag" ]]; then
  gh api --method POST "repos/${GITHUB_REPOSITORY}/git/refs" \
    -f ref="refs/tags/$RELEASE_TAG" -f sha="$GITHUB_SHA" >/dev/null
fi
git fetch origin "refs/tags/$RELEASE_TAG:refs/tags/$RELEASE_TAG"
[[ "$(git rev-parse "refs/tags/$RELEASE_TAG^{commit}")" == "$GITHUB_SHA" ]]

endpoint="repos/${GITHUB_REPOSITORY}/releases"
existing=$(gh api --paginate --slurp "$endpoint" | jq --arg tag "$RELEASE_TAG" '[.[][] | select(.tag_name == $tag)]')
if jq -e 'length == 0' <<< "$existing" >/dev/null; then
  notes="releases/$RELEASE_TAG.md"
  args=(-F generate_release_notes=true)
  if [[ -s "$notes" ]]; then args=(-f body="$(cat "$notes")"); fi
  # The response contains the authoritative draft ID. No immediate list lookup.
  draft=$(gh api --method POST "$endpoint" -f tag_name="$RELEASE_TAG" \
    -f target_commitish="$GITHUB_SHA" -F draft=true -F prerelease=false \
    -f name="Car Service Tracker $RELEASE_TAG" "${args[@]}")
else
  jq -e 'length == 1 and .[0].draft == true' <<< "$existing" >/dev/null
  draft=$(jq -c '.[0]' <<< "$existing")
fi

draft_id=$(jq -er --arg tag "$RELEASE_TAG" 'select(.draft == true and .tag_name == $tag) | .id | select(type == "number")' <<< "$draft")
upload_url="https://uploads.github.com/${endpoint}/$draft_id/assets"
# GitHub may expose the draft in tag-based lookups only after a short delay.
# Upload to its stable numeric ID instead.
for asset in "$APK_PATH" "$APK_PATH.sha256"; do
  [[ "$asset" =~ ^car-service-tracker-v[0-9]+\.[0-9]+\.[0-9]+\.apk(\.sha256)?$ ]]
  # Only an existing draft may have assets from a failed attempt.
  # Never overwrite a public release.
  prior_ids=$(jq -r --arg name "$asset" '.assets[]? | select(.name == $name) | .id' <<< "$draft")
  if [[ -n "$prior_ids" ]]; then
    gh api "$endpoint/$draft_id" | jq -e --arg tag "$RELEASE_TAG" '.draft == true and .tag_name == $tag' >/dev/null
    while IFS= read -r asset_id; do
      [[ "$asset_id" =~ ^[0-9]+$ ]]
      gh api --method DELETE "$endpoint/assets/$asset_id"
    done <<< "$prior_ids"
  fi
  echo "Uploading $asset"
  uploaded=$(curl --fail-with-body --silent --show-error --request POST \
    --header "Authorization: Bearer $GH_TOKEN" \
    --header "Accept: application/vnd.github+json" \
    --header "Content-Type: application/octet-stream" \
    --data-binary "@$asset" "$upload_url?name=$asset")
  jq -e --arg name "$asset" --argjson size "$(stat -c%s "$asset")" \
    '.name == $name and .state == "uploaded" and .size == $size' <<< "$uploaded" >/dev/null
done

# Both uploads returned success. Publish by numeric ID, not draft tag search.
published=$(gh api --method PATCH "$endpoint/$draft_id" -F draft=false -f make_latest=true)
jq -er --arg tag "$RELEASE_TAG" 'select(.draft == false and .tag_name == $tag) | .html_url' <<< "$published"
