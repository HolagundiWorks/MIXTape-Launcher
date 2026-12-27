"""Checks that every station of app/src/main/assets/stations.txt sends sound, and prints what it names as playing.

Needs Python 3.8 or later and curl, which comes with Windows. Nothing is kept: each stream is heard for a few seconds.
Usage: python tools/check-stations.py [group or part of a name]
"""
import concurrent.futures
import pathlib
import re
import subprocess
import sys
import urllib.parse

SECONDS = 12
LIST = pathlib.Path(__file__).parent.parent / 'app/src/main/assets/stations.txt'


def fetch(url, seconds=SECONDS):
    """The body, and the last headers with the final address. A live stream is cut off after the given seconds."""
    mark = b'\n~~end~~'
    done = subprocess.run(['curl', '-sSL', '--proto', '=https,http', '-m', str(seconds), '-A', 'MIXTape/2.0', '-H', 'Icy-MetaData: 1',
                           '-D', '-', '-w', mark.decode() + '%{http_code} %{url_effective}', url], capture_output=True)
    out, _, end = done.stdout.rpartition(mark)
    code, _, address = end.decode('utf8', 'replace').partition(' ')
    head = b''
    while re.match(rb'(HTTP/|ICY )', out):
        head, _, out = out.partition(b'\r\n\r\n')
    return code, address, head.decode('latin1').lower(), out


def sound(data):
    """Whether these bytes hold MPEG audio, AAC or an MPEG transport stream."""
    if data[:1] == b'G' and data[188:189] == b'G':
        return 'MPEG-TS'
    for i in range(min(len(data) - 1, 20000)):
        if data[i] == 0xFF and data[i + 1] & 0xF6 == 0xF0:
            return 'AAC'
        if data[i] == 0xFF and data[i + 1] & 0xE6 in (0xE2, 0xE4):
            return 'MP3'
    return None


def check(station):
    name, url = station[1], station[-1]
    code, address, head, body = fetch(url)
    if code != '200':
        return False, f'answer {code or "none"}', []
    if address.startswith('http:'):
        return False, 'sends the player on to an address without HTTPS', []
    if body.lstrip()[:7] == b'#EXTM3U':
        for _ in range(3):
            lines = [line.strip() for line in body.decode('utf8', 'replace').splitlines() if line.strip()]
            parts = [line for line in lines if not line.startswith('#')]
            if not parts:
                return False, 'empty playlist', []
            if '#EXT-X-ENDLIST' in lines:
                return False, 'not live', []
            # The last part but one, as the last can still be on its way.
            code, address, head, body = fetch(urllib.parse.urljoin(address, parts[max(0, len(parts) - 2)]), 20)
            if body.lstrip()[:7] != b'#EXTM3U':
                break
        kind = sound(body)
        return bool(kind) and len(body) > 4000, f'HLS {kind}, a part of {len(body) // 1024} KB', []
    interval = re.search(r'icy-metaint: *(\d+)', head)
    names = []
    audio = body
    if interval and int(interval[1]):
        step, at, audio = int(interval[1]), 0, b''
        while at + step < len(body):
            audio += body[at:at + step]
            size = body[at + step] * 16
            text = body[at + step + 1:at + step + 1 + size].decode('utf8', 'replace')
            found = re.search(r"StreamTitle='(.*?)';", text)
            if found and found[1].strip() and found[1] not in names:
                names.append(found[1])
            at += step + 1 + size
    kind = sound(audio)
    return bool(kind) and len(body) > 20000, f'{kind}, {len(body) // 1024} KB in {SECONDS} s', names


def main():
    sys.stdout.reconfigure(encoding='utf8')
    wanted = ' '.join(sys.argv[1:]).lower()
    stations = [re.split(r'\s*\|\s*', line.strip(), maxsplit=5) for line in LIST.read_text('utf8').splitlines()
                if line.strip() and not line.startswith('#')]
    stations = [one for one in stations if wanted in f'{one[0]} {one[1]}'.lower()]
    working = {}
    with concurrent.futures.ThreadPoolExecutor(24) as pool:
        for station, (ok, note, names) in zip(stations, pool.map(check, stations)):
            working.setdefault(station[0], []).append(ok)
            print(f'{"ok  " if ok else "FAIL"} {station[0]:14}{station[1]:34}{station[3]:10} {note}  {" / ".join(names)[:110]}')
    print()
    for group, results in working.items():
        print(f'{group}: {sum(results)} of {len(results)} work')
    return 0 if all(all(results) for results in working.values()) else 1


if __name__ == '__main__':
    sys.exit(main())
