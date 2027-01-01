# Needs: pip install bpy pillow imageio numpy, and a font for the signs (see render.py). About 20 minutes.
cd "$(dirname "$0")"; mkdir -p out
for v in city "city night" bend copper mercy iron orchard; do set -- $v; n=$1; [ -n "$2" ] && n=$1-night
python3 -W ignore render.py $1 1 40 out/$n $2 2>&1 | grep -E "^(all|Trace|.*Error|  File)"; python3 post.py out/$n out/$n.jpg $2; echo done $n; done
python3 night.py
