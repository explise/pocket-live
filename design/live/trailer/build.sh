#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
g++ -O3 -std=c++17 film.cpp -o film $(pkg-config --cflags --libs cairo freetype2)
python3 score.py
./film 1920 30 | ffmpeg -loglevel error -y -f rawvideo -pix_fmt bgra -s 1920x1080 -r 30 -i - -i score.wav -c:v libx264 -preset veryfast -crf 16 -pix_fmt yuv420p -c:a aac -b:a 256k -movflags +faststart concept.mp4
ffmpeg -loglevel error -ss 9.5 -i concept.mp4 -frames:v 1 -vf scale=960:-2 -q:v 2 -y poster.jpg
