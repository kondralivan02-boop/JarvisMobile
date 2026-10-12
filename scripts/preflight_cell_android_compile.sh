#!/usr/bin/env bash
# Disposable worktree, compile-only CELL-05.9 Android candidate.
# Does not modify active checkout, action dispatch, OwnerGate, main or installed APK.
set -euo pipefail

JARVIS_BASE='3b6f51bc741634633671c57396d73cdcd5c52de2'
CELL_SOURCE='a0f809afad99e8a3098df7eda86985d0afedca03'

fail() { printf 'BLOCKED: %s\n' "$*" >&2; exit 1; }
for tool in git python3 java tar mktemp; do
  command -v "$tool" >/dev/null 2>&1 || fail "missing required tool: $tool"
done
repo="$(git rev-parse --show-toplevel 2>/dev/null)" || fail 'run from a real JarvisMobile git checkout'
cd "$repo"
git cat-file -e "${JARVIS_BASE}^{commit}" || fail "missing pinned Jarvis commit: $JARVIS_BASE"
git cat-file -e "${CELL_SOURCE}^{commit}" || fail "missing pinned Cell commit: $CELL_SOURCE (fetch research ref first)"

sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/workspaces/.android-sdk}}"
[[ -f "$sdk/platforms/android-37.0/android.jar" ]] || fail "Android SDK android-37.0 missing in $sdk; run .devcontainer/setup-android.sh in Codex"
export ANDROID_SDK_ROOT="$sdk" ANDROID_HOME="$sdk"

scratch="$(mktemp -d "${TMPDIR:-/tmp}/jarvis-cell-preflight.XXXXXXXX")"
worktree="$scratch/checkout"
cleanup() {
  git -C "$repo" worktree remove --force "$worktree" >/dev/null 2>&1 || true
  rm -rf -- "$scratch"
}
trap cleanup EXIT

git worktree add --detach --quiet "$worktree" "$JARVIS_BASE" || fail 'cannot create isolated worktree'
git archive "$CELL_SOURCE" cell-research | tar -xf - -C "$worktree" || fail 'cannot stage pinned Cell research files'
cd "$worktree"

# CELL-05.9 includes confirmed CLOUD follow-up and queue-barrier privacy erase.
# Fail closed if a caller stages obsolete CELL-05.8 sources without erase barrier.
grep -q 'fun recordConfirmedCloudLocalResult(' cell-research/android-memory/src/AcceptedReceiptBridge.kt ||
  fail 'pinned Cell tree lacks confirmed-cloud bridge method'
grep -q 'fun recordConfirmedCloudLocalResult(' cell-research/android-memory/src/LabEvidenceReceiptPort.kt ||
  fail 'pinned Cell tree lacks confirmed-cloud receipt port'
[[ -f cell-research/android-memory/tests/ConfirmedCloudFollowUpJvmTest.kt ]] ||
  fail 'pinned Cell tree lacks confirmed-cloud regression test'
grep -q 'fun eraseHistoryAsync()' cell-research/android-memory/src/BoundedExperienceWriter.kt ||
  fail 'pinned Cell tree lacks CELL-05.9 erase queue barrier'
[[ -f cell-research/android-memory/tests/EraseQueueBarrierJvmTest.kt ]] ||
  fail 'pinned Cell tree lacks CELL-05.9 erase queue regression'
grep -q 'EraseQueueBarrierJvmTest' cell-research/android-memory/test_host.sh ||
  fail 'pinned Cell host suite does not execute the CELL-05.9 barrier tests'

printf 'JARVIS_BASE=%s\nCELL_SOURCE=%s\n' "$(git rev-parse HEAD)" "$CELL_SOURCE"
python3 cell-research/android-memory/contract_guard.py --jarvis-root "$worktree" --snapshot cell05_3 || fail 'static contract drift; no auto-repin'

cell_src='cell-research/android-memory'
main_dst='app/src/lab/java/io/jarvis/mobile/cellresearch'
android_dst="$main_dst/android"
mkdir -p "$main_dst" "$android_dst"
for name in ExperienceJournal JarvisReceiptMapper AcceptedReceiptBridge BoundedExperienceWriter LabEvidenceReceiptPort; do
  dest="$main_dst/$name.kt"
  [[ ! -e "$dest" ]] || fail "destination already exists: $dest"
  cp "$cell_src/src/$name.kt" "$dest"
done
for name in LabExperienceFactory LabExperienceRuntime; do
  dest="$android_dst/$name.kt"
  [[ ! -e "$dest" ]] || fail "destination already exists: $dest"
  cp "$cell_src/android/$name.kt" "$dest"
done

# No Cell recorder may be referenced by the normal Android/main source set.
if grep -R -l 'io.jarvis.mobile.cellresearch' app/src/main --include='*.kt' 2>/dev/null | grep -q .; then
  fail 'unexpected Cell integration in app/src/main; compile-only means no hooks'
fi

# These checks run against real, pinned Jarvis classes in this disposable checkout.
if [[ "${CELL_RUN_HOST_TESTS:-1}" == 1 ]]; then
  bash "$cell_src/test_host.sh"
  bash "$cell_src/test_android_stub.sh"
  bash "$cell_src/test_gcm_host.sh"
  bash "$cell_src/test_journal_races.sh"
fi

[[ -x ./gradlew ]] || fail 'missing executable Gradle wrapper'
./gradlew --no-daemon :app:compileLabKotlin
printf 'PASS: compile-only Lab candidate; NO APK, signature or device test performed.\n'
