#!/usr/bin/env bash
# Usage: release.sh <version> [--publish]
#
# Builds, signs and verifies dist/cardo-<version>.apk and dist/cardo-offline-<version>.apk (e.g. release.sh
# 0.1.0). Without --publish this is a dry run: nothing is tagged, pushed or uploaded. With --publish it also
# tags v<version>, pushes the tag and creates the GitHub release from docs/release-notes/<version>.md.
#
# The signing key lives in ~/.cardo-keys (created on first run, never committed). Neither app has an in-app
# updater: users update by installing the next signed APK over this one, which only works if it is signed with
# the SAME key. BACK UP ~/.cardo-keys. The fingerprint of that key is pinned in scripts/release-cert.sha256, so a
# release can never go out signed with another one.
#
# RELEASE_ALLOW_ANY_BRANCH=1 lets a dry run (never --publish) work from a branch other than main.
set -euo pipefail

usage() { echo "usage: $0 <version> [--publish]   (version like 0.1.0 or 1.0.0)" >&2; exit 2; }
die() { echo "ERROR: $*" >&2; exit 1; }

version=""
publish=0
for arg in "$@"; do
    case $arg in
        --publish) publish=1 ;;
        -*) usage ;;
        *) [[ -z $version ]] || usage; version=$arg ;;
    esac
done
[[ -n $version ]] || usage
[[ $version =~ ^([0-9]+)\.([0-9]+)\.([0-9]+)$ ]] || die "version must look like MAJOR.MINOR.PATCH, got '$version'"
major=${BASH_REMATCH[1]} minor=${BASH_REMATCH[2]} patch=${BASH_REMATCH[3]}
# versionCode = MAJOR*10000 + MINOR*100 + PATCH only stays monotonic while minor and patch are below 100.
(( minor < 100 && patch < 100 )) || die "minor and patch must be below 100 for the versionCode scheme"
version_code=$(( 10#$major * 10000 + 10#$minor * 100 + 10#$patch ))
tag="v$version"
notes="docs/release-notes/$version.md"
pin=scripts/release-cert.sha256

cd "$(dirname "$0")/.."

# 1. Preconditions.
[[ -z $(git status --porcelain) ]] || die "working tree is not clean"
branch=$(git rev-parse --abbrev-ref HEAD)
if [[ $branch != main ]]; then
    (( publish == 0 )) && [[ ${RELEASE_ALLOW_ANY_BRANCH:-} == 1 ]] \
        || die "HEAD is on '$branch', not main"
    echo "WARNING: building from '$branch' (RELEASE_ALLOW_ANY_BRANCH=1, dry run only)" >&2
fi
if (( publish )); then
    [[ -f $notes ]] || die "release notes missing: $notes (copy docs/release-notes/TEMPLATE.md)"
    git rev-parse -q --verify "refs/tags/$tag" >/dev/null && die "tag $tag already exists"
    git fetch -q origin main
    [[ $(git rev-parse HEAD) == $(git rev-parse FETCH_HEAD) ]] || die "HEAD is not what origin/main holds"
    [[ -f $pin ]] || die "$pin is missing: run once without --publish, check the fingerprint and commit the file"
    gh auth status >/dev/null 2>&1 || die "gh is not authenticated"
fi

# Locate the Android SDK build-tools (apksigner, aapt2).
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
if [[ -z $sdk && -f local.properties ]]; then
    sdk=$(sed -n 's/^sdk\.dir=//p' local.properties | tail -n1)
fi
[[ -d $sdk/build-tools ]] || die "Android SDK not found (set ANDROID_HOME or sdk.dir in local.properties)"
build_tools=""
for d in $(ls -1 "$sdk/build-tools" | sort -V -r); do
    if [[ -x $sdk/build-tools/$d/apksigner && -x $sdk/build-tools/$d/aapt2 ]]; then
        build_tools=$sdk/build-tools/$d
        break
    fi
done
[[ -n $build_tools ]] || die "no build-tools with apksigner and aapt2 under $sdk/build-tools"
apksigner=$build_tools/apksigner
aapt2=$build_tools/aapt2

# 2. Keystore (created once, then reused for every release).
keys_dir=$HOME/.cardo-keys
keystore=$keys_dir/cardo-release.jks
props=$keys_dir/keystore.properties
if [[ ! -f $keystore ]]; then
    [[ ! -f $pin ]] || die "$keystore is missing. Restore it from the backup: a new key could not update the apps already installed"
    [[ ! -f $props ]] || die "$props exists but $keystore does not; refusing to overwrite"
    echo "Creating release keystore in $keys_dir"
    mkdir -p "$keys_dir"
    chmod 700 "$keys_dir"
    random32() { head -c 256 /dev/urandom | base64 -w0 | tr -dc 'A-Za-z0-9' | head -c 32; }
    # PKCS12 (the default keystore type) uses one password for the store and its keys.
    store_pw=$(random32)
    key_pw=$store_pw
    [[ ${#store_pw} -eq 32 ]] || die "could not generate a password"
    STORE_PW=$store_pw keytool -genkeypair -keystore "$keystore" -storetype PKCS12 \
        -storepass:env STORE_PW \
        -alias cardo -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Cardo" >/dev/null
    (umask 077 && cat > "$props" <<PROPS
storeFile=$keystore
storePassword=$store_pw
keyAlias=cardo
keyPassword=$key_pw
PROPS
    )
    chmod 600 "$props" "$keystore"
    cat >&2 <<'WARN'

################################################################################
#  NEW RELEASE KEY CREATED IN ~/.cardo-keys
#  BACK IT UP NOW (password manager / encrypted drive, off this machine).
#  If this key is lost, nobody can update Cardo: users would have to uninstall
#  and reinstall, losing their data. It cannot be recreated or recovered.
################################################################################

WARN
fi
[[ -f $props ]] || die "$props is missing"

# 3-4. Build, unsigned. Gradle and its plugins never see the key.
echo "Building Cardo $version (versionCode $version_code)"
# assembleRelease runs the privacy checks of both apps, before and after packaging.
./gradlew --no-daemon clean :app:assembleRelease \
    -PcardoVersionName="$version" -PcardoVersionCode="$version_code"

mkdir -p dist
rm -f dist/SHA256SUMS
apks=()
fingerprints=()

# 5. Verify each APK: signature, application ID, exact permissions and native libraries.
for flavor in online offline; do
    if [[ $flavor == online ]]; then
        name=cardo-$version.apk id=io.github.sodafmr.cardo
    else
        name=cardo-offline-$version.apk id=io.github.sodafmr.cardo.offline
    fi
    built=app/build/outputs/apk/$flavor/release/app-$flavor-release-unsigned.apk
    [[ -f $built ]] || die "expected APK $built was not produced"
    apk=dist/$name
    echo "=== $name"
    "$apksigner" sign --ks "$keystore" --ks-key-alias cardo --v4-signing-enabled false \
        --ks-pass file:<(sed -n 's/^storePassword=//p' "$props") --out "$apk" "$built"

    echo "--- apksigner verify"
    certs=$("$apksigner" verify --print-certs "$apk")
    echo "$certs"
    cert_sha256=$(sed -n 's/^.*[Cc]ertificate SHA-256 digest: //p' <<<"$certs" | head -n1)
    [[ -n $cert_sha256 ]] || die "could not read the signing certificate fingerprint of $apk"

    echo "--- permissions"
    dump=$("$aapt2" dump permissions "$apk")
    [[ $(sed -n 's/^package: //p' <<<"$dump") == "$id" ]] || die "$apk is not $id"
    permissions=$(sed -n "s/^uses-permission[^:]*: name='\([^']*\)'\( maxSdkVersion='\([0-9]*\)'\)\{0,1\}.*/\1 maxSdk=\3/p" <<<"$dump" \
        | sed 's/ maxSdk=$//' | LC_ALL=C sort)
    echo "$permissions"
    diff <(sed "s/\${applicationId}/$id/" "gradle/privacy/$flavor.txt" | LC_ALL=C sort) <(echo "$permissions") >&2 \
        || die "$apk does not ask for exactly the permissions in gradle/privacy/$flavor.txt"

    echo "--- native libraries"
    scripts/check-apk-libs.sh "$apk"
    apks+=("$apk")
    fingerprints+=("$cert_sha256")
done
[[ ${fingerprints[0]} == "${fingerprints[1]}" ]] || die "the two APKs are signed with different keys"
if [[ -f $pin ]]; then
    [[ ${fingerprints[0]} == "$(<"$pin")" ]] || die "signed with ${fingerprints[0]}, and $pin says $(<"$pin")"
else
    echo "${fingerprints[0]}" > "$pin"
    echo "First release: wrote the fingerprint to $pin. Commit it before publishing." >&2
fi
(cd dist && sha256sum "${apks[@]#dist/}" > SHA256SUMS)

# 6. Fingerprint.
echo
for apk in "${apks[@]}"; do echo "APK: $apk ($(stat -c %s "$apk") bytes)"; done
cat dist/SHA256SUMS
echo "Signing cert SHA-256: ${fingerprints[0]}"

# 7. Publish.
if (( publish )); then
    flags=()
    (( major < 1 )) && flags+=(--prerelease)
    git tag -a "$tag" -m "Cardo $version"
    git push origin "$tag"
    gh release create "$tag" "${apks[@]}" dist/SHA256SUMS \
        --title "Cardo $version" --notes-file "$notes" "${flags[@]}"
else
    echo
    echo "Dry run complete: nothing tagged, pushed or published. Re-run with --publish to release."
fi
