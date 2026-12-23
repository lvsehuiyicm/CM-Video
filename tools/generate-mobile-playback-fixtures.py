"""Generate small, original SUP/UDF fixtures. Requires pycdlib (pip install pycdlib)."""
import io
import struct
import subprocess
import tempfile
import argparse
from pathlib import Path
import pycdlib

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app-mobile/src/androidTest/assets/media3'


def segment(kind, data, seconds):
    pts = int(seconds * 90000)
    return b'PG' + struct.pack('>IIBH', pts, pts, kind, len(data)) + data


def composition(number, objects, epoch=False):
    return struct.pack('>HHBHBBBB', 192, 108, 0x10, number,
                       0x80 if epoch else 0, 0, 0, len(objects)) + b''.join(objects)


def obj(identifier, x, y, crop=None):
    data = struct.pack('>HBBHH', identifier, 0, 0x80 if crop else 0, x, y)
    return data + (struct.pack('>HHHH', *crop) if crop else b'')


def bitmap(identifier, color):
    rle = bytes([color]) * (16 * 8)
    return (struct.pack('>HBB', identifier, 0, 0xc0) +
            (len(rle) + 4).to_bytes(3, 'big') + struct.pack('>HH', 16, 8) + rle)


def make_sup():
    data = segment(0x16, composition(0, [obj(10, 48, 81), obj(11, 112, 81)], True), 1)
    data += segment(0x14, bytes([0, 0, 1, 255, 128, 128, 255, 2, 76, 255, 85, 255]), 1)
    data += segment(0x15, bitmap(10, 1), 1) + segment(0x15, bitmap(11, 2), 1)
    data += segment(0x80, b'', 1)
    # Reuse the epoch palette and bitmap; crop the moved composition object.
    data += segment(0x16, composition(1, [obj(10, 80, 70, (4, 0, 8, 8))]), 2)
    data += segment(0x80, b'', 2)
    data += segment(0x16, composition(2, []), 4) + segment(0x80, b'', 4)
    (ASSETS / 'bitmap-subtitles.sup').write_bytes(data)


def playlist(duration, clip_id):
    start = 32
    item = bytearray(36)
    struct.pack_into('>H', item, 0, len(item) - 2)
    item[2:7] = f'{clip_id:05}'.encode('ascii')
    item[7:11] = b'M2TS'
    item[12] = 1
    struct.pack_into('>II', item, 14, 0, duration * 45000)
    block = bytearray(10) + item
    struct.pack_into('>I', block, 0, len(block) - 4)
    struct.pack_into('>H', block, 6, 1)
    marks = bytearray(6 + 28)
    struct.pack_into('>IH', marks, 0, len(marks) - 4, 2)
    for index, seconds in enumerate((0, 30)):
        offset = 6 + index * 14
        marks[offset + 1] = 1
        struct.pack_into('>HI', marks, offset + 2, 0, seconds * 45000)
    header = bytearray(start)
    header[:8] = b'MPLS0100'
    struct.pack_into('>II', header, 8, start, start + len(block))
    return header + block + marks


def make_iso(ffmpeg):
    disc = pycdlib.PyCdlib()
    disc.new(udf='2.60')
    for folder in ('/BDMV', '/BDMV/PLAYLIST', '/BDMV/STREAM', '/BDMV/CLIPINF'):
        disc.add_directory(iso_path=folder, udf_path=folder)
    buffers = []

    def add(iso, udf, data):
        stream = io.BytesIO(data)
        buffers.append(stream)
        disc.add_fp(stream, len(data), iso_path=iso, udf_path=udf)

    add('/BDMV/INDEX.BDM;1', '/BDMV/index.bdmv', b'INDX0200' + bytes(32))
    for number, duration in ((1, 60), (2, 120)):
        add(f'/BDMV/PLAYLIST/{number:05}.MPL;1',
            f'/BDMV/PLAYLIST/{number:05}.mpls', playlist(duration, number))
        with tempfile.TemporaryDirectory() as temp:
            clip = Path(temp) / 'tone.ts'
            subprocess.run([ffmpeg, '-v', 'error', '-f', 'lavfi', '-i',
                            f'sine=frequency=440:sample_rate=16000:duration={duration}',
                            '-c:a', 'aac', '-b:a', '16k', '-f', 'mpegts', str(clip)], check=True)
            ts = clip.read_bytes()
        assert len(ts) % 188 == 0
        m2ts = b''.join(bytes(4) + ts[pos:pos + 188] for pos in range(0, len(ts), 188))
        add(f'/BDMV/STREAM/{number:05}.M2T;1', f'/BDMV/STREAM/{number:05}.m2ts', m2ts)
    disc.write(str(ASSETS / 'chapters-and-editions.iso'))
    disc.close()


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--ffmpeg', default='ffmpeg')
    args = parser.parse_args()
    make_sup()
    make_iso(args.ffmpeg)
