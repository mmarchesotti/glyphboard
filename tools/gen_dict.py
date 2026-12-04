#!/usr/bin/env python3
"""Build a suggestion dictionary asset from a FrequencyWords list.

Usage: python3 tools/gen_dict.py <lang> en_50k.txt app/src/main/assets/dict_en.txt

Source lists: https://github.com/hermitdave/FrequencyWords (CC-BY-SA 4.0, built from OpenSubtitles).
Output: "<word>\t<frequency score 1..255>" lines, most frequent first. Words must be letters
(apostrophes allowed inside, for "don't" / "d'água"). Single letters other than real words are dropped.
"""
import math
import re
import sys

SINGLE_OK = {"en": {"a", "i"}, "pt": {"a", "e", "o", "é", "à"}}
# Only the language's real alphabet: subtitle data contains mis-encoded junk ("ûóãóúéìòµóãí").
LETTERS = {"en": "a-zA-Z", "pt": "a-zA-ZáàâãéêíóôõúüçÁÀÂÃÉÊÍÓÔÕÚÜÇ"}
LIMIT = 40000


def main(lang: str, src: str, dst: str) -> None:
    letters = LETTERS[lang]
    word_re = re.compile(rf"^[{letters}]+(?:'[{letters}]+)*$")
    rows = []
    for line in open(src, encoding="utf-8"):
        parts = line.split()
        if len(parts) != 2:
            continue
        word, count = parts[0], int(parts[1])
        if not word_re.match(word):
            continue
        if len(word) == 1 and word not in SINGLE_OK.get(lang, set()):
            continue
        if lang == "en" and word == "i":
            word = "I"
        rows.append((word, count))
        if len(rows) >= LIMIT:
            break
    top = math.log(rows[0][1])
    low = math.log(rows[-1][1])
    with open(dst, "w", encoding="utf-8") as out:
        for word, count in rows:
            score = 1 + int(254 * (math.log(count) - low) / (top - low))
            out.write(f"{word}\t{score}\n")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], sys.argv[3])
