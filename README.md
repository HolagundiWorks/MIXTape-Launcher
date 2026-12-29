# MIXTape

<img src="docs/logo.svg" width="120" alt="The MIXTape logo: the two wheels of a cassette in a dark pill, with a red arc round the right one">

MIXTape is an Android app that plays internet radio on a cassette. It was the MIXTape Launcher, a home screen that played
the music files on a phone; it is now an ordinary app that leaves the home screen alone and reads no files.

- **Stations** in thirteen groups: International, Hindi, Spanish, French, Korean, Kannada, Telugu, and the styles
  trance, hip-hop, classic rock, metal, classical and jazz.
- **The song playing** is shown on the screen above the cassette, with the artist and the station.
- **The wheels turn** while a station is heard, and stand still when it is stopped or connecting.
- **Play, stop, next and previous**, also from the notification, the lock screen and headset buttons, with the screen off.
- **Equalizer** with presets and three slots of your own.

## Using it

The screen looks like the front of a hi-fi. Its right side always stays: a needle meter, a volume knob to turn and the keys PLAY,
STOP, LIST and EQUALIZER. The left side shows the cassette, the stations or the equalizer: LIST opens the stations and EQUALIZER
the equalizer. PLAY, or a second press of the same key, goes back to the cassette.

The cassette in the deck is the player: tap it for the stations, which open at the one that plays; swipe it up for
the next station and down for the previous one, round the group of the station that plays. The door of the deck covers all of the
cassette but its window with the two wheels. The screen above it shows the station, the song and the
artist, which come in from the right and leave to the left. Back returns to the cassette from the other pages.

The equalizer has a fader for each of its ten bands, lit from zero to its cap. The switches below choose a preset or a slot of your
own; in your own slot, move the faders. An unused slot starts from the curve that is on, and a double tap sets a fader to zero.
Each band is heard as its fader shows, and the level is set so that a boost does not distort.

The SOUND CLEANER switch above the faders has three places. LIGHT and STRONG turn down hiss and rumble in the quiet parts, even out
the level a little and stop the peaks; STRONG also softens the highest tones, for weak streams. It uses Android's Dynamics
Processing effect and is left out before Android 9. It cannot bring back what a station left out of its stream.

The switch at the left of the volume knob changes the skin; the layout is the same in all three:

- **SILVER**: brushed metal, green pixels and a needle meter.
- **BLACK**: the black rubber of a portable CD player of around 1990, with calculator
  segments on an amber display, printed names, ribs to grip and raised rubber keys. Small signs beside the level bars show play and
  stop, whether the station names its songs, stereo, the preset of the equalizer and the place of the station in its group. The light
  behind the display goes down a few seconds after the last touch when the radio is stopped.
- **MODERN**: all flat, in white, grey and black with one red. The song, the station and the headings are written in dots, the
  song stands in a pill, the meter and the keys are circles, and a ring of dots on the dial shows the volume. A round display
  beside the song shows the flag of the country of the station. The wheels, drawn flat, turn in the round ends of a black
  pill. The deck, the presets of the equalizer, and the round meter with the dial below it are on white cards. All parts stand
  12 units apart.

Korean and Indian scripts, which the segments of BLACK and the dots of MODERN cannot show, keep an ordinary font.

Keys and switches click and give a short buzz under the finger, and the knob and the faders tick at each step. Each
skin has its own sounds: metal in SILVER, soft rubber in BLACK and clean electronic tones in MODERN. These sounds follow the
phone: they are silent in its silent and vibrate modes.

The needle, like the bars and the wave that replace it, is decoration: it swings while a
station is heard, higher with the volume, but does not measure the sound.

All stations lie in one long stack of cassettes, and the one that plays is ON AIR. The language or style in view is
marked at the side; tap another to go to its stations. ♪ marks
stations that name their songs.

The red bulb below the meter (in MODERN a flat dot beside it), marked LIVE, is lit while a station plays.
The song display tells when a station is being tuned in, does not answer or there is no internet. When the
connection drops, MIXTape waits for it and goes on by itself. A silent station is tried three times and then marked in the
list. Playing stops when headphones are unplugged or another app takes over the sound, and waits during a phone call. Live
radio cannot be paused: stopping leaves it and playing joins it again.

## Songs

The song comes from the stream's own text (ICY metadata). Many stations send none, or only the name of a
programme: MIXTape then shows the programme or says that there is no song name, never a guess. Titles are written in title case. [NowPlaying.java](app/src/main/java/com/codex/carbonaudio/NowPlaying.java)
decides which is which.

## Stations

The list is [stations.txt](app/src/main/assets/stations.txt). It holds only streams that need no login or token, over HTTPS,
found through [Radio Browser](https://www.radio-browser.info), an open directory. All were checked on 27 December 2026:

| Group | Stations | Name their songs |
|---|---|---|
| International | 13 | 10 |
| Hindi | 12 | 8 |
| Spanish | 14 | 9 |
| French | 14 | 6 |
| Korean | 15 | 6 |
| Kannada | 16 | 0 |
| Telugu | 15 | 2 |
| Trance | 10 | 9 |
| Hip-Hop | 10 | 7 |
| Classic Rock | 10 | 7 |
| Metal | 10 | 9 |
| Classical | 10 | 9 |
| Jazz | 10 | 5 |

None of the Kannada stations names its songs: nearly all are Akashvani (All India Radio), which sends no text. The regional
Akashvani stations and Vividh Bharati come with a still picture, about 300 kbit/s or 135 MB an hour; most others use a third of that or less.
KBS, MBC and SBS of Korea are left out, as their streams need a token that expires or had no HTTPS address.

Stations change their addresses. `python tools/check-stations.py` hears each one for a few seconds and tells which still work.

## Building

Needs JDK 17 and the Android SDK (platform 36, build tools 35).

```
gradlew assembleDebug testDebugUnitTest
```

The APK is for Android 5.0 and later, on 32-bit and 64-bit ARM phones.

For a release, make a key once with `tools/New-ReleaseKey.ps1`. It asks for a password and puts the key and its settings into
`.mixtape` in your user folder, outside the repository. Then `gradlew assembleRelease` signs the APK with it; without a key the APK
comes out unsigned. Back the key up: an installed MIXTape can only be updated by an APK with the same key.

Developed by Holagundi Works · [office@hcworks.in](mailto:office@hcworks.in) · Made in Hosapete 🇮🇳

## Licence

MIXTape is free software under the GNU General Public License, version 2 or any later version; see [LICENSE](LICENSE). It began inside
a fork of [VLC for Android](https://code.videolan.org/videolan/vlc-android) and keeps its licence. Sound is played by VideoLAN's LibVLC
3.7.0, under the LGPL. [NOTICE](NOTICE) lists the parts by others and their licences.
The stations and their names belong to their broadcasters.
