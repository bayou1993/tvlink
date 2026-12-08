#!/usr/bin/env bash
set -euo pipefail

die() {
  printf '%s\n' "$*" >&2
  exit 1
}

channel="${RELEASE_CHANNEL:?}"
tag="${RELEASE_TAG:?}"
source_sha="${RELEASE_SOURCE_SHA:?}"
stage_id="${STAGING_RELEASE_ID:?}"
repository="${GITHUB_REPOSITORY:?}"
api="repos/$repository"
version_pattern='[0-9]+(\.[0-9]+){1,3}'

case "$channel" in
  beta)   [[ "$tag" =~ ^v$version_pattern-beta\.[1-9][0-9]*$ ]] || die "Invalid beta tag" ;;
  stable) [[ "$tag" =~ ^v$version_pattern$ ]] || die "Invalid stable tag" ;;
  *) die "Unknown release channel" ;;
esac
[[ "$source_sha" =~ ^[0-9a-f]{40}$ ]] || die "Provide a full commit SHA"
[[ "$stage_id" =~ ^[1-9][0-9]{0,18}$ ]] || die "Provide a numeric staging release ID"
[[ "$repository" == "Avithegod2010/TV-Tools" && "${GITHUB_REF:?}" == "refs/heads/main" ]] \
  || die "Dispatch publication from Avithegod2010/TV-Tools main"

work_dir="$(mktemp -d "${RUNNER_TEMP:-/tmp}/tv-tools-release.XXXXXXXX")"

# Include drafts even when they do not have a Git tag yet.
existing_tags="$(gh api --paginate "$api/releases?per_page=100" --jq '.[].tag_name')"
if grep -Fqx -- "$tag" <<< "$existing_tags"; then
  die "A release or draft already uses $tag"
fi

verify_tag_commit() {
  local tag_object type tag_sha index
  # Peel annotated tags and accept a direct lightweight tag.
  tag_object="$(gh api "$api/git/ref/tags/$tag" --jq '.object')"
  for ((index = 0; index < 5; index++)); do
    type="$(jq -er '.type' <<< "$tag_object")"
    tag_sha="$(jq -er '.sha' <<< "$tag_object")"
    if [[ "$type" != "tag" ]]; then
      break
    fi
    tag_object="$(gh api "$api/git/tags/$tag_sha" --jq '.object')"
  done
  [[ "$type" == "commit" && "$tag_sha" == "$source_sha" ]] \
    || die "The tag does not point to the supplied source commit"
}

verify_tag_commit

if [[ "$channel" == "stable" ]]; then
  comparison="$(gh api "$api/compare/$source_sha...${GITHUB_SHA:?}" --jq '.status')"
  [[ "$comparison" == "identical" || "$comparison" == "ahead" ]] \
    || die "Stable releases must use a commit on main"
else
  prior_stable="$(gh api "$api/releases/latest" --jq '.id')"
fi

stage="$(gh api "$api/releases/$stage_id")"
jq -e --arg tag "$tag" --arg sha "$source_sha" '
  .draft == true and .prerelease == true
  and .target_commitish == $sha
  and .name == ("TV Tools signing input for " + $tag)
  and (
    ("staging-" + $tag + "-") as $prefix
    | .tag_name
    | startswith($prefix) and (ltrimstr($prefix) | test("^[A-Za-z0-9]{8,64}$"))
  )
  and (.body | type == "string" and test("\\S"))
  and (.assets | length == 1)
  and (
    .assets[0]
    | .state == "uploaded"
    and (.name | test("^[A-Za-z0-9._-]+\\.apk$"))
    and .size > 0 and .size <= 209715200
  )
' <<< "$stage" > /dev/null || die "The draft does not match the signed APK staging format"

asset_id="$(jq -er '.assets[0].id' <<< "$stage")"
asset_size="$(jq -er '.assets[0].size' <<< "$stage")"
[[ "$asset_id" =~ ^[1-9][0-9]{0,18}$ ]] || die "Invalid GitHub asset ID"

gh api --header "Accept: application/octet-stream" "$api/releases/assets/$asset_id" \
  > "$work_dir/signed.apk"
[[ "$(stat -c %s "$work_dir/signed.apk")" == "$asset_size" ]] \
  || die "The downloaded APK does not match the staging asset size"
jq -er '.body' <<< "$stage" > "$work_dir/notes.md"

if [[ ! -x "${ANDROID_HOME:?}/build-tools/35.0.0/apksigner" ]]; then
  "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "build-tools;35.0.0"
fi
export JAVA_HOME="${JAVA_HOME_17_X64:-${JAVA_HOME:-}}"
pwsh -NoProfile -NonInteractive -File scripts/release/prepare_android_release.ps1 \
  -ApkPath "$work_dir/signed.apk" -Channel "$channel" -Tag "$tag" -OutDirectory "$work_dir/assets"

apk_name="$(jq -er '.apk' "$work_dir/assets/tv-tools-update.json")"
if [[ "$channel" == "beta" ]]; then
  mode=(--prerelease --latest=false)
  expected_prerelease=true
else
  mode=(--latest=true)
  expected_prerelease=false
fi

verify_tag_commit
gh release create "$tag" "$work_dir/assets/$apk_name" "$work_dir/assets/tv-tools-update.json" \
  --repo "$repository" --verify-tag --title "TV Tools ${tag#v}" \
  --notes-file "$work_dir/notes.md" "${mode[@]}"

published="$(gh api "$api/releases/tags/$tag")"
jq -e --arg apk "$apk_name" --argjson prerelease "$expected_prerelease" '
  .draft == false and .prerelease == $prerelease
  and ([.assets[] | select(.state == "uploaded") | .name] | sort)
    == ([$apk, "tv-tools-update.json"] | sort)
' <<< "$published" > /dev/null || die "Published release or assets did not match expectations"

if [[ "$channel" == "beta" ]]; then
  latest_stable="$(gh api "$api/releases/latest" --jq '.id')"
  [[ "$latest_stable" == "$prior_stable" ]] || die "The beta altered GitHub's latest stable release"
else
  latest_tag="$(gh api "$api/releases/latest" --jq '.tag_name')"
  [[ "$latest_tag" == "$tag" ]] || die "The stable release is not marked latest"
fi

mkdir "$work_dir/verify"
gh release download "$tag" --repo "$repository" --dir "$work_dir/verify" \
  --pattern "$apk_name" --pattern "tv-tools-update.json"
cmp "$work_dir/assets/$apk_name" "$work_dir/verify/$apk_name"
cmp "$work_dir/assets/tv-tools-update.json" "$work_dir/verify/tv-tools-update.json"
verify_tag_commit
