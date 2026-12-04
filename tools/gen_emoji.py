#!/usr/bin/env python3
"""Build app/src/main/assets/emoji.txt from Unicode's emoji-test.txt.

Usage: python3 tools/gen_emoji.py path/to/emoji-test.txt app/src/main/assets/emoji.txt

Output format (UTF-8):
  @Group name
  <emoji>\t<name>\t<skin tone variants separated by spaces>
Only fully-qualified emoji are kept; skin-tone variants are folded into their base emoji.
"""
import sys

TONES = {chr(c) for c in range(0x1F3FB, 0x1F400)}


def main(src: str, dst: str) -> None:
    groups: list[tuple[str, list[list[str]]]] = []
    index: dict[str, list[str]] = {}
    group = None
    for line in open(src, encoding="utf-8"):
        line = line.rstrip("\n")
        if line.startswith("# group:"):
            name = line.split(":", 1)[1].strip()
            if name == "Component":
                group = None
                continue
            group = (name, [])
            groups.append(group)
            continue
        if group is None or not line or line.startswith("#"):
            continue
        codes, rest = line.split(";", 1)
        status, comment = rest.split("#", 1)
        if status.strip() != "fully-qualified":
            continue
        emoji = "".join(chr(int(c, 16)) for c in codes.split())
        # comment: " 😀 E1.0 grinning face"
        name = comment.strip().split(" ", 2)[2] if len(comment.strip().split(" ", 2)) == 3 else ""
        base = "".join(ch for ch in emoji if ch not in TONES)
        if base != emoji and base in index:
            index[base].append(emoji)
            continue
        entry = [emoji, name]
        index[emoji] = entry
        group[1].append(entry)

    with open(dst, "w", encoding="utf-8") as out:
        for name, entries in groups:
            out.write(f"@{name}\n")
            for e in entries:
                out.write(f"{e[0]}\t{e[1]}\t{' '.join(e[2:])}\n")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
