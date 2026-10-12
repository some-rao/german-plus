#!/usr/bin/env python3
"""
Compile content/chapter_*/**.yaml -> app/src/main/assets/curriculum/chapter_*/*.json

The app reads JSON; authors (and the agents that write for them) work in YAML.
The YAML is the source of truth and the JSON is generated, so the wire format
never changes and the app needs no knowledge of this step at all.

Usage:
    python tools/content/build.py            # build + validate
    python tools/content/build.py --check    # validate only, write nothing
"""

from __future__ import annotations

import argparse
import datetime as _dt
import hashlib
import json
import re
import sys
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "content"
OUT = ROOT / "app" / "src" / "main" / "assets" / "curriculum"

SCHEMA_VERSION = 2

# The app never re-downloads a file whose version it already has
# (ContentSyncManager compares `bookkeeping.files[key] < version`), so a
# content change with no version change is a change nobody receives. Both
# versions are therefore derived here rather than edited by hand: a digest
# of what was actually generated decides whether a chapter moved.
HASHES_KEY = "contentHashes"

# ── Inline language spans ───────────────────────────────────────────────────
#
# Inside an English paragraph, a German term or phrase is wrapped explicitly:
#
#     text: heißen means {{de:be called}} — you use it to introduce yourself.
#
# The renderer parses the tag and draws the span in German styling (indigo,
# one type step up), so a gloss no longer reads as an unmarked colour change
# in the middle of a line. The paragraph's own `lang` still decides which
# CARD it lands in; the tag only decides how a fragment inside it looks.
#
# There is deliberately NO language detection here. Guessing whether a string
# is German is a heuristic that will always be wrong at the edges; marking it
# is a fact the author states. The validator therefore only checks that tags
# are well-formed — that is all it can honestly check.

TAG_RE = re.compile(r"\{\{\s*([a-z]+)\s*:\s*(.*?)\s*\}\}", re.DOTALL)
OPEN_RE = re.compile(r"\{\{")


def check_spans(where: str, text: str, rep: Report) -> None:
    """Reject malformed inline tags. No language guessing, by design."""
    depth = 0
    pos = 0
    for m in TAG_RE.finditer(text):
        before = text[pos:m.start()]
        if "{{" in before:
            rep.err(where, "unclosed or malformed inline tag before this point")
            return
        if m.group(1) not in ("de", "en"):
            rep.err(where, f"unknown inline tag {{{{{m.group(1)}:…}}}} — use {{{{de:…}}}}")
        if not m.group(2).strip():
            rep.err(where, "inline tag has empty content")
        pos = m.end()
        depth += 1
    tail = text[pos:]
    if "{{" in tail:
        rep.err(where, "unterminated inline tag — expected {{de:…}}")
    if "\\n" in text:
        rep.err(where, "literal \\n found — one paragraph is one entry")


# Kotlin enums — see Curriculum.kt. A value outside these is fatal to the
# file that contains it, not just to the one card.
PART_OF_SPEECH = {"NOUN", "VERB", "ADJECTIVE", "PHRASE", "OTHER"}
GENDERS = {"MASCULINE", "FEMININE", "NEUTER"}


# ── Banned stock phrasing (see GUIDE.md §3) ─────────────────────────────────

BANNED_PHRASES = [
    "trap:",
    "trap :",
    "learn every",
    "german never",
    "the part -und never",
]


def banned_hits(text: str) -> list[str]:
    low = text.lower()
    return [p for p in BANNED_PHRASES if p in low]


# ── Helpers ─────────────────────────────────────────────────────────────────

class Report:
    def __init__(self) -> None:
        self.errors: list[str] = []
        self.warnings: list[str] = []

    def err(self, where: str, msg: str) -> None:
        self.errors.append(f"{where}: {msg}")

    def warn(self, where: str, msg: str) -> None:
        self.warnings.append(f"{where}: {msg}")

    @property
    def ok(self) -> bool:
        return not self.errors


def load_yaml(path: Path, rep: Report) -> dict | None:
    try:
        data = yaml.safe_load(path.read_text(encoding="utf-8"))
    except yaml.YAMLError as exc:
        rep.err(str(path.relative_to(ROOT)), f"invalid YAML — {exc}")
        return None
    except UnicodeDecodeError as exc:
        rep.err(str(path.relative_to(ROOT)), f"not valid UTF-8 — {exc}")
        return None
    if not isinstance(data, dict):
        rep.err(str(path.relative_to(ROOT)), "top level must be a mapping")
        return None
    return data


def check_prose(where: str, paragraphs, rep: Report) -> None:
    """Structure only: lang/text present, tags well-formed. No guessing."""
    if not isinstance(paragraphs, list):
        rep.err(where, "paragraphs must be a list")
        return
    for i, p in enumerate(paragraphs):
        at = f"{where} #paragraphs[{i}]"
        if not isinstance(p, dict):
            rep.err(at, "must be a mapping with lang/text")
            continue
        lang = str(p.get("lang", "en"))
        text = p.get("text", "")
        if lang not in ("en", "de", "EN", "DE"):
            rep.err(at, f"lang must be 'en' or 'de', got {lang!r}")
        if not isinstance(text, str) or not text.strip():
            rep.err(at, "text must be a non-empty string")
            continue
        check_spans(at, text, rep)
        if lang.lower() == "en":
            hits = banned_hits(text)
            if hits:
                rep.err(at, f"stock phrasing {hits!r} — see GUIDE.md §3")


def check_builder(where: str, builder, rep: Report) -> None:
    if not isinstance(builder, dict):
        rep.err(where, "builder must be a mapping")
        return
    if not builder.get("solutionWords"):
        rep.err(where, "builder.solutionWords is required")
    if not builder.get("wordPool"):
        rep.err(where, "builder.wordPool is required")
    sol = builder.get("solutionWords") or []
    pool = builder.get("wordPool") or []
    missing = [w for w in sol if w not in pool]
    if missing:
        rep.err(where, f"solutionWords not present in wordPool: {missing}")


def check_concept(where: str, concept, rep: Report) -> None:
    if concept is None:
        return
    if not isinstance(concept, dict):
        rep.err(where, "concept must be a mapping")
        return
    rule = concept.get("rule", "")
    if not rule:
        rep.err(where, "concept.rule is required")
        return
    check_spans(f"{where}.rule", rule, rep)


def check_block(where: str, block: dict, seen_ids: set, word_ids: set, rep: Report) -> None:
    if not isinstance(block, dict):
        rep.err(where, "block must be a mapping")
        return

    btype = block.get("type")
    variant = str(block.get("variant", "")).upper()
    bid = block.get("id", "")

    if not btype:
        rep.err(where, "missing type")
        return
    if not bid:
        rep.err(where, "missing id")
    elif bid in seen_ids:
        rep.err(where, f"duplicate block id {bid!r}")
    else:
        seen_ids.add(bid)

    at = f"{where} [{btype}/{variant or '?'} id={bid}]"

    if "paragraphs" in block:
        check_prose(at, block.get("paragraphs"), rep)

    if btype == "EXERCISE":
        points = block.get("points")
        if not isinstance(points, int) or points <= 0:
            rep.err(at, f"points must be a positive integer, got {points!r}")
        check_concept(at, block.get("concept"), rep)

        if variant == "MULTIPLE_CHOICE":
            opts = block.get("options") or []
            if len(opts) < 2:
                rep.err(at, "MULTIPLE_CHOICE needs ≥2 options")
            ci = block.get("correctIndex", -1)
            if not isinstance(ci, int) or not (0 <= ci < len(opts)):
                rep.err(at, f"correctIndex {ci!r} out of range 0..{len(opts) - 1}")
        elif variant == "FILL_BLANK":
            items = block.get("items") or []
            if not items:
                rep.err(at, "FILL_BLANK needs items")
            for i, it in enumerate(items):
                if "___" not in str(it.get("sentence", "")):
                    rep.err(at, f"items[{i}].sentence must contain ___")
                if not it.get("answers"):
                    rep.err(at, f"items[{i}].answers is required")
        elif variant == "MATCH":
            if not block.get("pairs"):
                rep.err(at, "MATCH needs pairs")
        elif variant == "REORDER":
            check_builder(at, block.get("builder"), rep)
        else:
            rep.err(at, f"unknown EXERCISE variant {variant!r}")

        if not block.get("passage"):
            pass  # passage is a German stimulus; its language is the author's
        # to state, not something to infer.

    elif btype == "GRAMMAR":
        if not block.get("ruleHeadline"):
            rep.err(at, "GRAMMAR needs ruleHeadline")
        if not (block.get("paragraphs") or block.get("explanationEnglish")):
            rep.err(at, "GRAMMAR needs paragraphs or explanationEnglish")
        if not block.get("examples"):
            rep.warn(at, "GRAMMAR has no examples table")

    elif btype == "NOTE":
        if not block.get("title"):
            rep.err(at, "NOTE needs a title")
        if not (block.get("paragraphs") or block.get("bodyEnglish")):
            rep.err(at, "NOTE needs paragraphs or bodyEnglish")

    elif btype == "LESSON_PAGE":
        if not block.get("headline"):
            rep.err(at, "LESSON_PAGE needs a headline")
        turns = block.get("turns") or []
        for i, t in enumerate(turns):
            if not t.get("german"):
                rep.err(at, f"turns[{i}].german is required")

    elif btype == "EXAMPLES":
        if not block.get("items"):
            rep.err(at, "EXAMPLES needs items")
        for i, it in enumerate(block.get("items") or []):
            if not it.get("german") or not it.get("english"):
                rep.err(at, f"items[{i}] needs german and english")

    elif btype == "VOCAB":
        for wid in block.get("wordIds") or []:
            if wid not in word_ids:
                rep.err(at, f"wordIds references unknown word {wid!r}")

    elif btype == "SUMMARY":
        if not block.get("bullets") and not block.get("paragraphs"):
            rep.err(at, "SUMMARY needs bullets or paragraphs")
        for i, b in enumerate(block.get("bullets") or []):
            if not isinstance(b, str) or not b.strip():
                rep.err(at, f"bullets[{i}] must be a non-empty string")
                continue
            check_spans(f"{at}.bullets[{i}]", b, rep)

    elif btype == "PATTERN":
        if not block.get("formula"):
            rep.err(at, "PATTERN needs formula")

    elif btype not in ("WRITING", "BREAKDOWN"):
        rep.err(at, f"unknown block type {btype!r}")


def check_section(where: str, section: dict, word_ids: set, rep: Report) -> None:
    if section.get("schemaVersion", SCHEMA_VERSION) != SCHEMA_VERSION:
        rep.err(where, f"schemaVersion must be {SCHEMA_VERSION}")
    if not section.get("id"):
        rep.err(where, "missing id")
    if not section.get("title"):
        rep.err(where, "missing title")

    blocks = section.get("blocks")
    if not isinstance(blocks, list) or not blocks:
        rep.err(where, "section must have ≥1 block")
        return

    seen: set = set()
    for i, b in enumerate(blocks):
        check_block(f"{where}#blocks[{i}]", b, seen, word_ids, rep)

    prose_count = sum(
        1
        for b in blocks
        if isinstance(b, dict)
        and (b.get("paragraphs") or b.get("bodyEnglish") or b.get("explanationEnglish"))
    )
    if prose_count == 0:
        rep.err(where, "section has no prose paragraph at all")


def check_vocab(where: str, bank: dict, section_ids: set, rep: Report) -> set:
    words = bank.get("words")
    if not isinstance(words, list) or not words:
        rep.err(where, "vocab needs a words list")
        return set()

    # These decode straight into Kotlin enums — a typo here is not a
    # degraded card, it throws a SerializationException that takes the
    # WHOLE vocab file down (VocabBank has no tolerant deserializer).
    ids: set = set()
    for w in words:
        wid = w.get("id")
        if not wid:
            rep.err(where, "word missing id")
            continue
        if wid in ids:
            rep.err(where, f"duplicate word id {wid!r}")
        ids.add(wid)
        at = f"{where} [{wid}]"
        if not w.get("word"):
            rep.err(at, "missing word")
        if not w.get("meaningsEnglish"):
            rep.err(at, "missing meaningsEnglish")
        pos = w.get("partOfSpeech")
        if pos not in PART_OF_SPEECH:
            rep.err(at, f"partOfSpeech {pos!r} must be one of {sorted(PART_OF_SPEECH)}")
        gender = w.get("gender")
        if gender is not None and gender not in GENDERS:
            rep.err(at, f"gender {gender!r} must be one of {sorted(GENDERS)}")
        if pos == "NOUN":
            if w.get("article") not in ("der", "die", "das"):
                rep.err(at, f"a noun needs article der/die/das, got {w.get('article')!r}")
            if gender is None:
                rep.err(at, "a noun needs gender")
        for sid in w.get("sectionIds") or []:
            if sid not in section_ids:
                rep.err(at, f"sectionIds references unknown section {sid!r}")
    return ids


# ── Build ───────────────────────────────────────────────────────────────────

def dump_json(path: Path, data: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(
        json.dumps(data, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )


def build(check_only: bool) -> int:
    rep = Report()

    if not SRC.exists():
        print(f"no content source at {SRC}", file=sys.stderr)
        return 2

    chapters = sorted(p for p in SRC.iterdir() if p.is_dir())
    if not chapters:
        print("no chapters found under content/", file=sys.stderr)
        return 2

    written = 0
    generated: set[str] = set()   # every file this run intends to exist
    digests: dict[str, str] = {}  # chapter id -> digest of its generated JSON
    chapter_meta: list[dict] = [] # for the manifest
    for ch in chapters:
        ch_id = ch.name

        # vocab first — sections reference its word ids
        word_ids: set = set()
        vocab_path = ch / "vocab.yaml"
        if vocab_path.exists():
            vocab = load_yaml(vocab_path, rep)
            if vocab is not None:
                vocab.setdefault("schemaVersion", SCHEMA_VERSION)
                vocab.setdefault("chapterId", ch_id)
                # sectionIds are validated after we know the section ids
                pending_vocab = vocab
                word_ids = {w.get("id") for w in (vocab.get("words") or []) if w.get("id")}
        else:
            pending_vocab = None

        # sections
        sec_dir = ch / "sections"
        section_ids: set = set()
        sections_meta: list[dict] = []
        sec_files: list[Path] = sorted(sec_dir.glob("*.yaml")) if sec_dir.exists() else []

        if not sec_files:
            rep.err(ch_id, "no section YAML files found")
            continue

        for sf in sec_files:
            data = load_yaml(sf, rep)
            if data is None:
                continue
            rel = f"{ch_id}/sections/{sf.name}"
            check_section(rel, data, word_ids, rep)
            sid = data.get("id")
            if sid:
                if sid in section_ids:
                    rep.err(rel, f"duplicate section id {sid!r}")
                section_ids.add(sid)
            data.setdefault("schemaVersion", SCHEMA_VERSION)
            if not check_only:
                dump_json(OUT / ch_id / sf.with_suffix(".json").name, data)
                written += 1
            generated.add(f"{ch_id}/{sf.with_suffix('.json').name}")
            sections_meta.append(
                {
                    "id": data.get("id", ""),
                    "title": data.get("title", ""),
                    "file": sf.with_suffix(".json").name,
                    "version": int(data.get("version", 1)),
                    "estimatedMin": int(data.get("estimatedMin", 8)),
                }
            )

        # index
        index_path = ch / "index.yaml"
        if not index_path.exists():
            rep.err(ch_id, "missing index.yaml")
        else:
            index = load_yaml(index_path, rep)
            if index is not None:
                declared = [s.get("id") for s in (index.get("sections") or [])]
                if declared != [m["id"] for m in sections_meta]:
                    rep.err(
                        f"{ch_id}/index.yaml",
                        "sections list does not match the files on disk\n"
                        f"  index:     {declared}\n"
                        f"  on disk:   {[m['id'] for m in sections_meta]}",
                    )
                index.setdefault("schemaVersion", SCHEMA_VERSION)
                index.setdefault("chapterId", ch_id)
                # Kotlin has defaults for both, but an index that declares
                # them is self-describing — and ContentSyncManager reads
                # them to decide which files to fetch.
                index.setdefault("vocabFile", "vocab.json")
                index.setdefault("examFile", "exam.json")
                index["sections"] = sections_meta
                if not check_only:
                    dump_json(OUT / ch_id / "index.json", index)
                    written += 1
                    generated.add(f"{ch_id}/index.json")

        # vocab, now that section ids are known
        if pending_vocab is not None:
            bank_where = f"{ch_id}/vocab.yaml"
            check_vocab(bank_where, pending_vocab, section_ids, rep)
            if not check_only:
                dump_json(OUT / ch_id / "vocab.json", pending_vocab)
                written += 1
            generated.add(f"{ch_id}/vocab.json")

        # exam is optional — if there is no YAML, the existing JSON stands
        exam_path = ch / "exam.yaml"
        if exam_path.exists():
            exam = load_yaml(exam_path, rep)
            if exam is not None:
                exam.setdefault("schemaVersion", SCHEMA_VERSION)
                exam.setdefault("chapterId", ch_id)
                seen: set = set()
                for i, b in enumerate(exam.get("blocks") or []):
                    check_block(f"{ch_id}/exam.yaml#blocks[{i}]", b, seen, set(), rep)
                if not check_only:
                    dump_json(OUT / ch_id / "exam.json", exam)
                    written += 1
                generated.add(f"{ch_id}/exam.json")

        # ── digest ───────────────────────────────────────────────────────────
        # Covers everything this chapter produces, so a title tweak, a fixed
        # typo or a rewritten section all move the version exactly once.
        h = hashlib.sha256()
        for f in sorted(generated):
            if f.startswith(f"{ch_id}/"):
                p = OUT / f
                if p.exists():
                    h.update(f.encode("utf-8"))
                    h.update(p.read_bytes())
        digests[ch_id] = h.hexdigest()[:16]

        # Collect what the manifest needs from the index we just built.
        idx_for_manifest = None
        if index_path.exists():
            raw_idx = load_yaml(index_path, Report())  # already validated above
            if raw_idx is not None:
                idx_for_manifest = raw_idx
        if idx_for_manifest is not None:
            chapter_meta.append(
                {
                    "id": ch_id,
                    "number": int(idx_for_manifest.get("number", 0)),
                    "title": idx_for_manifest.get("titleGerman", ""),
                    "level": idx_for_manifest.get("level", "A1"),
                    "indexFile": f"{ch_id}/index.json",
                }
            )

    # ── manifest ─────────────────────────────────────────────────────────────
    # Built from the YAML that was just validated, never edited by hand.
    # `version` per chapter and `contentVersion` overall only move when the
    # generated bytes actually change: ContentSyncManager skips a file whose
    # version it has already seen, so an unchanged chapter must keep its
    # version (otherwise every client re-downloads the world) and a changed
    # one must bump it (otherwise no client ever receives the fix).
    manifest_path = OUT / "manifest.json"
    prev = {}
    if manifest_path.exists():
        try:
            prev = json.loads(manifest_path.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            prev = {}

    prev_hashes = prev.get(HASHES_KEY, {}) or {}
    prev_versions = {c.get("id"): c.get("version", 1) for c in prev.get("chapters", [])}
    prev_content_version = int(prev.get("contentVersion", 1))
    # A manifest with no digests predates this scheme, so nothing is known
    # about whether its bytes match. Assume they do not: an over-bump costs
    # one re-download, an under-bump means the update ships to nobody.
    migrating = not prev_hashes

    chapters_out = []
    for meta in sorted(chapter_meta, key=lambda m: m["number"]):
        cid = meta["id"]
        new_hash = digests.get(cid, "")
        known = cid in prev_hashes
        changed = not known or prev_hashes[cid] != new_hash
        version = int(prev_versions.get(cid, 1))
        if changed and (migrating or known):
            version += 1
        chapters_out.append({**meta, "version": version})

    any_changed = any(
        not prev_hashes.get(c["id"]) or prev_hashes[c["id"]] != digests.get(c["id"])
        for c in chapters_out
    )
    content_version = prev_content_version + 1 if any_changed else prev_content_version

    manifest = {
        "schemaVersion": SCHEMA_VERSION,
        "contentVersion": content_version,
        "lastUpdated": _dt.datetime.now(_dt.timezone.utc)
        .replace(microsecond=0)
        .isoformat()
        .replace("+00:00", "Z"),
        "remoteBaseUrl": prev.get(
            "remoteBaseUrl",
            "https://raw.githubusercontent.com/some-rao/curriculum-data/main/",
        ),
        "chapters": chapters_out,
        HASHES_KEY: {c["id"]: digests.get(c["id"], "") for c in chapters_out},
    }

    if not check_only:
        # `lastUpdated` moves on every run, so compare the manifest without
        # it — otherwise the file is rewritten even when nothing changed.
        def strip_ts(m: dict) -> dict:
            return {k: v for k, v in m.items() if k != "lastUpdated"}

        already = {}
        if manifest_path.exists():
            try:
                already = json.loads(manifest_path.read_text(encoding="utf-8"))
            except (OSError, ValueError):
                already = {}

        if strip_ts(already) != strip_ts(manifest):
            dump_json(manifest_path, manifest)
            written += 1

        # ── prune ──────────────────────────────────────────────────────────
        # A chapter restructured 4 sections into 10 leaves the old files on
        # disk; they are unreferenced but still shipped in the APK. Anything
        # under OUT that this run did not produce is a leftover.
        #
        # exam.json is exempt: exams are authored directly as JSON (there is
        # no exam.yaml), so a prune keyed on YAML sources would silently
        # delete every exam in the app.
        stale = [
            p
            for p in sorted(OUT.rglob("*.json"))
            if p.name not in ("manifest.json", "exam.json")
            and f"{p.parent.name}/{p.name}" not in generated
        ]
        for p in stale:
            p.unlink()
            print(f"PRUNED {p.relative_to(ROOT)}")

    # ── report ──────────────────────────────────────────────────────────────
    for w in rep.warnings:
        print(f"WARN  {w}")
    for e in rep.errors:
        print(f"ERROR {e}")

    if not rep.ok:
        print(f"\nFAILED — {len(rep.errors)} error(s), {len(rep.warnings)} warning(s)")
        return 1

    verb = "checked" if check_only else f"wrote {written} file(s) to"
    print(f"OK — {verb} {OUT.relative_to(ROOT)}  ({len(rep.warnings)} warning(s))")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true", help="validate only")
    args = ap.parse_args()
    return build(check_only=args.check)


if __name__ == "__main__":
    raise SystemExit(main())
