#!/usr/bin/env bash
# Run on the release runner after verifying and naming the signed artifact.
set -euo pipefail

notes=${1:?Missing release notes}
artifact=${2:?Missing signed artifact}
[[ -s "$artifact" ]] || { echo "Missing or empty release artifact" >&2; exit 1; }
for heading in "What's New" "Improvements & Fixes" "Verification & Integrity" "Installation"; do
  [[ $(grep -Fxc "## $heading" "$notes") == 1 ]] || { echo "Check heading $heading" >&2; exit 1; }
done
[[ $(grep -Fxc '<!-- signed-apk -->' "$notes") == 1 ]] || { echo "Expected one signed-apk marker" >&2; exit 1; }

name=$(basename "$artifact")
(
  cd "$(dirname "$artifact")"
  sha256sum "$name" > "$name.sha256"
  sha512sum "$name" > "$name.sha512"
  sha256sum -c "$name.sha256"
  sha512sum -c "$name.sha512"
)
size=$(stat -c %s "$artifact")
sha256=$(cut -d ' ' -f1 "$artifact.sha256")
sha512=$(cut -d ' ' -f1 "$artifact.sha512")

# Only the runner's copy changes. The repository keeps the marker for the next tag.
awk -v name="$name" -v size="$size" -v sha256="$sha256" -v sha512="$sha512" '
  $0 == "<!-- signed-apk -->" {
    print "| Signed APK | Details |"
    print "| --- | --- |"
    print "| File | `" name "` |"
    printf "| Size | %.2f MiB |\n", size / 1048576
    print "| SHA-256 | `" sha256 "` |"
    print ""
    print "<details><summary>SHA-512 and verification commands</summary>"
    print ""
    print "`" sha512 "`"
    print ""
    print "Download the APK and checksum files into the same folder, then run"
    print ""
    print "```bash"
    print "sha256sum -c " name ".sha256"
    print "sha512sum -c " name ".sha512"
    print "```"
    print ""
    print "</details>"
    next
  }
  { print }
' "$notes" > "$notes.rendered"
mv "$notes.rendered" "$notes"
