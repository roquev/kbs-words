#!/usr/bin/env python3
"""Construit les lexiques embarqués de KBS WORDS à partir de sources libres.

Usage :
    python3 -I build_lexicons.py --libreoffice DIR --frequency DIR \
        --oewn DIR --omw DIR --out app/src/main/assets

Produit, pour fr / en / es :
    lex/<lang>.kbslex   graphe de mots (DAWG) + classe de fréquence par mot
    dico/<lang>.db      formes, lemmes, catégories, définitions, synonymes
    lex/stats.json      effectifs réellement produits
"""
import argparse
import json
import os
import re
import sqlite3
import struct
import unicodedata
from collections import defaultdict

LANGS = ("fr", "en", "es")

# Alphabet interne : l'ordre fixe l'index de lettre utilisé par le moteur Kotlin.
ALPHABETS = {
    "fr": list("ABCDEFGHIJKLMNOPQRSTUVWXYZ"),
    "en": list("ABCDEFGHIJKLMNOPQRSTUVWXYZ"),
    "es": list("ABCDEFGHIJKLMNÑOPQRSTUVWXYZ") + ["CH", "LL", "RR"],
}

# Insultes racistes / homophobes retirées des mots jouables.
BLOCKED = {
    "fr": {"negre", "negres", "negresse", "negresses", "negro", "negros", "bougnoule", "bougnoules",
           "youpin", "youpins", "youpine", "youpines", "bicot", "bicots", "bamboula", "bamboulas",
           "tapette", "tarlouze", "tarlouzes", "pede", "pedes", "gouine", "gouines", "chinetoque",
           "chinetoques", "raton", "ratonnade"} - {"raton", "ratonnade", "tapette"},
    "en": {"nigger", "niggers", "nigga", "niggas", "faggot", "faggots", "kike", "kikes", "spic",
           "spics", "chink", "chinks", "wetback", "wetbacks", "tranny", "trannies"},
    "es": {"sudaca", "sudacas", "maricon", "maricones"},
}
# Mots vulgaires : acceptés au jeu, mais jamais proposés par l'IA ni par le Génie.
VULGAR = {
    "fr": {"con", "cons", "conne", "connes", "connard", "connards", "connasse", "salope", "salopes",
           "salaud", "salauds", "pute", "putes", "putain", "bite", "bites", "couille", "couilles",
           "encule", "encules", "enculer", "niquer", "nique", "merde", "merdes", "chier", "foutre",
           "bordel", "pisse", "petasse", "pouffiasse"},
    "en": {"fuck", "fucks", "fucked", "fucker", "fucking", "shit", "shits", "cunt", "cunts", "cock",
           "cocks", "dick", "dicks", "bitch", "bitches", "whore", "whores", "slut", "sluts", "piss",
           "asshole", "bastard", "bollocks", "wank", "wanker", "twat"},
    "es": {"puta", "putas", "puto", "putos", "joder", "coño", "mierda", "polla", "pollas",
           "cabron", "cabrones", "follar", "gilipollas", "carajo", "verga"},
}
VOWELLESS_OK = {"fr": {"pff", "pfff", "psst", "pst", "brr", "grr", "hmm"},
                "en": {"brr", "grr", "hmm", "mm", "psst", "pst", "shh", "tsk", "pfft"},
                "es": set()}
ABBREV = {
    "fr": set("etc bd cf av ap pdg svp stp ok ab ac ad ae al ed oe op ud avr cit dec div dpi env fig "
              "nov oct sep rel rem ref zoe hab".split()),
    "en": set("etc vs ie eg mr mrs dr jr sr st ft lb oz ap av cu yd yr ju ii iii iv vi vii viii ix "
              "xii xiii xiv xv xvi xvii xviii xix xx xxi xci xli lii lvi lxi adj adv aka amt amu atm "
              "avg bpi cir deg doz dpi enc exp ext fwy inc ind inf isl liq mka obj odt ogg opp oxt "
              "ppi qty rel rte seq tov uhf ult wav xpi corp dept govt approx assoc misc intl natl "
              "blvd sgt capt kph mph rpm lbs pkwy hrs mfg mfr mgr pvt qtr recd secy supt vols wpm".split()),
    "es": set("etc sr sra ud uds ad ap av ed ej ib abc adv avd cgo cia cta cte dto dir doc fca gta hab "
              "hna hno imp ing izq lda ldo nro pta pza rdo rte sig sta sto tpo vda vta vto xto".split()),
}


def fold(word, lang):
    """Réduit un mot écrit aux lettres jouables (majuscules, sans accents)."""
    w = word.lower().replace("œ", "oe").replace("æ", "ae")
    out = []
    for ch in unicodedata.normalize("NFC", w):
        if lang == "es" and ch == "ñ":
            out.append("Ñ")
            continue
        base = "".join(c for c in unicodedata.normalize("NFD", ch) if not unicodedata.combining(c))
        out.append(base.upper())
    s = "".join(out)
    alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ" + ("Ñ" if lang == "es" else "")
    if not s or any(c not in alphabet for c in s):
        return None
    return s


def tiles(key, lang):
    """Découpe une clé en index de tuiles (CH, LL, RR sont des tuiles en espagnol)."""
    alpha = ALPHABETS[lang]
    index = {a: i for i, a in enumerate(alpha)}
    out = []
    i = 0
    while i < len(key):
        two = key[i:i + 2]
        if lang == "es" and two in ("CH", "LL", "RR"):
            out.append(index[two])
            i += 2
        else:
            out.append(index[key[i]])
            i += 1
    return bytes(out)


# --------------------------------------------------------------------------
# Expansion des dictionnaires Hunspell
# --------------------------------------------------------------------------
class Affix:
    def __init__(self, path):
        self.flag_mode = "char"
        self.sfx = defaultdict(list)
        self.pfx = defaultdict(list)
        self.cross = {}
        self.special = {}
        self.aliases = []
        raw = open(path, "rb").read()
        enc = "utf-8"
        m = re.search(rb"^SET\s+(\S+)", raw, re.M)
        if m and m.group(1).upper() != b"UTF-8":
            enc = m.group(1).decode()
        self.encoding = enc
        lines = raw.decode(enc, "replace").splitlines()
        for line in lines:
            p = line.split()
            if not p:
                continue
            if p[0] == "FLAG":
                self.flag_mode = p[1].lower()
            elif p[0] in ("NEEDAFFIX", "FORBIDDENWORD", "CIRCUMFIX", "KEEPCASE",
                          "NOSUGGEST", "ONLYINCOMPOUND", "PSEUDOROOT"):
                self.special[p[0]] = p[1]
            elif p[0] == "AF" and len(p) > 1 and not p[1].isdigit():
                self.aliases.append(p[1])
        for line in lines:
            p = line.split()
            if len(p) < 4 or p[0] not in ("SFX", "PFX"):
                continue
            kind, flag = p[0], p[1]
            if len(p) == 4 and p[2] in ("Y", "N") and p[3].isdigit():
                self.cross[(kind, flag)] = p[2] == "Y"
                continue
            strip = "" if p[2] == "0" else p[2]
            add, cont = p[3], ""
            if "/" in add:
                add, cont = add.split("/", 1)
            add = "" if add == "0" else add
            cond = p[4] if len(p) > 4 else "."
            if "'" in add or "’" in add:
                continue  # élisions : jamais jouables
            rx = self._condition(cond)
            rx = re.compile(rx + "$" if kind == "SFX" else "^" + rx)
            (self.sfx if kind == "SFX" else self.pfx)[flag].append((strip, add, self.flags(cont), rx))

    @staticmethod
    def _condition(cond):
        if cond == ".":
            return ""
        out, i = [], 0
        while i < len(cond):
            c = cond[i]
            if c == "[":
                j = cond.index("]", i)
                body = cond[i + 1:j]
                neg = body.startswith("^")
                if neg:
                    body = body[1:]
                out.append("[" + ("^" if neg else "") + re.escape(body) + "]")
                i = j + 1
            else:
                out.append("." if c == "." else re.escape(c))
                i += 1
        return "".join(out)

    def flags(self, s):
        if not s:
            return ()
        if self.aliases and s.isdigit():
            s = self.aliases[int(s) - 1]
        if self.flag_mode == "long":
            return tuple(s[i:i + 2] for i in range(0, len(s), 2))
        if self.flag_mode == "num":
            return tuple(s.split(","))
        return tuple(s)


def expand(dic_path, aff, lang, verb_min_rules=20):
    """Renvoie (formes -> ensemble de lemmes, lemmes verbaux)."""
    need = {aff.special.get("NEEDAFFIX"), aff.special.get("PSEUDOROOT")} - {None}
    forbidden_flag = aff.special.get("FORBIDDENWORD")
    circum = aff.special.get("CIRCUMFIX")
    keep = aff.special.get("KEEPCASE")
    compound = aff.special.get("ONLYINCOMPOUND")
    forms = defaultdict(set)
    forbidden = set()
    verbs = set()
    text = open(dic_path, "rb").read().decode(aff.encoding, "replace").splitlines()
    for line in text[1:]:
        if not line or line[0] in "#\t ":
            continue
        entry = line.split()[0] if "\t" not in line else line.split("\t")[0].split()[0]
        word, _, flagstr = entry.partition("/")
        word = unicodedata.normalize("NFC", word)
        flags = aff.flags(flagstr)
        if not word or word != word.lower():
            continue  # noms propres, sigles
        if not all(c.isalpha() for c in word):
            continue
        if keep and keep in flags and lang == "fr":
            continue  # symboles d'unités
        if compound and compound in flags:
            continue
        if forbidden_flag and forbidden_flag in flags:
            forbidden.add(word)
            continue
        if any(len(aff.sfx.get(f, ())) >= verb_min_rules for f in flags) and re.search(r"(er|ir|re|oir|ar|ír)$", word):
            verbs.add(word)

        produced = []  # (forme, flags de continuation, croisable)
        if not (need & set(flags)):
            produced.append((word, (), True))
        for f in flags:
            for strip, add, cont, rx in aff.sfx.get(f, ()):
                if strip and not word.endswith(strip):
                    continue
                if not rx.search(word):
                    continue
                d = (word[:-len(strip)] if strip else word) + add
                if circum and circum in cont:
                    continue
                cross = aff.cross.get(("SFX", f), False)
                if not (need & set(cont)):
                    produced.append((d, cont, cross))
                for f2 in cont:  # second niveau de suffixes
                    for s2, a2, c2, r2 in aff.sfx.get(f2, ()):
                        if (s2 and not d.endswith(s2)) or not r2.search(d):
                            continue
                        produced.append(((d[:-len(s2)] if s2 else d) + a2, c2, cross))
        prefixed = []
        for form, cont, cross in produced:
            for f in set(flags) | set(cont):
                if f not in aff.pfx or (form != word and not (cross and aff.cross.get(("PFX", f), False))):
                    continue
                for strip, add, pc, rx in aff.pfx[f]:
                    if (strip and not form.startswith(strip)) or not rx.search(form):
                        continue
                    if circum and circum in pc:
                        continue
                    prefixed.append((add + form[len(strip):], pc))
        for form, _, _ in produced:
            forms[form].add(word)
        for form, _ in prefixed:
            forms[form].add(word)
    for w in forbidden:
        forms.pop(w, None)
    return forms, verbs


# --------------------------------------------------------------------------
# DAWG
# --------------------------------------------------------------------------
class Node:
    __slots__ = ("edges", "final", "_sig")

    def __init__(self):
        self.edges = {}
        self.final = False
        self._sig = None

    def signature(self):
        if self._sig is None:
            self._sig = (self.final, tuple((k, id(v)) for k, v in sorted(self.edges.items())))
        return self._sig


def build_dawg(words):
    root = Node()
    register = {}
    unchecked = []  # (parent, lettre, enfant)
    prev = b""

    def minimize(down_to):
        while len(unchecked) > down_to:
            parent, letter, child = unchecked.pop()
            sig = child.signature()
            if sig in register:
                parent.edges[letter] = register[sig]
            else:
                register[sig] = child

    for w in words:
        common = 0
        for a, b in zip(w, prev):
            if a != b:
                break
            common += 1
        minimize(common)
        node = unchecked[-1][2] if unchecked else root
        for letter in w[common:]:
            nxt = Node()
            node.edges[letter] = nxt
            unchecked.append((node, letter, nxt))
            node = nxt
        node.final = True
        prev = w
    minimize(0)
    return root


def serialize_dawg(root):
    offsets = {}
    order = [root]
    offsets[id(root)] = 1
    size = 1 + len(root.edges)
    i = 0
    while i < len(order):
        node = order[i]
        i += 1
        for _, child in sorted(node.edges.items()):
            if child.edges and id(child) not in offsets:
                offsets[id(child)] = size
                size += len(child.edges)
                order.append(child)
    edges = [0] * size
    for node in order:
        base = offsets[id(node)]
        items = sorted(node.edges.items())
        for j, (letter, child) in enumerate(items):
            v = letter & 31
            if child.final:
                v |= 1 << 5
            if j == len(items) - 1:
                v |= 1 << 6
            if child.edges:
                v |= offsets[id(child)] << 7
            edges[base + j] = v
    return edges


# Classes de fréquence : 1 = très courant ... 8 = rare
TIER_LIMITS = (2500, 6000, 11000, 18000, 30000, 50000, 120000)


def tier_of(rank):
    for t, limit in enumerate(TIER_LIMITS, start=1):
        if rank <= limit:
            return t
    return 8


def load_frequency(path, lang):
    counts = defaultdict(int)
    with open(path, encoding="utf-8") as f:
        for line in f:
            parts = line.split()
            if len(parts) != 2:
                continue
            k = fold(parts[0], lang)
            if k:
                counts[k] += int(parts[1])
    ranked = sorted(counts, key=lambda k: -counts[k])
    return {k: i + 1 for i, k in enumerate(ranked)}


# --------------------------------------------------------------------------
# Informations lexicales (catégories, définitions, synonymes, exemples)
# --------------------------------------------------------------------------
def new_info():
    return {"pos": [], "def": [], "syn": [], "ex": []}


def add_unique(lst, value, limit):
    if value and value not in lst and len(lst) < limit:
        lst.append(value)


POS_NAMES = {
    "fr": {"n": "nom", "v": "verbe", "a": "adjectif", "s": "adjectif", "r": "adverbe"},
    "en": {"n": "noun", "v": "verb", "a": "adjective", "s": "adjective", "r": "adverb"},
    "es": {"n": "sustantivo", "v": "verbo", "a": "adjetivo", "s": "adjetivo", "r": "adverbio"},
}


def read_thesaurus(path, lang, info):
    raw = open(path, "rb").read()
    enc = raw.split(b"\n", 1)[0].decode("ascii", "replace").strip()
    lines = raw.decode(enc, "replace").splitlines()[1:]
    i = 0
    fr_pos = {"nom": "nom", "verbe": "verbe", "adjectif": "adjectif", "adverbe": "adverbe",
              "noun": "noun", "verb": "verb", "adj": "adjective", "adv": "adverb",
              "preposition": "préposition", "interjection": "interjection", "pronom": "pronom",
              "conjonction": "conjonction"}
    while i < len(lines):
        head, _, n = lines[i].rpartition("|")
        if not n.isdigit():
            i += 1
            continue
        word = unicodedata.normalize("NFC", head)
        for sense in lines[i + 1:i + 1 + int(n)]:
            parts = sense.split("|")
            tag = parts[0].strip("()").lower()
            entry = info[word]
            if tag in fr_pos:
                add_unique(entry["pos"], fr_pos[tag], 3)
            for s in parts[1:]:
                if "(" in s and not s.endswith("(synonym)"):
                    continue
                add_unique(entry["syn"], s.strip(), 10)
        i += 1 + int(n)


def read_tab_wordnet(path, prefix, lang, info):
    synsets = defaultdict(lambda: {"lemma": [], "def": [], "exe": []})
    with open(path, encoding="utf-8") as f:
        for line in f:
            p = line.rstrip("\n").split("\t")
            if len(p) < 3 or not p[1].startswith(prefix + ":"):
                continue
            kind = p[1].split(":")[1]
            value = unicodedata.normalize("NFC", p[-1].strip())
            synsets[p[0]][kind].append(value)
    for sid, s in synsets.items():
        pos = POS_NAMES[lang].get(sid[-1])
        for lemma in s["lemma"]:
            if "_" in lemma or " " in lemma:
                continue
            e = info[lemma]
            add_unique(e["pos"], pos, 3)
            for d in s["def"]:
                add_unique(e["def"], f"({pos}) {d}", 3)
            for x in s["exe"]:
                add_unique(e["ex"], x, 2)
            for other in s["lemma"]:
                if other != lemma:
                    add_unique(e["syn"], other.replace("_", " "), 10)


def read_oewn(directory, info):
    import yaml
    loader = getattr(yaml, "CSafeLoader", yaml.SafeLoader)
    src = os.path.join(directory, "src", "yaml")
    synsets = {}
    for name in sorted(os.listdir(src)):
        if name.split(".")[0] in ("noun", "verb", "adj", "adv") and name.endswith(".yaml"):
            with open(os.path.join(src, name), encoding="utf-8") as f:
                synsets.update(yaml.load(f, Loader=loader))
    for name in sorted(os.listdir(src)):
        if not (name.startswith("entries-") and name.endswith(".yaml")):
            continue
        with open(os.path.join(src, name), encoding="utf-8") as f:
            data = yaml.load(f, Loader=loader) or {}
        for lemma, by_pos in data.items():
            lemma = str(lemma)
            if lemma != lemma.lower() or " " in lemma:
                continue
            e = info[lemma]
            for pos_code, body in by_pos.items():
                pos = POS_NAMES["en"].get(str(pos_code)[0])
                if not pos:
                    continue
                add_unique(e["pos"], pos, 3)
                for k, sense in enumerate(body.get("sense", [])[:2]):
                    syn = synsets.get(sense.get("synset"))
                    if not syn:
                        continue
                    for d in syn.get("definition", [])[:1]:
                        add_unique(e["def"], f"({pos}) {d}", 4)
                    for x in syn.get("example", [])[:1]:
                        add_unique(e["ex"], x if isinstance(x, str) else x.get("text", ""), 2)
                    for m in syn.get("members", []):
                        if str(m) != lemma:
                            add_unique(e["syn"], str(m), 10)


def polite(word, lang):
    parts = re.split(r"[ '\u2019-]+", word.lower())
    for p in parts:
        k = fold(p, lang)
        if k and (k.lower() in VULGAR[lang] or k.lower() in BLOCKED[lang]):
            return False
    return True


def write_db(path, lang, forms, lemmas, info, verbs, meta):
    if os.path.exists(path):
        os.remove(path)
    db = sqlite3.connect(path)
    db.execute("PRAGMA page_size=4096")
    db.execute("CREATE TABLE lemmas(id INTEGER PRIMARY KEY, w TEXT NOT NULL, pos TEXT, def TEXT, syn TEXT, ex TEXT)")
    db.execute("CREATE TABLE forms(k TEXT NOT NULL, f TEXT NOT NULL, l INTEGER NOT NULL)")
    db.execute("CREATE TABLE meta(k TEXT PRIMARY KEY, v TEXT)")
    ids = {}
    for i, lemma in enumerate(sorted(lemmas), start=1):
        ids[lemma] = i
        e = info.get(lemma) or new_info()
        pos = list(e["pos"])
        if lemma in verbs:
            v = POS_NAMES[lang]["v"]
            if v in pos:
                pos.remove(v)
            pos.insert(0, v)
        db.execute("INSERT INTO lemmas VALUES(?,?,?,?,?,?)", (
            i, lemma, ", ".join(pos) or None, "\n".join(e["def"]) or None,
            ", ".join(x.replace("\x9c", "œ") for x in e["syn"] if polite(x, lang)) or None,
            "\n".join(e["ex"]) or None))
    rows = sorted((k, f, ids[l]) for (k, f), ls in forms.items() for l in ls)
    db.executemany("INSERT INTO forms VALUES(?,?,?)", rows)
    db.executemany("INSERT INTO meta VALUES(?,?)", meta.items())
    db.execute("CREATE INDEX forms_k ON forms(k)")
    db.execute("CREATE INDEX forms_l ON forms(l)")
    db.commit()
    db.execute("VACUUM")
    db.close()


def main():
    ap = argparse.ArgumentParser()
    for name in ("libreoffice", "frequency", "oewn", "omw", "out"):
        ap.add_argument("--" + name, required=True)
    ap.add_argument("--only", choices=LANGS)
    args = ap.parse_args()
    lo = args.libreoffice
    sources = {
        "fr": [("fr_FR/dictionaries/fr.dic", "fr_FR/dictionaries/fr.aff")],
        "en": [("en/en_US.dic", "en/en_US.aff"), ("en/en_GB.dic", "en/en_GB.aff")],
        "es": [("es/es_ES.dic", "es/es_ES.aff")],
    }
    thesauri = {"fr": "fr_FR/dictionaries/thes_fr.dat", "en": "en/th_en_US_v2.dat", "es": "es/th_es_v2.dat"}
    os.makedirs(os.path.join(args.out, "lex"), exist_ok=True)
    os.makedirs(os.path.join(args.out, "dico"), exist_ok=True)
    stats_path = os.path.join(args.out, "lex", "stats.json")
    stats = json.load(open(stats_path)) if os.path.exists(stats_path) else {}

    for lang in ([args.only] if args.only else LANGS):
        raw_forms = defaultdict(set)
        verbs = set()
        for dic, affp in sources[lang]:
            f, v = expand(os.path.join(lo, dic), Affix(os.path.join(lo, affp)), lang)
            for form, ls in f.items():
                raw_forms[form] |= ls
            verbs |= v
        forms = {}
        keys = {}  # clé -> lemmes
        for form, ls in raw_forms.items():
            k = fold(form, lang)
            if not k:
                continue
            n = len(tiles(k, lang))
            if n < 2 or n > 15:
                continue
            low = form.lower()
            plain = k.lower()
            if plain in BLOCKED[lang] or plain in ABBREV[lang]:
                continue
            if not re.search("[AEIOUY]", k) and plain not in VOWELLESS_OK[lang]:
                continue
            forms[(k, low)] = ls
            keys.setdefault(k, set()).update(ls)

        freq = load_frequency(os.path.join(args.frequency, "content/2018", lang, f"{lang}_50k.txt"), lang)
        ranked = []
        for k, ls in keys.items():
            r = freq.get(k, 10 ** 9)
            lr = min((freq.get(fold(l, lang) or "", 10 ** 9) for l in ls), default=10 ** 9)
            # une flexion d'un mot courant reste assez courante
            rank = min(r, lr * 3 + 4000) if lr < 10 ** 9 else r
            t = tier_of(rank) if rank < 10 ** 9 else 8
            if k.lower() in VULGAR[lang]:
                t = 9  # jouable, jamais proposé
            ranked.append((tiles(k, lang), t))
        ranked.sort()
        # deux clés différentes ne peuvent donner la même suite de tuiles
        words = [w for w, _ in ranked]
        assert len(words) == len(set(words))
        edges = serialize_dawg(build_dawg(words))
        alpha = ALPHABETS[lang]
        with open(os.path.join(args.out, "lex", f"{lang}.kbslex"), "wb") as f:
            f.write(b"KBSL")
            f.write(struct.pack(">HB", 1, len(alpha)))
            f.write(struct.pack(">I", len(edges)))
            f.write(struct.pack(">%dI" % len(edges), *edges))
            f.write(struct.pack(">I", len(words)))
            f.write(bytes(t for _, t in ranked))

        info = defaultdict(new_info)
        if lang == "en":
            read_oewn(args.oewn, info)
        elif lang == "es":
            read_tab_wordnet(os.path.join(args.omw, "wns/mcr/wn-data-spa.tab"), "spa", "es", info)
        else:
            read_tab_wordnet(os.path.join(args.omw, "wns/fra/wn-data-fra.tab"), "fra", "fr", info)
        read_thesaurus(os.path.join(lo, thesauri[lang]), lang, info)
        lemmas = set().union(*forms.values())
        counts = {"words": len(words), "edges": len(edges), "lemmas": len(lemmas),
                  "with_definition": sum(1 for l in lemmas if info.get(l, {}).get("def")),
                  "with_synonyms": sum(1 for l in lemmas if info.get(l, {}).get("syn")),
                  "tiers": {str(t): sum(1 for _, x in ranked if x == t) for t in range(1, 10)}}
        write_db(os.path.join(args.out, "dico", f"{lang}.db"), lang, forms, lemmas, info, verbs,
                 {"lang": lang, "version": "1", "words": str(len(words))})
        stats[lang] = counts
        print(lang, counts)
    with open(stats_path, "w") as f:
        json.dump(stats, f, indent=1)


if __name__ == "__main__":
    main()
