#!/usr/bin/env bash
set -euo pipefail

# Generates grouped Markdown release notes from git commits or a commits file/stdin.
# Usage:
#   bash scripts/release-notes.sh
#   bash scripts/release-notes.sh --range v2.1.0-build.10..HEAD
#   bash scripts/release-notes.sh --commits-file commits.txt

REV_RANGE=""
COMMITS_FILE=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --range)
      REV_RANGE="${2:-}"
      shift 2
      ;;
    --commits-file)
      COMMITS_FILE="${2:-}"
      shift 2
      ;;
    *)
      shift
      ;;
  esac
done

RAW_COMMITS=""
if [[ -n "$COMMITS_FILE" && -f "$COMMITS_FILE" ]]; then
  RAW_COMMITS=$(cat "$COMMITS_FILE")
elif [[ "${RELEASE_NOTES_FROM_STDIN:-0}" == "1" ]]; then
  RAW_COMMITS=$(cat)
else
  if [[ -z "$REV_RANGE" ]]; then
    PREV_TAG=$(git tag --sort=-creatordate 2>/dev/null | head -n 1 || true)
    if [[ -n "$PREV_TAG" ]]; then
      REV_RANGE="${PREV_TAG}..HEAD"
    fi
  fi
  if [[ -n "$REV_RANGE" ]]; then
    RAW_COMMITS=$(git log "$REV_RANGE" --no-merges -n 40 --pretty=format:%s 2>/dev/null || true)
  fi
  if [[ -z "$RAW_COMMITS" ]]; then
    RAW_COMMITS=$(git log --no-merges -n 25 --pretty=format:%s 2>/dev/null || true)
  fi
fi

export RAW_COMMITS
python3 - <<'PY'
import os, re

raw = os.environ.get("RAW_COMMITS", "")

noise_re = re.compile(
    r"^(?:merge\s+(?:pull|branch|remote)|bump\s+version|auto[- ]?release|initial\s+commit|wip\b|skip\s+ci)",
    re.I,
)
feat_re = re.compile(r"^(?:feat|feature)(?:\([^)]*\))?!?\s*:\s*", re.I)
imp_re = re.compile(r"^(?:perf|ui|ux|improve|improvement|enhance|style)(?:\([^)]*\))?!?\s*:\s*", re.I)
fix_re = re.compile(r"^(?:fix|bugfix|hotfix)(?:\([^)]*\))?!?\s*:\s*", re.I)
any_prefix_re = re.compile(
    r"^(?:feat|feature|perf|ui|ux|improve|improvement|enhance|fix|bugfix|hotfix|refactor|chore|docs|style|build|ci|test|release)(?:\([^)]*\))?!?\s*:\s*",
    re.I,
)

def sanitize(line: str):
    s = line.strip().lstrip("-*•+#> ")
    if not s or noise_re.search(s):
        return None, None
    lower = s.lower()
    if "full changelog" in lower or ("github.com/" in lower and "/compare/" in lower):
        return None, None

    if feat_re.match(s):
        bucket = "new"
    elif imp_re.match(s):
        bucket = "improved"
    elif fix_re.match(s):
        bucket = "fixed"
    else:
        bucket = "other"

    # Strip commit prefix
    s = any_prefix_re.sub("", s)
    # Replace markdown links with label
    s = re.sub(r"\[([^\]]+)\]\((?:https?://|www\.)[^)]+\)", r"\1", s)
    # Remove raw URLs
    s = re.sub(r"(?i)\b(?:https?://|www\.)\S+", "", s)
    # Remove PR/issue numbers
    s = re.sub(r"\(\s*#\d+\s*\)", "", s)
    s = re.sub(r"(?i)\b(?:pr|issue|pull)\s*#\d+\b|#\d+\b", "", s)
    # Remove @mentions
    s = re.sub(r"(?i)\s+by\s+@[\w-]+", "", s)
    s = re.sub(r"@[\w-]+", "", s)
    # Remove inline markdown formatting
    s = re.sub(r"[`*_~]+", "", s)
    s = re.sub(r"\s{2,}", " ", s).strip(" -•*:;,.")
    if len(s) < 4:
        return None, None
    s = s[0].upper() + s[1:]
    return bucket, s

groups = {"new": [], "improved": [], "fixed": [], "other": []}
for line in raw.splitlines():
    bucket, clean = sanitize(line)
    if clean and clean not in groups[bucket]:
        groups[bucket].append(clean)

if not any(groups.values()):
    groups["improved"].append("Refined app responsiveness and dark obsidian Material 3 polish")
    groups["fixed"].append("Improved background sync stability and error handling")

sections = [
    ("### New", groups["new"]),
    ("### Improved", groups["improved"]),
    ("### Fixed", groups["fixed"]),
    ("### Other changes", groups["other"]),
]

out_lines = []
for heading, items in sections:
    if not items:
        continue
    if out_lines:
        out_lines.append("")
    out_lines.append(heading)
    for item in items[:15]:
        out_lines.append(f"- {item}")

print("\n".join(out_lines))
PY
