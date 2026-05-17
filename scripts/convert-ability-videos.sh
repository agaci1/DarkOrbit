#!/bin/sh
# Converts ability .mov files to H.264 MP4 for JavaFX Media (macOS avconvert).
set -e
cd "$(dirname "$0")/../Public"
for name in LaserBeam shockwave2; do
  if [ -f "${name}.mov" ]; then
    echo "Converting ${name}.mov -> ${name}.mp4"
    xcrun avconvert --source "${name}.mov" --preset Preset1280x720 --output "${name}.mp4" --replace
  fi
done
echo "Done. Rebuild the project (Build -> Rebuild Project)."
