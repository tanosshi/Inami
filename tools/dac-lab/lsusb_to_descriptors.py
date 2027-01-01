"""Rebuilds raw USB descriptors from `lsusb -v` text, for core/external-audio/src/test/resources/real-dacs.txt.

    python -I tools/dac-lab/lsusb_to_descriptors.py "Name of the DAC" dump.txt >> real-dacs.txt

lsusb prints every field but not the bytes. Field sizes follow from the USB naming rules, and each descriptor's own
bLength plus the configuration's wTotalLength prove the result; anything that does not add up is refused.
"""
import html
import re
import sys

FIELD = re.compile(r"^\s*((?:bcd|bma|bm|ba|id|b|w|i|d|t)[A-Z]\w*|MaxPower)\s*(?:[\[(]\s*\d+\s*[\])])?\s+(\S+)")
WIDE = {"bmFormats": 4, "bmChannelConfig": 4}


def value_of(name, text):
    if name == "MaxPower":
        return int(re.match(r"\d+", text).group()) // 2
    if name.startswith("bcd"):
        major, minor = text.split(".")
        return int(major, 16) << 8 | int(minor, 16)
    return int(text, 16) if text.lower().startswith("0x") else int(re.match(r"-?\d+", text).group())


def size_of(name):
    if name in WIDE:
        return WIDE[name]
    for prefix, size in (("bcd", 2), ("id", 2), ("w", 2), ("d", 4), ("t", 3)):
        if name.startswith(prefix) and (len(prefix) > 1 or name[1].isupper()):
            return size
    return 1


def encode(fields, padded=False):
    """One descriptor's bytes, or None when the printed fields cannot fill its bLength."""
    length = fields[0][1]
    sizes = [size_of(name) for name, _ in fields]
    missing = length - sum(sizes)
    flexible = [i for i, (name, _) in enumerate(fields) if name == "bmaControls"]
    if missing and flexible and missing % len(flexible) == 0:
        for i in flexible:
            sizes[i] += missing // len(flexible)
    elif missing:
        # UAC2 terminals carry two bytes of bmControls, every other unit one.
        for i, (name, _) in enumerate(fields):
            if name == "bmControls" and missing == 1:
                sizes[i] += 1
                missing -= 1
    if sum(sizes) != length and not (padded and sum(sizes) < length):
        return None
    return b"".join((v & (1 << 8 * s) - 1).to_bytes(s, "little") for (_, v), s in zip(fields, sizes)).ljust(length, b"\0")


def descriptors(text):
    current = None
    for line in text.splitlines():
        match = FIELD.match(line)
        if not match:
            if re.match(r"^\s*(Device Qualifier|Binary Object Store|Device Status)", line):
                break
            continue
        name, raw = match.groups()
        value = value_of(name, raw)
        if name == "bLength":
            if current:
                yield current
            current = []
        if current is not None:
            current.append((name, value))
    if current:
        yield current


def rebuild(text):
    # A dump may hold every device on the bus; the DAC is the first one with an audio stream.
    sections = re.split(r"(?=^\s*Device Descriptor:)", text, flags=re.M)
    text = next((section for section in sections if "AudioStreaming Interface" in section), text)
    device, configuration, subclass = None, b"", 0
    for fields in descriptors(text):
        named = dict(fields)
        kind = named.get("bDescriptorType")
        if kind == 4:
            subclass = named["bInterfaceSubClass"] if named["bInterfaceClass"] == 1 else 0
        if kind == 1:
            device = encode(fields)
            continue
        if kind == 2 and configuration:
            break
        encoded = encode(fields)
        if encoded is None:
            subtype = named.get("bDescriptorSubtype")
            audio = kind == 0x24 and subclass in (1, 2)
            # lsusb leaves out the end of mixer, processing and extension units, and of oversized format descriptors.
            if audio and (subtype in (4, 7, 8, 9) if subclass == 1 else subtype == 2):
                encoded = encode(fields, padded=True)
            elif not audio:
                # MIDI and vendor blocks are never read by the audio parser, so only their length matters.
                encoded = bytes([fields[0][1], kind]) + bytes(fields[0][1] - 2)
            if encoded is None:
                raise ValueError(f"cannot rebuild {fields}")
        configuration += encoded
    if device is None or not configuration:
        raise ValueError("no device or configuration descriptor")
    total = int.from_bytes(configuration[2:4], "little")
    if total != len(configuration):
        raise ValueError(f"rebuilt {len(configuration)} bytes, wTotalLength says {total}")
    return device + configuration


if __name__ == "__main__":
    dump = open(sys.argv[2], encoding="utf8", errors="replace").read()
    dump = html.unescape(re.sub(r"<[^>]+>", "", re.sub(r"<br\s*/?>", "\n", dump)))
    print(f"{sys.argv[1]}|{rebuild(dump).hex()}")
