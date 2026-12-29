#!/usr/bin/env bash
# Verification driver for the DuckDuckGo Android app. Picks the device(s) to verify on, builds and installs
# this checkout, drives the app with the android CLI and adb, acts inside WebViews through DevTools, and
# captures screenshots and video.
set -euo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
die() { echo "verify: $*" >&2; exit 1; }

# The platform defaults come before adb on PATH: a PATH adb can be a standalone platform-tools without the emulator.
find_sdk() {
  local d adb
  adb="$(command -v adb || true)"
  for d in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" \
    "$(sed -n 's/^sdk\.dir=//p' "$REPO/local.properties" 2>/dev/null | tail -1)" \
    "$HOME/Android/Sdk" "$HOME/Library/Android/sdk" "${adb:+$(dirname "$(dirname "$adb")")}"; do
    [[ -n "$d" && -x "$d/platform-tools/adb" ]] && { echo "$d"; return; }
  done
  die "no Android SDK found: set ANDROID_HOME (tried ANDROID_HOME, ANDROID_SDK_ROOT, sdk.dir in local.properties, ~/Android/Sdk, ~/Library/Android/sdk and adb on PATH)"
}
SDK="$(find_sdk)" || exit 1
# Worktrees this tool builds in (base, staging) may have no local.properties; Gradle finds the SDK from this.
export ANDROID_HOME="$SDK"
ADB="$SDK/platform-tools/adb"
EMULATOR="$SDK/emulator/emulator"
export PATH="$HOME/.local/bin:$SDK/platform-tools:$PATH"

# Only build and the probe need a JDK, and the build needs 21 for the Metro compiler plugin.
use_jdk21() {
  local h
  if [[ -n "${JAVA_HOME_21:-}" ]]; then h="$JAVA_HOME_21"
  else
    for h in "${JAVA_HOME:-}" /usr/lib/jvm/*21* \
      "$( [[ -x /usr/libexec/java_home ]] && /usr/libexec/java_home -v 21 2>/dev/null || true)" \
      /opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home ""; do
      [[ -n "$h" && -x "$h/bin/java" ]] && "$h/bin/java" -version 2>&1 | grep -q 'version "21[".]' && break
    done
    [[ -n "$h" ]] || die "no JDK 21 found: set JAVA_HOME_21 (tried JAVA_HOME, /usr/lib/jvm/*21*, /usr/libexec/java_home -v 21 and Homebrew openjdk@21)"
  fi
  export JAVA_HOME="$h" PATH="$h/bin:$PATH"
}

SHA256=(sha256sum); command -v sha256sum >/dev/null || SHA256=(shasum -a 256)

DEBUG_PKG="com.duckduckgo.mobile.android.debug"
# The subscriptions staging build (build --staging) is a separate app: Play Console knows it by this id.
STAGING_PKG="com.duckduckgo.dev.android"
APK_DIR="$REPO/app/build/outputs/apk/internal/debug"
VERIFY_ROOT="$REPO/build/verify"
STATE="$VERIFY_ROOT/state"
EVIDENCE_ROOT="${VERIFY_EVIDENCE_ROOT:-$HOME/.cache/ddg-verify-android/evidence}"

VERIFY_AVD="ddg_verify_api34"
SETTLED_MARKER="$HOME/.android/avd/$VERIFY_AVD.avd/verify-settled"
SETTLE_SECS="${SETTLE_SECS:-240}"
VERIFY_EMULATOR_PIN="${VERIFY_EMULATOR_PIN:-}"
if [[ "$(uname -m)" == x86_64 ]]; then VERIFY_ABI=x86_64 VERIFY_ARCH=x86_64; else VERIFY_ABI=arm64-v8a VERIFY_ARCH=arm64; fi
VERIFY_IMAGE="system-images/android-34/google_apis_playstore/$VERIFY_ABI/"

online_serials() { "$ADB" devices | awk 'NR > 1 && $2 == "device" { print $1 }'; }
user_avds() { "$EMULATOR" -list-avds 2>/dev/null | grep -v "^$VERIFY_AVD$" || true; }
selected() { [[ -f "$STATE/devices" ]] && cat "$STATE/devices" || true; }
dstate() { local d="$STATE/dev/$1"; mkdir -p "$d"; echo "$d"; }
owned() { [[ -f "$STATE/dev/$1/pid" ]]; }
label() {
  local s="$1" name
  if [[ "$s" == emulator-* ]]; then name="$("$ADB" -s "$s" emu avd name 2>/dev/null | head -1 | tr -d '\r')"
  else name="$("$ADB" -s "$s" shell getprop ro.product.model 2>/dev/null | tr -d '\r')"; fi
  echo "${name:-$s}"
}

new_run() { mkdir -p "$STATE"; [[ -f "$STATE/run" ]] || date +%Y%m%d-%H%M%S > "$STATE/run"; }
run_id() { [[ -f "$STATE/run" ]] || die "no active run; run: verify.sh devices"; cat "$STATE/run"; }

select_devices() {
  new_run
  printf '%s\n' "$@" > "$STATE/devices"
  local s; for s in "$@"; do echo "selected $s ($(label "$s"))"; done
}

# The device commands act on: VERIFY_SERIAL (set by `each` and `on`), else the first selected device.
# With nothing selected, a single attached device is selected automatically; anything else needs a choice.
serial() {
  if [[ -n "${VERIFY_SERIAL:-}" ]]; then echo "$VERIFY_SERIAL"; return; fi
  local first; first="$(selected | head -1)"
  if [[ -n "$first" ]]; then echo "$first"; return; fi
  local online; online="$(online_serials)"
  case "$(printf '%s' "$online" | grep -c . || true)" in
    1) select_devices "$online" >&2; echo "$online" ;;
    0) die "no device attached; run: verify.sh devices, then boot one of the listed AVDs" ;;
    *) die "several devices attached; run: verify.sh devices, then verify.sh use <serial>..." ;;
  esac
}

# prove.py points VERIFY_PROOF_DIR at its attempt folder, so a proof's captures never mix with another run's. Only a
# proof writes into a caller's evidence directory: captures driven by hand stay in the cache, so they can't be uploaded
# as a PR's evidence.
evidence_dir() {
  if [[ -n "${VERIFY_PROOF_DIR:-}" ]]; then mkdir -p "$VERIFY_PROOF_DIR"; echo "$VERIFY_PROOF_DIR"; return; fi
  [[ -z "${VERIFY_EVIDENCE_DIR:-}" ]] || echo "verify.sh: VERIFY_EVIDENCE_DIR ignored: captures driven by hand are for exploring, not a PR's evidence, so they stay in $EVIDENCE_ROOT. A PR's evidence is a proof: prove.py compare <proof> --evidence-dir <dir>" >&2
  local s; s="$(serial)"
  local d="$EVIDENCE_ROOT/$(run_id)/$(label "$s" | LC_ALL=C tr -c 'A-Za-z0-9._\n-' '_')"
  mkdir -p "$d"; echo "$d"
}
# prove.py sets VERIFY_UI_LOG to the run's ui.log, so a failed run shows every device command and its exit code.
uilog() { [[ -z "${VERIFY_UI_LOG:-}" ]] || printf '  %s -> %s\n' "$1" "$2" >> "$VERIFY_UI_LOG"; }
# The android CLI reports usage and crashes to Google on every run unless told not to, and has no global switch.
# Every call goes through here; doctor fails on one that doesn't (bare_android_calls).
# The log leaves out --device <serial>, as a() does: on a phone that is the hardware serial, and ui.log is published.
acli() {
  local rc=0; android --no-metrics "$@" || rc=$?
  uilog "android --no-metrics $(sed -E 's/ ?--device [^ ]+//' <<<"$*")" "$rc"; return "$rc"
}
# Lines in this skill that run the android CLI without acli or `$V android`: a backticked subcommand with arguments
# (a bare `android layout` is the command's name in prose), a subcommand where a shell command starts, or the CLI
# named as a subprocess argument.
bare_android_calls() {
  local sub="android (create|describe|docs|emulator|help|info|init|layout|run|screen|sdk|skills|studio|update)"
  local call="\`$sub [^\`]|(^|;|&&|\||[\$][(])[[:space:]]*$sub( |$)|[\"']android[\"'] *,"
  (cd "$HERE" && grep -rnE "$call" . --include='*.sh' --include='*.py' --include='*.mjs' --include='*.md') \
    | sed -E 's/(\$V|verify\.sh) android /\1 <wrapped> /g' | grep -E "${call/(^|/(^[^:]+:[0-9]+:|}" || true
}
# The app under test on the device: the one verify.sh last installed there (debug or staging), else the debug app.
pkg() {
  [[ -n "${VERIFY_PKG:-}" ]] && { echo "$VERIFY_PKG"; return; }
  local rec="$STATE/dev/$(serial)/installed.json" p=""
  [[ -f "$rec" ]] && p="$(jq -r '.pkg // empty' "$rec")"
  echo "${p:-$DEBUG_PKG}"
}
a() { local rc=0; "$ADB" -s "$(serial)" "$@" || rc=$?; uilog "adb $*" "$rc"; return "$rc"; }

# adb's own reason decides the advice: only a signing mismatch needs the user, since uninstalling deletes their data.
adb_install() {
  local out reason
  out="$(a install -r -d -t "$1" 2>&1)" && return 0
  reason="$(grep -o 'INSTALL_[A-Z_]*' <<<"$out" | head -1 || true)"
  case "$reason" in
    INSTALL_FAILED_UPDATE_INCOMPATIBLE) die "install failed ($reason): an internal build signed with another key is installed, and uninstalling it deletes the user's app data, so ask" ;;
    INSTALL_FAILED_INSUFFICIENT_STORAGE) die "install failed ($reason): the device is out of space; free some or pick another device" ;;
    *) die "install failed: $(grep -v '^[[:space:]]*$' <<<"$out" | tail -1 || true)" ;;
  esac
}

cmd_devices() {
  local s sel; sel="$(selected)"
  echo "attached:"
  local any=0
  for s in $(online_serials); do
    any=1
    local app="no app" apps=()
    "$ADB" -s "$s" shell pm path "$DEBUG_PKG" >/dev/null 2>&1 && apps+=("internal")
    "$ADB" -s "$s" shell pm path "$STAGING_PKG" >/dev/null 2>&1 && apps+=("staging")
    (( ${#apps[@]} )) && app="$(IFS=+; echo "${apps[*]}") app installed"
    printf '  %-16s %-22s %-22s %s%s\n' "$s" "$(label "$s")" "$app" \
      "$( [[ "$s" == emulator-* ]] && echo emulator || echo physical)" \
      "$(grep -qx "$s" <<<"$sel" && echo ", selected" || true)"
  done
  (( any )) || echo "  none"
  echo "AVDs on this machine:"
  "$EMULATOR" -list-avds 2>/dev/null | sed 's/^/  /' | grep . || echo "  none"
}

cmd_use() {
  (( $# )) || die "usage: verify.sh use <serial>..."
  local s online; online="$(online_serials)"
  for s in "$@"; do grep -qx "$s" <<<"$online" || die "$s is not attached and online"; done
  select_devices "$@"
}

# Runs a verify.sh command on one selected device, or on every selected device in turn.
cmd_on() { local s="${1:?usage: verify.sh on <serial> <command>...}"; shift; VERIFY_SERIAL="$s" "$0" "$@"; }
cmd_each() {
  (( $# )) || die "usage: verify.sh each <command>..."
  local s rc=0
  for s in $(selected); do echo "== $s ($(label "$s"))"; VERIFY_SERIAL="$s" "$0" "$@" || rc=1; done
  return "$rc"
}

# The fallback emulator, created only when the user has no AVDs of their own.
ensure_verify_avd() {
  local dir="$HOME/.android/avd/$VERIFY_AVD.avd"
  [[ -f "$dir/config.ini" ]] && return
  [[ -d "$SDK/$VERIFY_IMAGE" ]] || die "missing $VERIFY_IMAGE; install it with the SDK Manager"
  mkdir -p "$dir"
  cat > "$dir/config.ini" <<EOF
AvdId=$VERIFY_AVD
avd.ini.displayname=DDG verify API 34
abi.type=$VERIFY_ABI
hw.cpu.arch=$VERIFY_ARCH
image.sysdir.1=$VERIFY_IMAGE
tag.id=google_apis_playstore
PlayStore.enabled=true
hw.device.name=pixel_7
hw.lcd.width=1080
hw.lcd.height=2400
hw.lcd.density=420
hw.ramSize=4096
hw.keyboard=yes
hw.gpu.enabled=yes
hw.gpu.mode=auto
disk.dataPartition.size=8G
EOF
  printf 'avd.ini.encoding=UTF-8\npath=%s\npath.rel=avd/%s.avd\ntarget=android-34\n' "$dir" "$VERIFY_AVD" \
    > "$HOME/.android/avd/$VERIFY_AVD.ini"
  echo "created AVD $VERIFY_AVD"
}

# boot <avd>: starts one of the user's AVDs (ask them first) without saving over its snapshot.
# boot with no AVD: only when the user has none, creates and starts the fallback ddg_verify_api34.
cmd_boot() {
  local avd="${1:-}"
  if [[ -z "$avd" ]]; then
    [[ -z "$(user_avds)" ]] || die "this machine has AVDs; ask the user which to start, then: verify.sh boot <avd>
$(user_avds | sed 's/^/  /')"
    ensure_verify_avd
    avd="$VERIFY_AVD"
  fi
  "$EMULATOR" -list-avds | grep -qx "$avd" || die "no AVD named $avd"
  local port=5580 boot_args fresh_base=0
  while "$ADB" devices | grep -q "emulator-$port"; do port=$((port + 2)); done
  if [[ "$avd" == "$VERIFY_AVD" ]]; then
    # A wiped Play Store image restarts Google Play services for minutes after boot and kills apps that
    # use its providers. So the first boot settles once; later boots cold-boot that settled disk.
    if [[ -f "$SETTLED_MARKER" ]]; then boot_args=(-no-snapshot-load -no-snapshot-save)
    else boot_args=(-wipe-data -no-snapshot-load -no-snapshot-save); fresh_base=1; fi
  else
    boot_args=(-no-snapshot-save)
  fi
  local s="emulator-$port" d
  d="$(dstate "$s")"
  "$EMULATOR" -avd "$avd" "${boot_args[@]}" -no-audio -no-boot-anim -port "$port" > "$d/emulator.log" 2>&1 &
  echo $! > "$d/pid"
  echo "booting $avd as $s (pid $(cat "$d/pid"))"
  "$ADB" -s "$s" wait-for-device
  local booted=0
  for _ in $(seq 1 150); do
    [[ "$("$ADB" -s "$s" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == "1" ]] && { booted=1; break; }
    sleep 2
  done
  (( booted )) || die "$s did not finish booting; see $d/emulator.log"
  if (( fresh_base )); then
    echo "first boot: settling Google Play services for ${SETTLE_SECS}s"
    sleep "$SETTLE_SECS"
    touch "$SETTLED_MARKER"
  fi
  new_run
  grep -qx "$s" <<<"$(selected)" || echo "$s" >> "$STATE/devices"
  VERIFY_SERIAL="$s" ensure_unlocked
  echo "ready: $s"
}

# A user's AVD can have a lock-screen PIN. Until someone enters it, the app can't start ("Activity class ... does
# not exist"), and swipes don't help. Type a PIN only when VERIFY_EMULATOR_PIN is set: a guessed PIN that is wrong
# counts as a failed attempt, and the user knows their own PIN.
# Read it whole first: grep -q on the live pipe can make dumpsys fail with SIGPIPE under pipefail.
keyguard_up() { local dump; dump="$(a shell dumpsys window)"; [[ "$dump" == *isKeyguardShowing=true* ]]; }
# Right after a cold boot, unlocking takes several seconds, so wait for the lock screen to go rather than sleep.
keyguard_gone() { local end=$((SECONDS + $1)); while (( SECONDS < end )); do keyguard_up || return 0; sleep 1; done; return 1; }
ensure_unlocked() {
  keyguard_up || return 0
  a shell input keyevent KEYCODE_WAKEUP
  a shell wm dismiss-keyguard   # enough for a lock screen without a PIN; with one, it opens the PIN pad
  keyguard_gone 2 && { echo "unlocked $(serial)"; return 0; }
  if [[ "$(serial)" == emulator-* && -n "$VERIFY_EMULATOR_PIN" ]]; then
    local rc=0   # not a(): it logs the full command, and ui.log is published
    "$ADB" -s "$(serial)" shell input text "$VERIFY_EMULATOR_PIN" || rc=$?
    uilog "adb shell input text <VERIFY_EMULATOR_PIN>" "$rc"
    a shell input keyevent KEYCODE_ENTER
    keyguard_gone 15 && { echo "unlocked $(serial) with VERIFY_EMULATOR_PIN"; return 0; }
    die "$(serial) is locked and VERIFY_EMULATOR_PIN didn't open it: ask the user to unlock it in the emulator window (or fix VERIFY_EMULATOR_PIN), then run the command again"
  fi
  [[ "$(serial)" == emulator-* ]] && die "$(serial) is locked: ask the user to unlock it in the emulator window, or to set VERIFY_EMULATOR_PIN, then run the command again"
  die "$(serial) is locked: ask the user to unlock the phone, then run the command again"
}

# --- Build identity, the way Android PR #10551 does it ------------------------------------------
# A build records the source it came from (the committed tree plus every uncommitted change, outside the
# agent tooling folders, so editing this skill does not make a build stale) and the APK's sha256. install refuses a
# stale build and checks the hash on the device; doctor refuses an app this tool did not install.

BUILDS="$VERIFY_ROOT/builds"
# The autofill bundle Gradle packages (app/build.gradle). Its files are committed, so the fingerprint covers them,
# and ddg-workflow's use-local-autofill copies a local dist/ over them, recording where from in .local-autofill.json.
AUTOFILL_PKG="$REPO/node_modules/@duckduckgo/autofill"

source_fingerprint() {
  python3 -I - "$REPO" <<'PY'
import hashlib, json, subprocess, sys
repo = sys.argv[1]
git = ["git", "-C", repo]
run = lambda *a: subprocess.run(git + list(a), check=True, capture_output=True).stdout
head = run("rev-parse", "HEAD").decode().strip()
# Top-level tree entries hash everything below them, so this covers the whole tree outside .claude.
# Agent tooling (.claude, .agents, .codex) is not app source: changing it must not make a build stale.
TOOLING = (".claude", ".agents", ".codex")
EXCLUDE = [f":(exclude){t}" for t in TOOLING]
tree = [l for l in run("ls-tree", "HEAD").decode().splitlines() if l.split("\t", 1)[1] not in TOOLING]
h = hashlib.sha256("\n".join(tree).encode())
h.update(run("diff", "HEAD", "--binary", "--", ".", *EXCLUDE))
for name in sorted(n for n in run("ls-files", "-z", "--others", "--exclude-standard", "--", ".", *EXCLUDE).decode().split("\0") if n):
    h.update(name.encode())
    h.update(hashlib.sha256(open(f"{repo}/{name}", "rb").read()).hexdigest().encode())
dirty = bool(run("status", "--porcelain", "--", ".", *EXCLUDE).strip())
print(json.dumps({"head": head, "dirty": dirty, "fingerprint": h.hexdigest()}))
PY
}

file_sha256() { "${SHA256[@]}" "$1" | cut -d' ' -f1; }
installed_sha256() {
  local path; path="$(a shell pm path "${1:-$(pkg)}" 2>/dev/null | tr -d '\r' | sed -n 's/^package://p' | head -1 || true)"
  [[ -n "$path" ]] && a shell sha256sum "$path" | tr -d '\r' | cut -d' ' -f1
}
# Assembles the internal debug app in checkout $1 and prints the APK it produced. The auth properties
# (app/build.gradle) let automation open Passwords and Sync without the device's screen lock.
assemble() {
  local root="$1" newest
  echo "building :app:assembleInternalDebug in $root ..." >&2
  (cd "$root" && ./gradlew -q :app:assembleInternalDebug \
    -Pautofill-disable-auth-requirement -Psync-disable-auth-requirement -Pforce-default-variant >&2) || die "build failed"
  # The file name carries the version, so APKs of earlier versions stay in the folder: the newest is this build.
  newest="$(ls -t "$root/app/build/outputs/apk/internal/debug"/*.apk 2>/dev/null | head -1)"
  [[ -n "$newest" ]] || die "the build produced no internalDebug APK"
  echo "$newest"
}
cmd_build() {
  use_jdk21
  if [[ "${1:-}" == "--base" ]]; then
    local ref="${2:?usage: verify.sh build --base <ref> [--staging <patch>], e.g. origin/develop}"
    [[ "${3:-}" == "--staging" ]] && { cmd_build_base "$ref" "${4:?usage: verify.sh build --base <ref> --staging <patch>}"; return; }
    cmd_build_base "$ref"; return
  fi
  [[ "${1:-}" == "--staging" ]] && { shift; cmd_build_staging "${1:?usage: verify.sh build --staging <subscriptions staging patch> [--with <extra.patch>]...}" "${@:2}"; return; }
  local source newest kept digest autofill
  source="$(source_fingerprint)"
  newest="$(assemble "$REPO")"
  autofill="$(apk_autofill "$newest")"
  digest="$(file_sha256 "$newest")"; mkdir -p "$BUILDS"; kept="$BUILDS/${digest:0:16}.apk"
  cp "$newest" "$kept"
  python3 -I -c 'import json,sys; r=json.loads(sys.argv[1]); r.update(apk=sys.argv[2], sha256=sys.argv[3], built_at=sys.argv[4], autofill=json.loads(sys.argv[5])); print(json.dumps(r))' \
    "$source" "$kept" "$digest" "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$autofill" > "$BUILDS/build.json"
  echo "built ${digest:0:16} from $(git -C "$REPO" rev-parse --short HEAD)$(grep -q '"dirty": true' "$BUILDS/build.json" && echo ' (with uncommitted changes)')"
  jq -r '.autofill | "autofill.js \(.sha256[0:16]) from \(.source)"' "$BUILDS/build.json"
}
# The autofill bundle an APK carries, as {sha256, source}. Gradle puts autofill.js at the APK's root, and it must be
# the node_modules copy: the committed release, or a local dist/ that use-local-autofill copied in.
apk_autofill() {
  local apk="$1" want got local_rec src
  local_rec="$AUTOFILL_PKG/.local-autofill.json"
  [[ -f "$AUTOFILL_PKG/dist/autofill.js" ]] || die "no $AUTOFILL_PKG/dist/autofill.js: git restore it, or run use-local-autofill again"
  want="$(file_sha256 "$AUTOFILL_PKG/dist/autofill.js")"
  got="$(unzip -p "$apk" autofill.js | "${SHA256[@]}" | cut -d' ' -f1)" || die "the APK has no autofill.js at its root"
  [[ "$got" == "$want" ]] || die "the APK's autofill.js (${got:0:16}) isn't $AUTOFILL_PKG/dist/autofill.js (${want:0:16}): run ./gradlew clean and build again"
  if [[ -f "$local_rec" ]]; then
    [[ "$(jq -r .sha256 "$local_rec")" == "$want" ]] || die "dist/autofill.js changed since use-local-autofill copied it: run use-local-autofill again"
    src="$(jq -r '"local \(.source)@\(.head)\(if .dirty then "+dirty" else "" end)"' "$local_rec")"
  else
    src="pinned $(jq -r '.dependencies["@duckduckgo/autofill"] // "unknown" | sub(".*#"; "")' "$REPO/package.json")"
    [[ -z "$(git -C "$REPO" status --porcelain -- "$AUTOFILL_PKG")" ]] || src+=" + uncommitted changes"
  fi
  jq -nc --arg sha256 "$got" --arg source "$src" '{sha256: $sha256, source: $source}'
}
# The "before" side of a comparison: builds <ref> in a worktree this tool owns. The worktree is moved
# between base commits so later base builds are incremental, and APKs are kept per commit.
# With a staging patch (build --base <ref> --staging <patch>) it builds the base's subscriptions staging app instead,
# for comparing a change as a subscriber; that build has its own worktree, APK and record.
cmd_build_base() {
  local ref="$1" patch="${2:-}" sha tree kept digest record patch_sha=""
  sha="$(git -C "$REPO" rev-parse --verify "$ref^{commit}")" || die "unknown ref $ref (git fetch first for the latest)"
  tree="$VERIFY_ROOT/base-worktree"; kept="$BUILDS/base-${sha:0:12}.apk"; record="$BUILDS/base.json"; mkdir -p "$BUILDS"
  if [[ -n "$patch" ]]; then
    [[ -f "$patch" ]] || die "no patch at $patch"
    patch="$(cd "$(dirname "$patch")" && pwd)/$(basename "$patch")"; patch_sha="$(file_sha256 "$patch")"
    tree="$VERIFY_ROOT/staging-base-worktree"; kept="$BUILDS/base-staging-${sha:0:12}-${patch_sha:0:8}.apk"
    record="$BUILDS/base-staging.json"
  fi
  if [[ ! -f "$kept" ]]; then
    if [[ -e "$tree/.git" ]]; then
      # Nobody edits this worktree, so forcing the checkout and cleaning it can't lose work.
      git -C "$tree" checkout -q --detach --force "$sha"
      git -C "$tree" clean -fdq
    else
      git -C "$REPO" worktree add -q --detach "$tree" "$sha"
    fi
    git -C "$tree" submodule update -q --init --recursive
    [[ -f "$REPO/local.properties" ]] && cp "$REPO/local.properties" "$tree/local.properties"
    if [[ -n "$patch" ]]; then
      git -C "$tree" apply --whitespace=nowarn "$patch" \
        || die "the staging patch doesn't apply to $ref (${sha:0:10}); pick a base the patch fits, or a newer patch"
      grep -q "applicationId \"$STAGING_PKG\"" "$tree/app/build.gradle" || die "the patch didn't set applicationId $STAGING_PKG"
    fi
    cp "$(assemble "$tree")" "$kept"
  fi
  digest="$(file_sha256 "$kept")"
  jq -n --arg base "$ref" --arg head "$sha" --arg apk "$kept" --arg sha256 "$digest" \
    --arg at "$(date -u +%Y-%m-%dT%H:%M:%SZ)" --arg patch "$patch_sha" --arg name "$(basename "${patch:-none}")" --arg pkg "$STAGING_PKG" \
    '{base: $base, head: $head, apk: $apk, sha256: $sha256, built_at: $at}
     + (if $patch != "" then {pkg: $pkg, staging_patch: $patch, staging_patch_name: $name} else {} end)' \
    | jq --argjson src "$( [[ -n "$patch" ]] && patch_source "$patch" || echo null)" 'if .staging_patch then . + {staging_patch_source: $src} else . end' > "$record"
  echo "built base $ref (${sha:0:10})$([[ -n "$patch" ]] && echo " subscriptions staging") as ${digest:0:16}"
}
# The subscriptions staging app: this checkout's source (uncommitted changes included) plus the staging patch from
# Asana task 1210448620621729, built in a worktree this tool owns so the patch never touches the user's checkout.
# The patch changes the applicationId to com.duckduckgo.dev.android, so it installs beside the debug app.
cmd_build_staging() {
  local patch="$1" tree source sha digest kept rel extras=() e; shift
  # --with <patch>: a verification-only change on top (kept outside the repo, e.g. fake-entitlements.patch). The build record
  # names it, so the evidence never reads as a plain staging build.
  while (( $# )); do
    [[ "$1" == "--with" && -f "${2:-}" ]] || die "usage: verify.sh build --staging <patch> [--with <extra.patch>]..."
    extras+=("$(cd "$(dirname "$2")" && pwd)/$(basename "$2")"); shift 2
  done
  [[ -f "$patch" ]] || die "no patch at $patch (download the pinned one from https://app.asana.com/1/137249556945/project/1200163258163052/task/1210448620621729)"
  patch="$(cd "$(dirname "$patch")" && pwd)/$(basename "$patch")"
  source="$(source_fingerprint)"; sha="$(jq -r .head <<<"$source")"
  tree="$VERIFY_ROOT/staging-worktree"; mkdir -p "$BUILDS"
  if [[ -e "$tree/.git" ]]; then
    # Nobody edits this worktree, so forcing it back to a clean HEAD can't lose work. Ignored files
    # (build outputs) stay, so later staging builds are incremental.
    git -C "$tree" checkout -q --detach --force "$sha"
    git -C "$tree" clean -fdq
  else
    git -C "$REPO" worktree add -q --detach "$tree" "$sha"
  fi
  git -C "$tree" submodule update -q --init --recursive
  [[ -f "$REPO/local.properties" ]] && cp "$REPO/local.properties" "$tree/local.properties"
  # Carry the checkout's uncommitted and untracked changes over, outside the agent tooling folders.
  local ex=(":(exclude).claude" ":(exclude).agents" ":(exclude).codex")
  git -C "$REPO" diff HEAD --binary -- . "${ex[@]}" > "$tree.local.diff"
  [[ -s "$tree.local.diff" ]] && { git -C "$tree" apply --whitespace=nowarn "$tree.local.diff" || die "couldn't carry the checkout's uncommitted changes into $tree"; }
  rm -f "$tree.local.diff"
  while IFS= read -r -d '' rel; do mkdir -p "$tree/$(dirname "$rel")"; cp "$REPO/$rel" "$tree/$rel"; done \
    < <(git -C "$REPO" ls-files -z --others --exclude-standard -- . "${ex[@]}")
  git -C "$tree" apply --whitespace=nowarn "$patch" \
    || die "the staging patch doesn't apply to $(git -C "$REPO" rev-parse --short HEAD); make one that fits with: P=\$(verify.sh staging-patch refresh \"$patch\")"
  grep -q "applicationId \"$STAGING_PKG\"" "$tree/app/build.gradle" \
    || die "the patch didn't set applicationId $STAGING_PKG; it isn't the subscriptions staging patch this tool expects"
  for e in ${extras[@]+"${extras[@]}"}; do git -C "$tree" apply --whitespace=nowarn "$e" || die "$(basename "$e") doesn't apply on top of the staging patch"; done
  kept="$(assemble "$tree")"
  digest="$(file_sha256 "$kept")"; cp "$kept" "$BUILDS/staging-${digest:0:16}.apk"
  python3 -I -c 'import json,sys; r=json.loads(sys.argv[1]); r.update(apk=sys.argv[2], sha256=sys.argv[3], built_at=sys.argv[4], pkg=sys.argv[5], staging_patch=sys.argv[6], staging_patch_name=sys.argv[7]); print(json.dumps(r))' \
    "$source" "$BUILDS/staging-${digest:0:16}.apk" "$digest" "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$STAGING_PKG" \
    "$(file_sha256 "$patch")" "$(basename "$patch")" | jq --argjson src "$(patch_source "$patch")" \
    --argjson extra "$(for e in ${extras[@]+"${extras[@]}"}; do basename "$e"; done | jq -R . | jq -s .)" \
    '. + {staging_patch_source: $src} + (if ($extra | length) > 0 then {extra_patches: $extra} else {} end)' > "$BUILDS/staging.json"
  echo "built subscriptions staging ${digest:0:16} ($STAGING_PKG) from $(git -C "$REPO" rev-parse --short HEAD) + $(basename "$patch")$(for e in ${extras[@]+"${extras[@]}"}; do printf ' + %s' "$(basename "$e")"; done)"
}
cmd_install() {
  local record apk want s; record="$BUILDS/build.json"
  [[ "${1:-}" == "--apk" ]] && { cmd_install_apk "${2:?usage: verify.sh install --apk <path>}"; return; }
  if [[ "${1:-}" == "--base" && "${2:-}" == "--staging" ]]; then
    record="$BUILDS/base-staging.json"
    [[ -f "$record" ]] || die "no staging base build: run verify.sh build --base <ref> --staging <patch>"
  elif [[ "${1:-}" == "--base" ]]; then
    record="$BUILDS/base.json"
    [[ -f "$record" ]] || die "no base build: run verify.sh build --base <ref>"
  elif [[ "${1:-}" == "--staging" ]]; then
    record="$BUILDS/staging.json"
    [[ -f "$record" ]] || die "no staging build: run verify.sh build --staging <patch>"
    [[ "$(jq -r .fingerprint "$record")" == "$(source_fingerprint | jq -r .fingerprint)" ]] || die "stale staging build: the source changed since verify.sh build --staging; build again"
  else
    [[ -f "$record" ]] || die "no recorded build: run verify.sh build"
    [[ "$(jq -r .fingerprint "$record")" == "$(source_fingerprint | jq -r .fingerprint)" ]] || die "stale build: the source changed since verify.sh build; build again"
  fi
  apk="$(jq -r .apk "$record")"; want="$(jq -r .sha256 "$record")"; s="$(serial)"
  export VERIFY_PKG; VERIFY_PKG="$(jq -r --arg d "$DEBUG_PKG" '.pkg // $d' "$record")"
  adb_install "$apk"
  [[ "$(installed_sha256)" == "$want" ]] || die "the installed APK doesn't match the one just installed"
  jq --arg serial "$s" --arg pkg "$VERIFY_PKG" --arg at "$(date -u +%Y-%m-%dT%H:%M:%SZ)" '. + {serial: $serial, pkg: $pkg, installed_at: $at}' "$record" > "$(dstate "$s")/installed.json"
  a shell am force-stop "$(pkg)"
  echo "installed ${want:0:16}$(jq -r 'if .base then " (base \(.base), \(.head[0:10])\(if .staging_patch then ", subscriptions staging" else "" end))" elif .staging_patch then " (subscriptions staging, \(.pkg))" else "" end' "$record") on $s"
}
# An APK this tool didn't build, such as one from CI. Its record has the hash and no source, so doctor and the
# evidence say the app under test isn't a build of this checkout.
cmd_install_apk() {
  local apk="$1" digest s
  [[ -f "$apk" ]] || die "no APK at $apk"
  apk="$(cd "$(dirname "$apk")" && pwd)/$(basename "$apk")"
  digest="$(file_sha256 "$apk")"; s="$(serial)"
  export VERIFY_PKG="$DEBUG_PKG"
  adb_install "$apk"
  [[ "$(installed_sha256)" == "$digest" ]] || die "the installed $(pkg) isn't this APK: it must be an internal debug build ($(pkg))"
  jq -n --arg apk "$apk" --arg sha256 "$digest" --arg serial "$s" --arg at "$(date -u +%Y-%m-%dT%H:%M:%SZ)" \
    '{external: true, apk: $apk, sha256: $sha256, serial: $serial, installed_at: $at}' > "$(dstate "$s")/installed.json"
  a shell am force-stop "$(pkg)"
  echo "installed external APK ${digest:0:16} on $s: not a build of this source, and the evidence says so"
}

# Read-only: the device, the toolchain, and that the app on it is the build of the current source this tool installed.
cmd_doctor() {
  local ok=1 s rec locale cli_version bare; s="$(serial)"
  if "$ADB" devices | grep -q "^$s[[:space:]]*device"; then
    echo "PASS $s online ($(label "$s"))"
    # Proofs and recipes select by English UI text; on another language they would fail checks the app passes.
    locale="$(a shell getprop persist.sys.locale 2>/dev/null | tr -d '\r' || true)"
    [[ -n "$locale" ]] || locale="$(a shell getprop ro.product.locale 2>/dev/null | tr -d '\r' || true)"
    [[ -n "$locale" ]] || locale="$(a shell getprop persist.sys.language 2>/dev/null | tr -d '\r' || true)"
    case "$locale" in
      "") echo "INFO device language unknown (no locale property set); proofs assume English" ;;
      en|en-*|en_*) echo "PASS device language $locale" ;;
      *) echo "FAIL device language is $locale: proofs and recipes match English UI text, so set the device language to English"; ok=0 ;;
    esac
    if keyguard_up; then echo "WARN $s shows its lock screen: launch and reset try to unlock it (with VERIFY_EMULATOR_PIN on an emulator, if set)"
    else echo "PASS $s unlocked"; fi
  else echo "FAIL $s not online"; ok=0; fi
  if owned "$s"; then
    kill -0 "$(cat "$STATE/dev/$s/pid")" 2>/dev/null && echo "INFO emulator started by this run" || { echo "FAIL emulator process gone"; ok=0; }
  else echo "INFO user's device: no reset, uninstall or data clearing without asking"
       echo "INFO user's device: screenshots and video can show notifications; turn on Do Not Disturb before a run you publish"; fi
  # The SDK's old tools/android also answers to `android` but has no layout command, so check it reports a version.
  if ! command -v android >/dev/null; then echo "FAIL android CLI not on PATH"; ok=0
  elif cli_version="$(acli --version 2>/dev/null | grep -Eo '^[0-9]+\.[0-9]+[0-9.]*' | head -1)" && [[ -n "$cli_version" ]]; then
    echo "PASS android CLI $cli_version for driving"
  else echo "FAIL $(command -v android) is not the Android CLI (likely the SDK's old tools/android): put the Android CLI first on PATH"; ok=0; fi
  bare="$(bare_android_calls)"
  if [[ -z "$bare" ]]; then echo "PASS every android CLI call in verify-android passes --no-metrics"
  else echo "FAIL android CLI called without --no-metrics; use acli in scripts, \$V android in docs:"; sed 's/^/  /' <<<"$bare"; ok=0; fi
  command -v node >/dev/null && echo "PASS node $(node --version) for web commands" || { echo "FAIL node not on PATH"; ok=0; }
  echo "INFO worktree $(git -C "$REPO" rev-parse --abbrev-ref HEAD)@$(git -C "$REPO" rev-parse --short HEAD), dirty files: $(git -C "$REPO" status --porcelain | wc -l | tr -d ' ')"
  echo "INFO evidence -> $(evidence_dir)"
  rec="$(dstate "$s")/installed.json"
  if [[ ! -f "$rec" ]]; then echo "FAIL nothing installed by verify.sh on this device: run verify.sh build, then verify.sh install"; ok=0
  elif [[ "$(installed_sha256)" != "$(jq -r .sha256 "$rec")" ]]; then echo "FAIL the app on the device isn't the APK verify.sh installed; install again"; ok=0
  elif [[ "$(jq -r '.external // false' "$rec")" == "true" ]]; then echo "PASS installed app is an external APK ($(jq -r '.sha256[0:16]' "$rec")), not a build of this source: the evidence marks it external"
  elif [[ "$(jq -r '.base // empty' "$rec")" != "" && "$(jq -r '.staging_patch // empty' "$rec")" != "" ]]; then echo "PASS installed app is the subscriptions staging base build of $(jq -r '.base' "$rec") ($(jq -r '.head[0:10]' "$rec")), not this checkout: a before run"
  elif [[ "$(jq -r '.staging_patch // empty' "$rec")" != "" && "$(jq -r .fingerprint "$rec")" == "$(source_fingerprint | jq -r .fingerprint)" ]]; then
    echo "PASS installed app is the subscriptions staging build of the current source ($(jq -r '.pkg' "$rec"), $(jq -r '.sha256[0:16]' "$rec"), $(jq -r '.head[0:10]' "$rec") + patch $(jq -r '.staging_patch_name' "$rec"))"
    [[ "$(jq -r '.extra_patches // [] | length' "$rec")" == 0 ]] || echo "INFO verification-only patches in this build: $(jq -r '.extra_patches | join(", ")' "$rec") (the evidence must say so)"
    echo "INFO staging talks to the staging subscription, auth and VPN backends; purchases go through Google Play's sandbox (features/subscriptions.md)"
  elif [[ "$(jq -r '.base // empty' "$rec")" != "" ]]; then echo "PASS installed app is the base build of $(jq -r '.base' "$rec") ($(jq -r '.head[0:10]' "$rec")), not this checkout: a before run"
  elif [[ "$(jq -r .fingerprint "$rec")" != "$(source_fingerprint | jq -r .fingerprint)" ]]; then echo "FAIL stale build: the source changed since it was built; build and install again"; ok=0
  else echo "PASS installed app is the build of the current source ($(jq -r '.sha256[0:16]' "$rec"), $(jq -r '.head[0:10]' "$rec")$(jq -r 'if .dirty then " + uncommitted changes" else "" end' "$rec"))"; fi
  [[ ! -f "$rec" ]] || jq -r '.autofill // empty | "INFO autofill bundle in the installed build: \(.source), autofill.js \(.sha256[0:16])"' "$rec"
  [[ -z "$(git -C "$REPO" status --porcelain -- node_modules/@duckduckgo/autofill)" ]] ||
    echo "WARN node_modules/@duckduckgo/autofill differs from HEAD: a local autofill is copied in. Don't commit it; undo it with ddg-workflow's npm run revert-autofill"
  [[ $ok == 1 ]] || exit 1
}

# --- Driving: android CLI layout + adb input -------------------------------------------------------
# Everything a user does on screen goes through `android layout` (the element tree) and `adb shell input`.

layout_json() {
  local out rc=0
  out="$(acli layout --device "$(serial)" 2>/dev/null)" || rc=$?
  if [[ -z "$out" || "${out:0:1}" != "[" ]]; then
    # The VPN globe can keep the UI from becoming idle even when its controls are ready.
    rc=0; out="$(acli layout --device "$(serial)" --no-idle 2>/dev/null)" || rc=$?
  fi
  if [[ -z "$out" || "${out:0:1}" != "[" ]]; then
    sleep 1; rc=0; out="$(acli layout --device "$(serial)" 2>/dev/null)" || rc=$?
  fi
  [[ -n "$out" && "${out:0:1}" == "[" ]] \
    || die "android layout returned nothing (an animation or a WebView can block it); take a shot or use 'verify.sh android screen capture --annotate'"
  printf '%s' "$out"
}
# Captured first so an empty layout returns non-zero instead of handing layout.py empty input.
lp() { local j; j="$(layout_json)" || return 1; printf '%s' "$j" | python3 -I "$HERE/layout.py" "$@"; }

# A selector with an unknown kind would make every lookup fail as "not on screen", so wait would poll it until
# its timeout; reject it before reading the screen.
check_sel() { [[ "$1" =~ ^(id|text|text~|desc|desc~):.+ ]] || die "bad selector '$1': use id:X, text:X, text~:X, desc:X or desc~:X"; }
# Parses "<selector> [--index N]" into SEL and IDX.
sel_index() { SEL="${1:?a selector: id:X, text:X, text~:X, desc:X or desc~:X}"; check_sel "$SEL"; IDX=1; [[ "${2:-}" == "--index" ]] && IDX="${3:?--index needs a number}"; true; }

cmd_tap() {
  sel_index "$@"; local xy
  xy="$(lp find "$SEL" "$IDX")" || die "not on screen: $SEL (index $IDX)"
  a shell input tap $xy; echo "tapped $SEL at $xy"
}

# Taps the field, waits for focus, clears it and types. adb input text needs spaces as %s and shell
# characters escaped.
cmd_type() {
  local sel="${1:?usage: verify.sh type <selector> <text>}" text="${2:?usage: verify.sh type <selector> <text>}" i
  cmd_tap "$sel" >/dev/null
  for i in 1 2 3 4 5 6; do lp get "$sel" 2>/dev/null | grep -q '"focused"' && break; sleep 0.5; done
  a shell input keycombination 113 29 >/dev/null 2>&1 || true
  a shell input keyevent 67
  a shell input text "$(printf '%s' "$text" | sed -e 's/[\\()&<>;|*~"'"'"'$`]/\\&/g' -e 's/ /%s/g')"
  echo "typed into $sel"
}

cmd_key() {
  case "${1:-}" in
    back) a shell input keyevent 4 ;; home) a shell input keyevent 3 ;;
    enter) a shell input keyevent 66 ;; tab) a shell input keyevent 61 ;;
    *) die "usage: verify.sh key back|home|enter|tab" ;;
  esac
}

# Scrolls the screen: up shows content further down, as a finger swiping up does.
cmd_scroll() {
  local dir="${1:-up}" times="${2:-1}" w h x i
  read -r w h <<<"$(a shell wm size | tr -d '\r' | sed -n 's/.*: \([0-9]*\)x\([0-9]*\).*/\1 \2/p' | tail -1)"
  x=$((w / 2))
  for ((i = 0; i < times; i++)); do
    case "$dir" in
      up) a shell input swipe "$x" $((h * 7 / 10)) "$x" $((h * 3 / 10)) 600 ;;
      down) a shell input swipe "$x" $((h * 3 / 10)) "$x" $((h * 7 / 10)) 600 ;;
      *) die "usage: verify.sh scroll up|down [times]" ;;
    esac
    sleep 0.5
  done
}

# Swipes across an element's width, as a finger does: left starts on its right side. The default 80 ms is a quick fling.
cmd_swipe() {
  local sel="${1:?usage: verify.sh swipe <selector> left|right [ms]}" dir="${2:?usage: verify.sh swipe <selector> left|right [ms]}" ms="${3:-80}" b l t r bt y w
  [[ "$dir" == left || "$dir" == right ]] || die "usage: verify.sh swipe <selector> left|right [ms]"
  b="$(lp get "$sel" 1 | python3 -I -c 'import json, re, sys; print(*re.findall(r"-?\d+", json.load(sys.stdin).get("bounds") or ""))')" \
    || die "not on screen: $sel"
  read -r l t r bt <<<"$b"
  [[ -n "$bt" ]] || die "no bounds for $sel"
  y=$(((t + bt) / 2)); w=$((r - l))
  if [[ "$dir" == left ]]; then a shell input swipe $((l + w * 8 / 10)) "$y" $((l + w * 2 / 10)) "$y" "$ms"
  else a shell input swipe $((l + w * 2 / 10)) "$y" $((l + w * 8 / 10)) "$y" "$ms"; fi
  echo "swiped $sel $dir in ${ms} ms"
}

# The resumed activity's class name, for example SettingsActivity. Prints "-" when another app is in front.
cmd_where() {
  local dump top
  # Read it whole first: grep -m1 on the live pipe makes dumpsys fail with SIGPIPE under pipefail.
  dump="$(a shell dumpsys activity activities | tr -d '\r')"
  # API 31 prints no topResumedActivity line, only mResumedActivity.
  top="$( { grep -m1 'topResumedActivity' <<<"$dump" || grep -m1 'mResumedActivity' <<<"$dump"; } \
    | grep -o '[A-Za-z0-9_.]*/[A-Za-z0-9_.$]*' | head -1 || true)"
  if [[ "${top%%/*}" == "$(pkg)" ]]; then echo "${top##*.}"; else echo "-"; fi
}

# assert visible|not-visible <selector> [--index N], assert text <selector> <expected>, assert where <Activity>.
# Exit 15 when false.
cmd_assert() {
  local kind="${1:-}"; shift || true
  case "$kind" in
    visible) sel_index "$@"; lp find "$SEL" "$IDX" >/dev/null && { echo "visible: $SEL"; return; }; echo "not visible: $SEL" >&2; exit 15 ;;
    not-visible) sel_index "$@"; local rc=0; lp find "$SEL" "$IDX" >/dev/null || rc=$?
          (( rc == 15 )) && { echo "not visible: $SEL"; return; }; (( rc == 0 )) && { echo "visible: $SEL" >&2; exit 15; }; exit 1 ;;
    text) local actual; actual="$(lp get "${1:?selector}" | python3 -c 'import sys,json; n=json.load(sys.stdin); print(n.get("text") or n.get("content-desc") or "")')" || { echo "not on screen: $1" >&2; exit 15; }
          [[ "$actual" == "${2?expected text}" ]] && { echo "text ok: $actual"; return; }; echo "text was: $actual" >&2; exit 15 ;;
    where) local at; at="$(cmd_where)"; [[ "$at" == "${1:?activity}" ]] && { echo "at $at"; return; }; echo "at $at" >&2; exit 15 ;;
    *) die "usage: verify.sh assert visible|not-visible <selector> | text <selector> <expected> | where <Activity>" ;;
  esac
}

cmd_wait() {
  local selector="${1:?usage: verify.sh wait <selector> [secs]}" secs="${2:-20}" end
  check_sel "$selector"
  end=$((SECONDS + secs))
  while (( SECONDS < end )); do
    lp find "$selector" >/dev/null 2>&1 && { echo "visible: $selector"; return; }
    sleep 1
  done
  die "not visible after ${secs}s: $selector"
}

# Tappable elements, one per line: top, id, text, description, interactions and state.
cmd_ui() { lp ui; }

# The raw element tree from android layout, as JSON.
cmd_layout() { layout_json; }

# Any other android CLI command, with usage metrics off: verify.sh android screen capture --annotate --device <serial>
cmd_android() { acli "$@"; }

# Every element with text (id, text, interactions and state), or one id's text; exit 15 when absent.
cmd_text() { lp text "$@"; }

# The android CLI's on-device helper stays up after a layout read and kills any uiautomator dump while it runs.
# android layout starts it again when it needs it.
stop_cli_helper() { a shell am force-stop com.android.cli.interact.instrumentation >/dev/null 2>&1 || true; }

# Text in every window, popups included (android layout lists only the activity's window), with the
# centre to tap: "x y<TAB>text". Uses uiautomator, so another UI-automation client on the device kills it.
cmd_windows() {
  stop_cli_helper
  a shell uiautomator dump --windows /sdcard/verify-windows.xml >/dev/null 2>&1 \
    || { sleep 1; a shell uiautomator dump --windows /sdcard/verify-windows.xml >/dev/null 2>&1; } || die "uiautomator dump failed"
  a exec-out cat /sdcard/verify-windows.xml | python3 -Ic '
import re, sys
for m in re.finditer(r"<node [^>]*>", sys.stdin.read()):
    t = re.search(r" text=\"([^\"]+)\"", m.group(0)); b = re.search(r"bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"", m.group(0))
    if t and b:
        x1, y1, x2, y2 = map(int, b.groups()); print((x1 + x2) // 2, (y1 + y2) // 2, sep=" ", end="\t"); print(t.group(1))'
}

# true/false for the Nth (1-based) checkable element with this id.
cmd_rows() { lp rows "${1:?usage: verify.sh rows <label-id> <control-id>}" "${2:?usage: verify.sh rows <label-id> <control-id>}"; }
cmd_checked() { lp checked "${1:?usage: verify.sh checked <resource-id> [index]}" "${2:-1}" || die "no element with id $1 at index ${2:-1}"; }

# Screenshot plus the element tree beside it, and a sidecar naming the activity and commit.
cmd_shot() {
  local name="${1:?usage: verify.sh shot <name>.png}" d; d="$(evidence_dir)"
  # Evidence is uploaded for reviewers, so an open notification shade must not put the user's notifications in it.
  a shell cmd statusbar collapse >/dev/null 2>&1 || true
  a exec-out screencap -p > "$d/$name"
  [[ -s "$d/$name" ]] || die "screencap returned nothing"
  (layout_json) > "$d/$name.layout.json" 2>/dev/null || true
  printf '{"activity":"%s","capturedUtc":"%s","commit":"%s"}\n' "$(cmd_where)" "$(date -u +%Y-%m-%dT%H:%M:%SZ)" \
    "$(git -C "$REPO" rev-parse --short HEAD)" > "$d/$name.json"
  echo "$d/$name"
}

# record start <name>.mp4 / record stop. screenrecord stops by itself after 170 s.
cmd_record() {
  local s d; s="$(serial)"; d="$(dstate "$s")"
  case "${1:-}" in
    start)
      local name="${2:?usage: verify.sh record start <name>.mp4}"
      [[ -f "$d/record" ]] && cmd_record stop >/dev/null
      # Some OEM builds (OnePlus OxygenOS) deny the shell user screenrecord (exit 127, "inaccessible"); only then
      # film from the host with scrcpy, which needs no on-device binary. Every other device keeps screenrecord.
      if [[ "$(a shell 'screenrecord --help >/dev/null 2>&1; echo $?' | tr -d '\r')" == 127 ]] && command -v scrcpy >/dev/null; then
        ( exec scrcpy -s "$s" --no-playback --no-window --no-audio --time-limit 170 --record "$(evidence_dir)/$name" >/dev/null 2>&1 ) &
        echo "$! $name scrcpy" > "$d/record"; echo "recording $name (scrcpy)"; return
      fi
      ( "$ADB" -s "$s" shell screenrecord --time-limit 170 "/sdcard/verify-$name" >/dev/null 2>&1 ) &
      echo "$! $name" > "$d/record"; echo "recording $name" ;;
    stop)
      [[ -f "$d/record" ]] || { echo "not recording"; return; }
      local pid name how; read -r pid name how < "$d/record"
      if [[ "$how" == scrcpy ]]; then
        kill -TERM "$pid" 2>/dev/null || true
        for _ in $(seq 1 20); do kill -0 "$pid" 2>/dev/null || break; sleep 0.5; done
        rm -f "${d:?}/record"; echo "$(evidence_dir)/$name"; return
      fi
      a shell pkill -INT screenrecord >/dev/null 2>&1 || true
      for _ in $(seq 1 10); do kill -0 "$pid" 2>/dev/null || break; sleep 0.5; done
      sleep 1
      a pull "/sdcard/verify-$name" "$(evidence_dir)/$name" >/dev/null && a shell rm -f "/sdcard/verify-${name:?}"
      rm -f "${d:?}/record"; echo "$(evidence_dir)/$name" ;;
    *) die "usage: verify.sh record start <name>.mp4 | stop" ;;
  esac
}

# Brings the app to the front through its launcher icon, as a user does. Debug builds have a second
# launcher entry (LeakCanary's "Leaks"), so start the browser's own one by name rather than with monkey.
cmd_launch() {
  ensure_unlocked >&2
  a shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$(pkg)/com.duckduckgo.app.launch.Launcher" >/dev/null 2>&1
  # The launcher entry is a short-lived "Launcher" activity that hands over to the browser.
  local i at; for i in $(seq 1 20); do at="$(cmd_where)"; [[ "$at" != "-" && "$at" != "Launcher" ]] && { echo "app in front: $at"; return; }; sleep 1; done
  die "the app did not come to the front"
}
cmd_restart() { a shell am force-stop "$(pkg)"; cmd_launch; }

# Opens a URL in the app the way another app's link does (setup, not the step under test).
cmd_open() {
  a shell am start -a android.intent.action.VIEW -d "${1:?usage: verify.sh open <url>}" -p "$(pkg)" >/dev/null
  echo "opened $1"
}

# --- The probe: another app for App Tracking Protection to block -----------------------------------
# AppTP never blocks this app's own traffic, so its claim needs a third-party app: probe/ connects to each host
# and sends a hand-built TLS ClientHello (ProbeActivity.java). It is built with the SDK tools rather than
# Gradle so it stays out of the app's build, and kept in the builds folder under a hash of its sources.

PROBE_PKG="dev.verifyandroid.probe"
PROBE_DIR="$HERE/probe"

# Runs inside $(...), where set -e doesn't stop it, so every step dies on its own failure: a half-built APK cached
# under the source hash would be reused by every later run.
probe_apk() {
  local hash apk bt platform out keystore="$HOME/.android/debug.keystore"
  hash="$(cd "$PROBE_DIR" && find . -type f | LC_ALL=C sort | xargs "${SHA256[@]}" | "${SHA256[@]}" | cut -c1-16)"
  apk="$BUILDS/probe-$hash.apk"
  [[ -f "$apk" ]] && { echo "$apk"; return; }
  # Stable releases only: preview platforms and rc build-tools sort last but may be incomplete.
  bt="$SDK/build-tools/$(ls "$SDK/build-tools" | grep -E '^[0-9]+(\.[0-9]+)*$' | LC_ALL=C sort -V | tail -1)"
  platform="$SDK/platforms/$(ls "$SDK/platforms" | grep -E '^android-[0-9]+$' | LC_ALL=C sort -V | tail -1)/android.jar"
  [[ -x "$bt/d8" && -f "$platform" ]] || die "the probe needs SDK build-tools and a platform in $SDK"
  out="$(mktemp -d)" || die "couldn't make a temporary folder for the probe"
  echo "building the probe app with $(basename "$bt") and $(basename "$(dirname "$platform")") ..." >&2
  # -source 11 against android.jar warns about the bootclasspath; only errors matter.
  javac -nowarn -Xlint:-options -source 11 -target 11 -classpath "$platform" -d "$out/classes" \
    $(find "$PROBE_DIR/src" -name '*.java') >&2 || die "javac failed on the probe"
  "$bt/d8" --min-api 26 --lib "$platform" --output "$out" $(find "$out/classes" -name '*.class') >&2 \
    || die "d8 failed on the probe"
  "$bt/aapt2" link -o "$out/unaligned.apk" -I "$platform" --manifest "$PROBE_DIR/AndroidManifest.xml" \
    --min-sdk-version 26 --target-sdk-version 35 --version-code 1 --version-name 1.0 >&2 || die "aapt2 failed on the probe"
  python3 -I -c 'import sys, zipfile
with zipfile.ZipFile(sys.argv[1], "a") as apk: apk.write(sys.argv[2], "classes.dex")' "$out/unaligned.apk" "$out/classes.dex" \
    || die "adding classes.dex to the probe failed"
  "$bt/zipalign" -f 4 "$out/unaligned.apk" "$out/probe.apk" || die "zipalign failed on the probe"
  # Gradle creates this key on the first debug build; a machine that never built one has none yet.
  if [[ ! -f "$keystore" ]]; then
    mkdir -p "$(dirname "$keystore")"
    keytool -genkeypair -keystore "$keystore" -storepass android -alias androiddebugkey -keypass android \
      -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1 \
      || die "keytool couldn't create $keystore"
  fi
  "$bt/apksigner" sign --ks "$keystore" --ks-pass pass:android --key-pass pass:android \
    --ks-key-alias androiddebugkey "$out/probe.apk" >&2 || die "apksigner failed on the probe"
  "$bt/apksigner" verify "$out/probe.apk" >&2 || die "the signed probe doesn't verify"
  mkdir -p "$BUILDS" && cp "$out/probe.apk" "$apk.tmp" && mv "$apk.tmp" "$apk" || die "couldn't cache the probe as $apk"
  rm -rf "$out"
  echo "$apk"
}

probe_install() {
  use_jdk21
  local apk want out; apk="$(probe_apk)"; want="$(file_sha256 "$apk")"
  [[ "$(installed_sha256 "$PROBE_PKG")" == "$want" ]] && return
  if ! out="$(a install -r "$apk" 2>&1)"; then
    grep -q INSTALL_FAILED_UPDATE_INCOMPATIBLE <<<"$out" || die "installing the probe failed: $out"
    # Signed with another machine's debug key. The probe is this skill's own app, so replacing it loses nothing.
    a uninstall "$PROBE_PKG" >/dev/null && a install "$apk" >/dev/null || die "reinstalling the probe failed"
  fi
  [[ "$(installed_sha256 "$PROBE_PKG")" == "$want" ]] || die "the installed probe doesn't match $apk"
  echo "installed the probe ($(basename "$apk"))" >&2
}

# probe <host,host...> [mode] [timeout_ms]: one "RESULT run=.. host=.. mode=.. outcome=.." line per host.
# Exit 1 when the run didn't finish, so a host without a result is never read as an outcome.
cmd_probe() {
  local usage="usage: verify.sh probe <host,host...> [single|window|split|late-sni|ip] [timeout_ms]"
  local hosts="${1:?$usage}" mode="${2:-single}" timeout="${3:-3000}" run="$RANDOM$RANDOM" lines="" wait_s n
  case "$mode" in single|window|split|late-sni|ip) ;; *) die "$usage" ;; esac
  probe_install
  # A quick probe can finish before Android has a window for -W to wait on. The DONE marker tracks its work.
  a shell am start -n "$PROBE_PKG/.ProbeActivity" \
    --es hosts "$hosts" --es mode "$mode" --ei timeout "$timeout" --es run "$run" >/dev/null
  # One host can take up to 2x timeout (connect + read) before the probe logs DONE.
  n="$(tr ',' '\n' <<<"$hosts" | grep -c .)"
  wait_s=$(( timeout * 2 * n / 1000 + 5 ))
  for _ in $(seq "$wait_s"); do
    # Captured instead of piped: under pipefail, grep -q closing the pipe early would fail the check.
    lines="$(a logcat -d -s VerifyProbe:I | tr -d '\r')"
    grep -qE "DONE run=$run\$" <<<"$lines" && break
    sleep 1
  done
  # Anchored on both sides, so an older run whose id starts with this one's doesn't match.
  grep -E "RESULT run=$run " <<<"$lines" | sed 's/^.*VerifyProbe: //' || true
  grep -qE "DONE run=$run\$" <<<"$lines" \
    || die "probe run $run incomplete: no DONE after ${wait_s}s; hosts without a RESULT line were not probed"
}

# A fresh app on the New Tab Page: clears app data, grants notifications up front so their prompt doesn't
# cover onboarding, and takes the internal build's Skip Onboarding. Only on an emulator this run booted.
cmd_reset() {
  owned "$(serial)" || die "reset clears app data; this device is not an emulator this run booted, so ask the user first"
  a shell pm clear "$(pkg)" >/dev/null || die "couldn't clear the app's data"
  a shell pm grant "$(pkg)" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
  cmd_launch >/dev/null
  cmd_wait id:skipOnboardingButton 30 >/dev/null || die "onboarding didn't show Skip Onboarding"
  cmd_tap id:skipOnboardingButton >/dev/null
  cmd_wait id:inputField 20 >/dev/null || die "Skip Onboarding didn't land on the New Tab Page"
  echo "reset: fresh app on the New Tab Page"
}

# DevTools forward on a free port per device, so several devices can be driven at once.
# Needs Developer Settings > Web Content Debugging on.
cdp_port() {
  local s pid sock port d; s="$(serial)"; d="$(dstate "$s")"
  pid="$(a shell pidof "$(pkg)" | tr -d '\r')"
  [[ -n "$pid" ]] || die "$(pkg) is not running on $s"
  sock="webview_devtools_remote_$pid"
  a shell cat /proc/net/unix | grep -q "@$sock" \
    || die "no $sock socket: enable web content debugging (SKILL.md, Web content) and load a page"
  if [[ -f "$d/cdp" && "$(cut -d' ' -f1 "$d/cdp")" == "$pid" ]]; then cut -d' ' -f2 "$d/cdp"; return; fi
  port="$(a forward tcp:0 "localabstract:$sock" | tr -d '\r')"
  echo "$pid $port" > "$d/cdp"
  echo "$port"
}

cdp() { node "$HERE/cdp.mjs" "$@"; }

# Screen point for a CSS selector: the element centre in CSS px, scaled by devicePixelRatio and
# offset by the WebView's position on screen, so the tap is a real touch.
web_point() {
  local selector="$1" port rect wv
  port="$(cdp_port)"
  rect="$(cdp "$port" eval "(() => { const e = document.querySelector($(jq -Rn --arg s "$selector" '$s'));
    if (!e) return null; e.scrollIntoView({block: 'center'}); const r = e.getBoundingClientRect();
    return {x: r.left + r.width / 2, y: r.top + r.height / 2, dpr: devicePixelRatio}; })()")"
  [[ "$rect" != "null" ]] || die "no element for selector: $selector"
  # android layout drops the WebView's id once it lists the page's own content, so its position comes
  # from uiautomator, which keeps the class: the outermost android.webkit.WebView of the app.
  stop_cli_helper
  wv="$(a exec-out uiautomator dump /dev/tty 2>/dev/null | grep -o "<node [^>]*class=\"android.webkit.WebView\" package=\"$(pkg)\"[^>]*>" \
    | head -1 | grep -o 'bounds="\[[0-9]*,[0-9]*\]' | grep -o '[0-9]*,[0-9]*' | tr ',' ' ')"
  [[ -n "$wv" ]] || die "no WebView on screen (or uiautomator was killed by another UI-automation client)"
  jq -rn --argjson r "$rect" --arg wv "$wv" '($wv | split(" ") | map(tonumber)) as $b | "\(($b[0] + $r.x * $r.dpr) | round) \(($b[1] + $r.y * $r.dpr) | round)"'
}

cmd_web() {
  local sub="${1:-}"; shift || true
  case "$sub" in
    targets) cdp "$(cdp_port)" targets ;;
    eval)    cdp "$(cdp_port)" eval "${1:?usage: verify.sh web eval '<js>' [url-regex]}" "${2:-}" ;;
    tap)     local x y; read -r x y <<<"$(web_point "${1:?usage: verify.sh web tap '<css selector>'}")"
             a shell input tap "$x" "$y"; echo "tapped web $1 at $x,$y" ;;
    # Web fields take keystrokes into the focused element.
    type)    a shell input text "$(printf '%s' "${1:?usage: verify.sh web type '<text>'}" | sed 's/ /%s/g')" ;;
    *) die "usage: verify.sh web targets | eval '<js>' [url-regex] | tap '<css selector>' | type '<text>'" ;;
  esac
}

# --- Subscription state on the staging app (features/subscriptions.md, Screens) ---------------------------------
# A layout read costs seconds on a phone, so these read each screen once (snap), resolve every target from that
# snapshot, and wait for dialogs and screen changes through dumpsys (about 0.1 s) instead of re-reading the layout.

SNAP=""
snap() { SNAP="$(layout_json)"; }
in_snap() { printf '%s' "$SNAP" | python3 -I "$HERE/layout.py" find "$1" 1 2>/dev/null; }
snap_text() { printf '%s' "$SNAP" | python3 -I "$HERE/layout.py" text "$1" 2>/dev/null; }
tap_snap() { local xy; xy="$(in_snap "$1")" || die "not on screen: $1"; a shell input tap $xy; }
focus() { a shell dumpsys window | tr -d '\r' | sed -n 's/.*mCurrentFocus=Window{\([0-9a-f]*\) u0 \([^ }]*\).*/\1 \2/p' | head -1; }
# Waits until the focused window differs from $1 (a dialog, popup or another screen took focus).
focus_change() {
  local old="$1" secs="${2:-15}" f end=$((SECONDS + ${2:-15}))
  while (( SECONDS < end )); do f="$(focus)"; [[ -n "$f" && "$f" != "$old" ]] && { sleep 0.4; return 0; }; sleep 0.25; done
  return 1
}
await_where() { local want="$1" end=$((SECONDS + ${2:-15})); while (( SECONDS < end )); do [[ "$(cmd_where)" == "$want" ]] && return 0; sleep 0.3; done; return 1; }
# Scrolls Settings until one of the selectors is on screen and sets FOUND to the first that is (no subshell, so
# SNAP stays the screen it was found on). Down first: the
# subscription section sits below the fold, and a Settings screen returned to keeps its scroll position.
scan() {
  local dir sel i; FOUND=""
  for dir in up down; do
    for i in 1 2 3 4; do
      snap; for sel in "$@"; do in_snap "$sel" >/dev/null && { FOUND="$sel"; return 0; }; done
      cmd_scroll "$dir" >/dev/null
    done
  done
  return 1
}
# Some subscription dialogs ignore back ("Subscription Not Found"): close one with its dismiss button.
close_dialog() {
  snap 2>/dev/null || return 1
  in_snap id:textAlertDialogTitle >/dev/null || return 1
  local b; for b in "text:Cancel" "text:OK" "text:Not Now"; do in_snap "$b" >/dev/null && { tap_snap "$b"; sleep 0.5; return 0; }; done
  return 1
}
goto_settings() {
  local at i
  for i in 1 2 3 4 5; do
    at="$(cmd_where)"
    case "$at" in
      SettingsActivity) return 0 ;;
      BrowserActivity) break ;;
      -) cmd_launch >/dev/null ;;
      *) close_dialog || cmd_key back; sleep 0.5 ;;
    esac
  done
  [[ "$(cmd_where)" == SettingsActivity ]] && return 0
  [[ "$(cmd_where)" == BrowserActivity ]] || die "couldn't get back to the browser (at $(cmd_where))"
  # Prompts can cover the toolbar on launch (VPN disconnected due to expired subscription, default browser);
  # dismiss them the way a user does before looking for the menu.
  local menu="" tries b
  for tries in 1 2 3 4; do
    snap
    for b in id:inputModeWidgetNavMenu id:browserMenuImageView id:browserMenu; do in_snap "$b" >/dev/null && { menu="$b"; break; }; done
    [[ -n "$menu" ]] && break
    for b in "text:Dismiss" "text:Not Now" "text:Cancel" "text:OK"; do in_snap "$b" >/dev/null && { tap_snap "$b"; sleep 1; break; }; done
  done
  [[ -n "$menu" ]] || die "no browser menu on screen, and no prompt to dismiss (take a shot to see what covers it)"
  local f; f="$(focus)"; tap_snap "$menu"; focus_change "$f" 5 || true
  snap; tap_snap id:settingsMenuItem
  await_where SettingsActivity 10 || die "Settings didn't open"
  sleep 0.5
}
subs_state() {
  goto_settings
  scan id:subscriptionGet id:subscriptionSettingContainer || die "no DuckDuckGo Subscription section in Settings"
  if [[ "$FOUND" == id:subscriptionGet ]]; then echo unsubscribed; return; fi
  if printf '%s' "$SNAP" | grep -q 'subscription expired'; then echo expired; return; fi
  tap_snap id:subscriptionSettingContainer
  await_where SubscriptionSettingsActivity 10 || die "Subscription Settings didn't open"
  local tier="" end=$((SECONDS + 10)); while (( SECONDS < end )) && [[ -z "$tier" ]]; do snap; tier="$(snap_text tierName)"; done
  echo "subscribed ${tier:-UNKNOWN}"
}
subs_remove() {
  local st; st="$(subs_state)"
  [[ "$st" == unsubscribed ]] && { echo "already unsubscribed"; return; }
  [[ "$(cmd_where)" == SubscriptionSettingsActivity ]] || { scan id:subscriptionSettingContainer; tap_snap id:subscriptionSettingContainer; await_where SubscriptionSettingsActivity 10 || die "Subscription Settings didn't open"; }
  local i f; for i in 1 2 3 4; do snap; in_snap "text:Remove From This Device" >/dev/null && break; cmd_scroll up >/dev/null; done
  f="$(focus)"; tap_snap "text:Remove From This Device"
  focus_change "$f" 10 || die "the Remove dialog didn't open"
  snap; tap_snap "text:Remove Subscription"
  await_where SettingsActivity 15 || die "Remove didn't return to Settings"
  scan id:subscriptionGet id:subscriptionSettingContainer; [[ "$FOUND" == id:subscriptionGet ]] || die "still subscribed after Remove"
  echo "unsubscribed (was: $st)"
}
subs_restore() {
  local st; st="$(subs_state)"
  case "$st" in subscribed*) echo "already $st"; return ;; expired) die "the subscription expired: Restore can't bring it back; run subs remove, then subs buy" ;; esac
  scan id:subscriptionRestore || die "no I Have a Subscription row"; tap_snap id:subscriptionRestore
  await_where RestoreSubscriptionActivity 10 || die "I Have a Subscription didn't open"
  local f; snap; f="$(focus)"; tap_snap "text:Restore Purchase"
  focus_change "$f" 40 || die "no answer from Restore Purchase after 40 s"
  snap; local msg; msg="$(snap_text textAlertDialogMessage)"
  [[ "$msg" == *restored* ]] || { close_dialog || true; die "Restore Purchase said: ${msg:-nothing readable} (expired or no purchase on this Google account: subs buy)"; }
  tap_snap "text:OK"
  local i; for i in 1 2 3 4; do sleep 1; [[ "$(cmd_where)" == SettingsActivity ]] && break; cmd_key back; done
  st="$(subs_state)"; [[ "$st" == subscribed* ]] || die "after Restore the app is $st"
  echo "$st (restored)"
}
# Buys a monthly plan (plus or pro) through Google Play's sandbox. Stops before paying unless Play shows its test card.
web_wait_text() { local i; for i in $(seq 30); do [[ "$(cmd_web eval "document.body.innerText.includes(\"$1\")" 2>/dev/null)" == true ]] && return 0; sleep 1; done; return 1; }
# Waits for the page to show any of the labels, ignoring case, and prints the first one it shows.
web_wait_any() {
  local labels i hit; labels="$(printf '%s\n' "$@" | jq -R . | jq -sc .)"
  for i in $(seq 30); do
    hit="$(cmd_web eval "(() => { const t = document.body.innerText.toLowerCase(); return $labels.find(l => t.includes(l.toLowerCase())) || \"\"; })()" 2>/dev/null | tr -d '"')"
    [[ -n "$hit" ]] && { echo "$hit"; return 0; }
    sleep 1
  done
  return 1
}
# Taps the button labelled $1, ignoring case.
web_tap_button() {
  cmd_web eval "(() => { const b = [...document.querySelectorAll(\"button\")].find(b => b.innerText.trim().toLowerCase() == \"$1\".toLowerCase()); if (!b) return false; b.setAttribute(\"data-verify\", \"target\"); return true; })()" | grep -q true \
    || die "no \"$1\" button on $(cmd_web eval 'location.pathname' 2>/dev/null)"
  cmd_web tap '[data-verify=target]' >/dev/null
  cmd_web eval 'document.querySelector("[data-verify=target]")?.removeAttribute("data-verify"); 1' >/dev/null 2>&1 || true
}
# On Google Play's sheet (it has focus): checks it shows the license tester's test card, confirms, dismisses the Play
# Points offer, and returns once the app shows its result dialog, in PAYMSG. Never confirms with a real card.
PAYMSG=""
play_pay() {
  local i sheet xy="" label end f
  for i in $(seq 15); do
    sheet="$(cmd_windows)"
    for label in Subscribe Upgrade Update Change Confirm; do
      xy="$(awk -F'\t' -v t="$label" '$2==t{print $1}' <<<"$sheet" | tail -1)"; [[ -n "$xy" ]] && break
    done
    [[ -n "$xy" ]] && break; sleep 1
  done
  [[ -n "$xy" ]] || die "no confirm button on Play's sheet; it showed: $(cut -f2 <<<"$sheet" | grep -v '^[0-9]$' | tr '\n' '|' | cut -c1-400)"
  grep -q 'Test card, always approves' <<<"$sheet" \
    || die "Play's sheet doesn't show the test card: this account isn't a license tester and would be charged; not paying"
  a shell input tap $xy
  end=$((SECONDS + 60)); PAYMSG=""
  while (( SECONDS < end )); do
    f="$(focus)"
    if [[ "$f" == *com.android.vending* ]]; then
      xy="$(cmd_windows 2>/dev/null | awk -F'\t' '$2=="Not now"{print $1}' | tail -1)"; [[ -n "$xy" ]] && a shell input tap $xy
    elif [[ "$f" == *"$(pkg)"* ]]; then
      snap 2>/dev/null || true; PAYMSG="$(snap_text textAlertDialogMessage || true)"; [[ -n "$PAYMSG" ]] && break
    fi
    sleep 1
  done
  [[ -n "$PAYMSG" ]] && in_snap "text:OK" >/dev/null && tap_snap "text:OK"
  return 0
}
back_to_settings() { local i; for i in 1 2 3 4 5; do sleep 1; [[ "$(cmd_where)" == SettingsActivity ]] && return; cmd_key back; done; }
# Plus to Pro in place, the way a Plus subscriber does it: Subscription Settings, Upgrade to Pro, Play charges the
# prorated difference straight away (CHARGE_PRORATED_PRICE in SubscriptionWebViewViewModel).
subs_upgrade() {
  local st; st="$(subs_state)"
  [[ "$st" == "subscribed PLUS" ]] || die "upgrade needs a live Plus subscription; the app is $st (subs buy plus first)"
  local i; for i in 1 2 3; do snap; in_snap "text:Upgrade to Pro" >/dev/null && break; cmd_scroll up >/dev/null; done
  tap_snap "text:Upgrade to Pro"
  await_where SubscriptionsWebViewActivity 15 || die "Upgrade to Pro didn't open the plans page"
  local btn="" end=$((SECONDS + 30))
  while (( SECONDS < end )) && [[ -z "$btn" ]]; do
    btn="$(cmd_web eval '(() => { const b = [...document.querySelectorAll("button")].map(b => b.innerText.trim()).find(t => /^(Upgrade|Subscribe|Switch).*Pro/.test(t)); return b || ""; })()' 2>/dev/null | tr -d '"')"
    [[ -n "$btn" ]] || sleep 1
  done
  [[ -n "$btn" ]] || die "the Pro page showed no Upgrade or Subscribe button: $(cmd_web eval 'document.body.innerText.slice(0,300)' 2>/dev/null)"
  cmd_web eval '(() => { const b = [...document.querySelectorAll("button")].find(b => b.innerText.includes("Monthly")); if (b) b.setAttribute("data-verify","monthly"); return !!b; })()' | grep -q true \
    && { cmd_web tap '[data-verify=monthly]' >/dev/null; sleep 0.5; }
  web_tap_button "$btn"
  end=$((SECONDS + 30)); while (( SECONDS < end )); do [[ "$(focus)" == *com.android.vending* ]] && break; sleep 0.3; done
  [[ "$(focus)" == *com.android.vending* ]] || die "Google Play's sheet didn't open after \"$btn\""
  play_pay
  back_to_settings
  st="$(subs_state)"
  [[ "$st" == "subscribed PRO" ]] || die "after upgrading the app is $st (dialog said: ${PAYMSG:-nothing})"
  echo "$st (upgraded from Plus through \"$btn\"; app said: ${PAYMSG:-no dialog})"
}
subs_buy() {
  local plan="${1:-plus}" label; case "$plan" in plus) label=Plus ;; pro) label=Pro ;; *) die "usage: verify.sh subs buy [plus|pro]" ;; esac
  local st; st="$(subs_state)"
  case "$st" in subscribed*) echo "already $st"; return ;; expired) die "the subscription expired: run subs remove first" ;; esac
  scan id:subscriptionGet || die "no Subscribe row"; tap_snap id:subscriptionGet
  await_where SubscriptionsWebViewActivity 15 || die "the paywall didn't open"
  local i ok=""
  for i in $(seq 30); do [[ "$(cmd_web eval 'document.querySelectorAll("button").length > 0' 2>/dev/null)" == true ]] && { ok=1; break; }; sleep 1; done
  [[ -n "$ok" ]] || die "the paywall page didn't load"
  # The first visible button (See Plans): the paywall can hold a hidden, zero-size button ahead of it.
  cmd_web eval '(() => { const b = [...document.querySelectorAll("button")].find(b => b.getBoundingClientRect().width > 0); if (!b) return false; b.setAttribute("data-verify", "plans"); return true; })()' | grep -q true \
    || die "no visible button on the paywall"
  cmd_web tap '[data-verify=plans]' >/dev/null
  # See Plans lands on Plus; Pro is one step further, through All Plans. An account eligible for a free trial sees
  # trial labels on the same buttons.
  local sub sel
  sub="$(web_wait_any "Subscribe to Plus" "Start free trial")" || die "the plans page showed neither Subscribe to Plus nor Start free trial"
  if [[ "$plan" == pro ]]; then
    web_tap_button "See All Plans"
    sel="$(web_wait_any "Select Pro" "Try Pro for free")" || die "All Plans showed neither Select Pro nor Try Pro for free"
    web_tap_button "$sel"
    sub="$(web_wait_any "Subscribe to Pro" "Start Free Trial")" || die "the Pro plan page showed neither Subscribe to Pro nor Start Free Trial"
  fi
  cmd_web eval '[...document.querySelectorAll("button")].find(b=>b.innerText.includes("Monthly")).setAttribute("data-verify","monthly"); 1' >/dev/null \
    || die "couldn't find the Monthly button"
  cmd_web tap '[data-verify=monthly]' >/dev/null; sleep 0.5
  local f; f="$(focus)"; web_tap_button "$sub"
  # While Play still owns a subscription on this account, the app recovers it instead of opening Play's sheet.
  local end=$((SECONDS + 30)) g
  while (( SECONDS < end )); do
    g="$(focus)"; [[ "$g" == *com.android.vending* ]] && break
    if [[ "$g" != "$f" ]]; then
      snap 2>/dev/null || true
      if [[ "$(snap_text textAlertDialogMessage)" == *recovered* ]]; then
        tap_snap "text:OK"
        for i in 1 2 3 4; do sleep 1; [[ "$(cmd_where)" == SettingsActivity ]] && break; cmd_key back; done
        st="$(subs_state)"; [[ "$st" == subscribed* ]] || die "after recovering the purchase the app is $st"
        # A Google account holds one live test subscription: asking for the other tier recovers this one instead.
        [[ "$st" == "subscribed $(tr a-z A-Z <<<"$label")" ]] \
          || die "asked for $label, but Play already has a live ${st#subscribed } subscription on this account and the app recovered it (now $st). Test subscriptions lapse 35 to 50 minutes after purchase; buy $label after that, or from Plus use subs upgrade"
        echo "$st (recovered the purchase Play already had; nothing bought)"; return
      fi
      f="$g"
    fi
    sleep 0.3
  done
  [[ "$(focus)" == *com.android.vending* ]] || die "Google Play's purchase sheet didn't open"
  play_pay
  [[ "$PAYMSG" == *successful* ]] || die "purchase didn't confirm: ${PAYMSG:-no dialog within 60 s}"
  back_to_settings
  st="$(subs_state)"; [[ "$st" == subscribed* ]] || die "after the purchase the app is $st"
  [[ "$st" == "subscribed $(tr a-z A-Z <<<"$label")" ]] || die "bought $label but the app reports $st"
  echo "$st (bought monthly $label through \"$sub\", sandbox)"
}
# Verification only, and only in a build made with --with fake-entitlements.patch (not in the repo): adds a product the
# backend didn't grant (pir) on top of the real subscription, or turns that off. Restarts the app to apply it.
subs_fake() {
  local what="${1:?usage: verify.sh subs fake pir|off}"
  jq -e '.extra_patches // [] | index("fake-entitlements.patch")' "$(dstate "$(serial)")/installed.json" >/dev/null 2>&1 \
    || die "the installed build has no fake-entitlements.patch: build --staging <patch> --with <path to fake-entitlements.patch>"
  case "$what" in pir) a shell setprop debug.ddg.fake_entitlements pir ;; off) a shell setprop debug.ddg.fake_entitlements "''" ;; *) die "usage: verify.sh subs fake pir|off" ;; esac
  cmd_restart >/dev/null
  echo "fake entitlements: $what (verification only; evidence must say so)"
}
cmd_subs() {
  [[ "$(pkg)" == "$STAGING_PKG" ]] || die "subs drives the staging app; run verify.sh install --staging first"
  case "${1:-}" in
    state) subs_state ;; remove) subs_remove ;; restore) subs_restore ;; buy) subs_buy "${2:-plus}" ;; upgrade) subs_upgrade ;; fake) subs_fake "${2:-}" ;;
    *) die "usage: verify.sh subs state | buy [plus|pro] | upgrade | remove | restore | fake pir|off" ;;
  esac
}

# The subscriptions staging patch from its Asana task: staging_patch.py picks the one of the pinned comment from the
# agent's connector output (--listing, --stories) or, without it, lists the task with ASANA_ACCESS_TOKEN or the Keychain.
# refresh prints a patch that fits this branch (patch_refresh.py); publish posts one on the task after its PR merges;
# remind adds an Asana subtask for that publish while the PR is open.
cmd_staging_patch() {
  case "${1:-}" in
    refresh) shift; python3 -I "$HERE/patch_refresh.py" --repo "$REPO" --out "$VERIFY_ROOT/staging-patches" "$@" ;;
    publish) shift; python3 -I "$HERE/staging_patch.py" publish "$@" ;;
    remind) shift; python3 -I "$HERE/staging_patch.py" remind "$@" ;;
    *) python3 -I "$HERE/staging_patch.py" --out "$VERIFY_ROOT/staging-patches" "$@" ;;
  esac
}

# Records where a patch came from when staging_patch.py left a <patch>.source.json beside it.
patch_source() { [[ -f "$1.source.json" ]] && cat "$1.source.json" || echo null; }

# The SDK this tool found, so prove.py runs the same adb.
cmd_sdk() { echo "$SDK"; }
# The JDK build uses, so evidence.py draws with it too.
cmd_jdk() { use_jdk21; echo "$JAVA_HOME"; }

cmd_logcat() { local d; d="$(evidence_dir)"; a logcat -d > "$d/logcat-$(date +%H%M%S).txt"; echo "$d"; }

# Undoes only what the run did: stops recordings, removes its own adb forwards, and stops emulators
# it started. The user's devices and emulators keep running.
cmd_cleanup() {
  local s d
  for s in $( { selected; ls "$STATE/dev" 2>/dev/null; } | LC_ALL=C sort -u); do
    d="$STATE/dev/$s"
    if "$ADB" devices | grep -q "^$s[[:space:]]*device"; then
      [[ -f "$d/record" ]] && (VERIFY_SERIAL="$s"; cmd_record stop >/dev/null 2>&1) || true
      [[ -f "$d/cdp" ]] && "$ADB" -s "$s" forward --remove "tcp:$(cut -d' ' -f2 "$d/cdp")" >/dev/null 2>&1 || true
    fi
    if [[ -f "$d/pid" ]]; then
      local pid; pid="$(cat "$d/pid")"
      "$ADB" -s "$s" emu kill >/dev/null 2>&1 || true
      for _ in $(seq 1 15); do kill -0 "$pid" 2>/dev/null || break; sleep 1; done
      kill -0 "$pid" 2>/dev/null && kill "$pid" || true
      echo "stopped $s (pid $pid)"
    fi
  done
  rm -rf "$STATE"
  echo "evidence kept in $EVIDENCE_ROOT"
}

case "${1:-}" in
  staging-patch) shift; cmd_staging_patch "$@" ;;
  devices|use|on|each|boot|build|install|doctor|subs|tap|type|key|scroll|swipe|where|assert|wait|ui|layout|android|windows|text|checked|rows|shot|record|launch|restart|open|reset|web|probe|logcat|sdk|jdk|cleanup) c="$1"; shift; "cmd_$c" "$@" ;;
  *) cat >&2 <<EOF
usage: verify.sh devices                      attached devices and AVDs on this machine
       verify.sh use <serial>...              choose the device(s) to verify on
       verify.sh boot [<avd>]                 start a user AVD, or the fallback when there are none
       verify.sh build [--base <ref>] [--staging <patch>] | install [--base] [--staging] | install --apk <path>
       verify.sh staging-patch [--listing <attachments.json> --stories <stories.json>]   download the pinned subscriptions staging patch
       verify.sh staging-patch refresh <patch> [--base <ref>]   a staging patch that fits this branch (prints its path)
       verify.sh staging-patch publish <patch> <PR>   after that PR merges into develop, post the patch on the staging task
       verify.sh staging-patch remind <patch> <PR>   while that PR is open, add an Asana subtask to publish it after merge
       verify.sh subs state|buy [plus|pro]|upgrade|remove|restore   subscription state on the staging app (features/subscriptions.md)
       verify.sh doctor | cleanup
       verify.sh each <command>...            run a command on every selected device
       verify.sh on <serial> <command>...     run a command on one selected device
   drive (android layout + adb):
       verify.sh tap <selector> [--index N]   selector: id:X, text:X, text~:X, desc:X, desc~:X
       verify.sh type <selector> <text>       focus, clear and type into a native field
       verify.sh key back|home|enter|tab      verify.sh scroll up|down [times]
       verify.sh swipe <selector> left|right [ms]   a quick horizontal fling across an element
       verify.sh assert visible|not-visible <selector> | text <selector> <expected> | where <Activity>
       verify.sh wait <selector> [secs]       verify.sh where
       verify.sh ui | layout | windows | text [<id>] | checked <id> [index]
       verify.sh android <command>...         any other android CLI command, with usage metrics off
       verify.sh shot <name>.png              verify.sh record start <name>.mp4 | stop
       verify.sh launch | restart | open <url>
       verify.sh web targets | eval '<js>' [url-regex] | tap '<css selector>' | type '<text>'
       verify.sh reset                        clear app data and skip onboarding (emulators this run booted)
       verify.sh probe <host,...> [mode] [ms] connect to hosts as another app (App Tracking Protection)
       verify.sh logcat
EOF
     exit 2 ;;
esac
