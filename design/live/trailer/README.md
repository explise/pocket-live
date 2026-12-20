# Café invitation

[Play the film](concept.mp4) · [Poster](poster.jpg)

30 seconds at 1920 × 1080, 30 fps. Original vector animation with an instrumental stereo score. The conversation, map, travel estimate and reminder are fictional. This is a motion study of a possible flow across Android apps. No messages were sent or reminders scheduled. Pocket Live is a working name.

| Time | Story |
| --- | --- |
| 00–05 | A notification becomes a Spanish café invitation. |
| 05–14 | The assistant translates it and offers a Spanish draft proposing 7:30. |
| 14–20 | The proposed meeting time and an 18-minute walk suggest leaving by 7:12. |
| 20–25 | A reminder five minutes before departure lands at 7:07. |
| 25–30 | The wave and three-stroke symbol return for the closing line. |

Run `bash build.sh` from this directory with a C++17 compiler, pkg-config, Cairo, FreeType, Python 3 with NumPy and SciPy, and FFmpeg with libx264. The script uses the Android project's local fonts. Edit `film.cpp` for typography, animation and timing, and `score.py` for music and sound cues. Rebuilding replaces the MP4 and poster.
