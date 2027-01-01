"""Compares what the app's FFmpeg decoded on Android with desktop ffmpeg, per channel. Usage: check_decode.py play decoded"""
import pathlib
import subprocess
import sys

import numpy as np

play, decoded = map(pathlib.Path, sys.argv[1:3])


def desktop(path):
    """Everything the file holds, and the same without the extra 7.1 layer Media3's raw extractor leaves out."""
    decode = ["-map", "0:a:0", "-f", "f32le", "-"]
    yield subprocess.run(["ffmpeg", "-v", "quiet", "-i", str(path), *decode], capture_output=True).stdout
    if path.suffix == ".eac3":
        core = subprocess.run(["ffmpeg", "-v", "quiet", "-i", str(path), "-c", "copy", "-bsf:a", "eac3_core", "-f", "eac3", "-"], capture_output=True).stdout
        yield subprocess.run(["ffmpeg", "-v", "quiet", "-i", "-", *decode], input=core, capture_output=True).stdout


def common(path, want):
    """What the app must make of a layout whose channel count usually means other speakers."""
    layout = subprocess.run(["ffprobe", "-v", "quiet", "-show_entries", "stream=channel_layout", "-of", "csv=p=0", str(path)], capture_output=True, text=True).stdout.split()[0]
    half = np.sqrt(0.5)
    # Front left, front right, centre, bass, left surround, right surround, each as (source channel, gain).
    orders = {
        "3.0(back)": [(0, 1), (1, 1), None, None, (2, half), (2, half)],
        "4.0": [(0, 1), (1, 1), (2, 1), None, (3, half), (3, half)],
        "2.1": [(0, 1), (1, 1), None, (2, 1), None, None],
        "3.1": [(0, 1), (1, 1), (2, 1), (3, 1), None, None],
        "4.1": [(0, 1), (1, 1), (2, 1), (3, 1), (4, half), (4, half)],
    }
    return np.stack([np.zeros(len(want)) if entry is None else want[:, entry[0]] * entry[1] for entry in orders[layout]], 1)


bad = 0
for pcm in sorted(decoded.glob("*.pcm")):
    data = pcm.read_bytes()
    rate, channels, start = np.frombuffer(data[:12], "<i4")
    got = np.frombuffer(data[12:], "<f4").reshape(-1, channels).astype(float)
    best = None
    remixed = pcm.name.endswith(".layout.pcm")
    source = play / pcm.name.removesuffix(".layout.pcm").removesuffix(".pcm")
    for raw in desktop(source):
        want = np.frombuffer(raw, "<f4").astype(float)
        if remixed:
            width = np.frombuffer((decoded / (source.name + ".pcm")).read_bytes()[4:8], "<i4")[0]
            want = common(source, want[: len(want) // width * width].reshape(-1, width))
        want = want[: want.size // channels * channels].reshape(-1, channels)
        # The two may drop a different number of priming frames at the start.
        for shift in (0, 256, -256, 1536, -1536):
            reference = want[max(start + shift, 0):][: len(got)]
            if len(reference) < min(len(got), rate // 10):
                continue
            noise = 10 * np.log10(np.maximum(((got[: len(reference)] - reference) ** 2).mean(0), 1e-20)).max()
            best = noise if best is None else min(best, noise)
    ok = best is not None and best < -80
    bad += not ok
    print("DECODER", "ok " if ok else "BAD", pcm.stem, f"{channels} ch, {len(got)} frames, largest difference {best if best is None else round(best)} dB")
sys.exit(bad > 0)
