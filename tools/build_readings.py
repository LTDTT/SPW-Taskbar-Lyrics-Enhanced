#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""从 JMdict 生成插件内置的「汉字词 → 假名读音」精简表。

数据来源：JMdict（Electronic Dictionary Research and Development Group）
https://www.edrdg.org/jmdict/j_jmdict.html
JMdict 采用 CC BY-SA 4.0 许可；本脚本生成的精简表是其衍生数据，
同样以 CC BY-SA 4.0 分发，署名见 THIRD-PARTY-NOTICES.txt。

保留**全部含汉字的词条**，同一词条重复出现时按频率标记强度选读音，
输出按词排序的 `词<TAB>读音` gzip 文本（约 1.9MB，运行时用紧凑索引读取，
不会展开成 20 多万个 String 对象）。

用法：
    python tools/build_readings.py [JMdict.gz 路径或 URL]
输出：
    src/main/resources/romaji/readings.tsv.gz
"""

import gzip
import io
import os
import re
import sys
import urllib.request
import xml.etree.ElementTree as ET

DEFAULT_URL = "http://ftp.edrdg.org/pub/Nihongo/JMdict.gz"
KANJIDIC_URL = "http://ftp.edrdg.org/pub/Nihongo/kanjidic2.xml.gz"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "src", "main", "resources", "romaji", "readings.tsv.gz")
OUT_KANJI = os.path.join(ROOT, "src", "main", "resources", "romaji", "japanese-kanji.txt.gz")

KANJI = re.compile(r"[\u3400-\u4DBF\u4E00-\u9FFF\uF900-\uFAFF]")
# 频率/常见度标记 → 权重
PRIORITY = {
    "ichi1": 5, "ichi2": 4, "news1": 5, "news2": 4,
    "spec1": 5, "spec2": 4, "gai1": 3, "gai2": 2, "nf": 1,
}


def priority_of(tags):
    best = 0
    for t in tags:
        t = (t or "").strip()
        if t in PRIORITY:
            best = max(best, PRIORITY[t])
        elif t.startswith("nf") and t[2:].isdigit():
            best = max(best, 2)
    return best


def download(url_or_path):
    if os.path.isfile(url_or_path):
        return url_or_path
    cache_dir = os.path.join(ROOT, ".cache")
    os.makedirs(cache_dir, exist_ok=True)
    dest = os.path.join(cache_dir, "JMdict.gz")
    if os.path.isfile(dest) and os.path.getsize(dest) > 1_000_000:
        print("使用缓存:", dest)
        return dest
    print("下载:", url_or_path)
    req = urllib.request.Request(url_or_path, headers={"User-Agent": "spw-build"})
    with urllib.request.urlopen(req, timeout=300) as r, open(dest, "wb") as f:
        while True:
            chunk = r.read(1 << 20)
            if not chunk:
                break
            f.write(chunk)
    print("下载完成:", os.path.getsize(dest), "bytes")
    return dest


def download_named(url, name):
    cache_dir = os.path.join(ROOT, ".cache")
    os.makedirs(cache_dir, exist_ok=True)
    dest = os.path.join(cache_dir, name)
    if os.path.isfile(dest) and os.path.getsize(dest) > 100_000:
        print("使用缓存:", dest)
        return dest
    print("下载:", url)
    req = urllib.request.Request(url, headers={"User-Agent": "spw-build"})
    with urllib.request.urlopen(req, timeout=300) as r, open(dest, "wb") as f:
        while True:
            chunk = r.read(1 << 20)
            if not chunk:
                break
            f.write(chunk)
    print("下载完成:", os.path.getsize(dest), "bytes")
    return dest


def load_single_kanji_readings():
    """KANJIDIC2 → 单字首选读音。

    单字多音词（空 = そら / から / あく…）光靠 JMdict 的频率标记分不出歌词里
    常用哪个；KANJIDIC2 的训读表按常用度排列，取**第一个无送假名的训读**，
    没有训读再取第一个音读。多字词仍用 JMdict（通常只有一个读音）。
    """
    path = download_named(KANJIDIC_URL, "kanjidic2.xml.gz")
    out = {}
    with gzip.open(path, "rb") as f:
        for event, elem in ET.iterparse(f, events=("end",)):
            if elem.tag != "character":
                continue
            literal = (elem.findtext("literal") or "").strip()
            rm = elem.find("reading_meaning")
            kun, on = [], []
            if rm is not None:
                for r in rm.findall("rmgroup/reading"):
                    typ = r.get("r_type")
                    val = (r.text or "").strip()
                    if not val:
                        continue
                    if typ == "ja_kun":
                        kun.append(val)
                    elif typ == "ja_on":
                        on.append(val)
            elem.clear()
            if len(literal) != 1:
                continue
            plain_kun = [k.replace(".", "") for k in kun if "." not in k]
            pick = None
            if plain_kun:
                pick = plain_kun[0]
            elif kun:
                pick = kun[0].split(".")[0]
            elif on:
                pick = on[0]
            if pick:
                out[literal] = pick
    print(f"KANJIDIC2 单字读音: {len(out)}")
    return out


def main():
    src = download(sys.argv[1] if len(sys.argv) > 1 else DEFAULT_URL)
    words = {}  # word -> (score, reading)
    total = 0
    kept = 0
    with gzip.open(src, "rb") as f:
        for event, elem in ET.iterparse(f, events=("end",)):
            if elem.tag != "entry":
                continue
            total += 1
            kebs = []
            for k in elem.findall("k_ele"):
                text = (k.findtext("keb") or "").strip()
                if not text:
                    continue
                tags = [p.text for p in k.findall("ke_pri")]
                kebs.append((text, priority_of(tags)))
            rebs = []
            for r in elem.findall("r_ele"):
                text = (r.findtext("reb") or "").strip()
                if not text:
                    continue
                tags = [p.text for p in r.findall("re_pri")]
                rebs.append((text, priority_of(tags)))
            elem.clear()
            if not kebs or not rebs:
                continue
            if not any(KANJI.search(w) for w, _ in kebs):
                continue
            reading = rebs[0][0]
            # 读音必须是假名（允许长音符与中点）
            if not re.fullmatch(r"[\u3041-\u3096\u30A1-\u30FA\u30FC\u30FBー]+", reading):
                continue
            for word, score in kebs:
                if not KANJI.search(word):
                    continue
                score = max(score, rebs[0][1])
                prev = words.get(word)
                if prev is None or score > prev[0]:
                    words[word] = (score, reading)
                    kept += 1

    single = load_single_kanji_readings()
    overridden = 0
    for ch, reading in single.items():
        if ch in words:
            words[ch] = (99, reading)
            overridden += 1
        else:
            words[ch] = (99, reading)
            overridden += 1
    print(f"单字读音覆盖: {overridden}")
    print(f"词条 {total}，保留 {len(words)}（含汉字；同词条按频率标记择优）")
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    lines = sorted(words.items(), key=lambda kv: kv[0])
    with gzip.open(OUT, "wb", compresslevel=9) as f:
        f.write(b"# JMdict derived readings, CC BY-SA 4.0, https://www.edrdg.org/\n")
        for word, (_score, reading) in lines:
            f.write(f"{word}\t{reading}\n".encode("utf-8"))
    print("写出:", OUT, os.path.getsize(OUT), "bytes")

    # 日文汉字字符集：中文简化字/繁体专用字不在其中，用来判定「这一行是中文」
    with gzip.open(OUT_KANJI, "wb", compresslevel=9) as f:
        f.write("# 日文汉字字符集（KANJIDIC2），每行一个字符\n".encode("utf-8"))
        for ch in sorted(single.keys()):
            f.write((ch + "\n").encode("utf-8"))
    print("写出:", OUT_KANJI, os.path.getsize(OUT_KANJI), "bytes")


if __name__ == "__main__":
    main()
