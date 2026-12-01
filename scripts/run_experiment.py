#!/usr/bin/env python3
"""
Builds one compiled variant of a Java program per option configuration,
runs the SootUp Driver on all of them, then compares the call graphs.

Option fixing (approach A): each option is a static boolean field. For a
configuration we rewrite its declaration to `static final boolean X = true/false;`
and recompile. javac then removes dead branches, so SootUp's CHA call graph
only contains methods reachable under that configuration.

Example (from the project root):
  python3 scripts/run_experiment.py \
      --src example/src --options example/options.json \
      --entry-class Application --work work_example
"""
import argparse
import csv
import itertools
import json
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def rel(p):
    """Path relative to the project root with forward slashes (avoids spaces in absolute paths)."""
    return Path(os.path.relpath(str(p), str(ROOT))).as_posix()


def cfg_name(on):
    return "cfg_" + ("none" if not on else "+".join(sorted(on)))


def subsets(names, mode):
    if mode == "all":
        for k in range(len(names) + 1):
            for c in itertools.combinations(names, k):
                yield frozenset(c)
    else:  # pairs: baseline, singles, pairs
        for k in range(3):
            for c in itertools.combinations(names, k):
                yield frozenset(c)


def rewrite_option(text, field, value):
    # static boolean FIELD;   or   static boolean FIELD = something;
    pat = re.compile(r"\bstatic\s+(?:final\s+)?boolean\s+" + re.escape(field) + r"\s*(?:=\s*[^;]+)?;")
    new, n = pat.subn("static final boolean %s = %s;" % (field, "true" if value else "false"), text)
    if n == 0:
        raise SystemExit("Could not find a 'static boolean %s' declaration. "
                         "Declare each option in its own statement." % field)
    return new


def build_variant(src, options, on, variant_dir, javac_cp):
    src_copy = variant_dir / "src"
    classes = variant_dir / "classes"
    if variant_dir.exists():
        shutil.rmtree(variant_dir)
    shutil.copytree(src, src_copy)
    classes.mkdir(parents=True)

    for opt in options:
        f = src_copy / opt["file"]
        f.write_text(rewrite_option(f.read_text(encoding="utf-8"), opt["field"], opt["name"] in on),
                     encoding="utf-8")

    files = [str(p) for p in src_copy.rglob("*.java")]
    argfile = variant_dir / "files.txt"
    argfile.write_text("\n".join('"%s"' % Path(f).as_posix() for f in files), encoding="utf-8")
    cmd = ["javac", "-nowarn", "-proc:none", "-encoding", "UTF-8", "-d", str(classes)]
    if javac_cp:
        cmd += ["-cp", javac_cp]
    cmd.append("@" + argfile.as_posix())
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode != 0:
        raise SystemExit("javac failed for %s:\n%s\n(If an option is assigned elsewhere, "
                         "'final' will not compile; see README.)" % (variant_dir.name, r.stderr))
    return classes


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--src", required=True, help="Java source root of the subject program")
    ap.add_argument("--options", required=True, help="options.json")
    ap.add_argument("--entry-class", required=True, help="class with public static void main")
    ap.add_argument("--work", required=True, help="working/output directory")
    ap.add_argument("--classpath", default="", help="extra jars for javac and SootUp (':'-separated)")
    ap.add_argument("--mode", choices=["all", "pairs"], default=None,
                    help="all = all 2^n configs (ground truth), pairs = 1+n+C(n,2) only")
    ap.add_argument("--render", action="store_true",
                    help="render each .dot to .png with Graphviz 'dot' (needs Graphviz installed)")
    ap.add_argument("--skip-build", action="store_true", help="reuse existing variants")
    a = ap.parse_args()

    src = Path(a.src).resolve()
    work = Path(a.work).resolve()
    options = json.loads(Path(a.options).read_text())
    names = [o["name"] for o in options]
    mode = a.mode or ("all" if len(names) <= 12 else "pairs")
    configs = list(subsets(names, mode))
    print("Options: %d, mode: %s, graphs to build: %d" % (len(names), mode, len(configs)))

    # 1. Build variants
    pairs_args = []
    for on in configs:
        name = cfg_name(on)
        vdir = work / "variants" / name
        if not a.skip_build:
            classes = build_variant(src, options, on, vdir, a.classpath)
        else:
            classes = vdir / "classes"
        pairs_args.append("%s=%s" % (name, rel(classes)))
    print("Built %d variants" % len(configs))

    # 2. Run SootUp driver once over all variants (timings are in-process)
    out = work / "graphs"
    exec_args = " ".join([a.entry_class, rel(out)] + pairs_args)
    env = dict(os.environ)
    if a.classpath:
        env["EXTRA_CP"] = a.classpath
    mvn = shutil.which("mvn") or "mvn"
    r = subprocess.run([mvn, "-q", "compile", "exec:java", "-Dexec.args=" + exec_args],
                       cwd=ROOT, env=env)
    if r.returncode != 0:
        raise SystemExit("Driver failed (see output above).")

    if a.render:
        dot = shutil.which("dot")
        if not dot:
            print("Graphviz 'dot' not found on PATH; skipping rendering.")
        else:
            for f in sorted(out.glob("*.dot")):
                subprocess.run([dot, "-Tpng", str(f), "-o", str(f.with_suffix(".png"))])
            print("Rendered PNGs to %s" % out)

    # 3. Analysis
    M = {}
    for on in configs:
        M[on] = set((out / (cfg_name(on) + ".txt")).read_text().splitlines())

    base = M[frozenset()]
    J = {}
    for i, j in itertools.combinations(names, 2):
        J[(i, j)] = M[frozenset([i, j])] - (base | M[frozenset([i])] | M[frozenset([j])])

    lines = []
    lines.append("== Graph sizes (reachable methods) ==")
    lines.append("baseline: %d" % len(base))
    singles = [len(M[frozenset([n])]) for n in names]
    pairsz = [len(M[frozenset(p)]) for p in itertools.combinations(names, 2)]
    lines.append("single options: min %d, max %d" % (min(singles), max(singles)))
    if pairsz:
        lines.append("pairs: min %d, max %d" % (min(pairsz), max(pairsz)))

    lines.append("\n== |J_ij| per pair ==")
    empty = 0
    with open(work / "J_pairs.csv", "w", newline="") as fh:
        w = csv.writer(fh)
        w.writerow(["option_i", "option_j", "size", "methods"])
        for (i, j), s in J.items():
            w.writerow([i, j, len(s), " | ".join(sorted(s))])
            lines.append("%s + %s: %d" % (i, j, len(s)))
            if not s:
                empty += 1
    lines.append("pairs with J_ij empty (deprioritized): %d of %d" % (empty, len(J)))

    # timings
    t = {}
    with open(out / "timings.csv") as fh:
        for row in csv.DictReader(fh):
            t[row["name"]] = int(row["millis"])
    pair_names = [cfg_name(c) for c in subsets(names, "pairs")]
    lines.append("\n== Time ==")
    lines.append("pair analysis: %d graphs, %d ms" % (len(pair_names), sum(t[n] for n in pair_names)))
    if mode == "all":
        lines.append("exhaustive: %d graphs, %d ms" % (len(t), sum(t.values())))

    # ground truth (needs all configurations)
    if mode == "all":
        allmethods = set().union(*M.values())
        pair_gt = {p: set() for p in J}
        three_plus = set()
        for m in allmethods - base:
            E = [c for c in configs if m in M[c]]
            minimal = [c for c in E if not any(d < c for d in E)]
            if any(len(c) == 1 for c in minimal):
                continue  # controlled by a single option
            sizes = {len(c) for c in minimal}
            if 2 in sizes:
                for c in minimal:
                    if len(c) == 2:
                        pair_gt[tuple(sorted(c, key=names.index))].add(m)
            else:
                three_plus.add(m)

        # non-monotone methods: enabling one more option removes the method
        nonmono = set()
        for c in configs:
            for o in names:
                if o in c:
                    continue
                bigger = c | {o}
                nonmono |= (M[c] - M[bigger])

        both = sum(len(J[p] & pair_gt[p]) for p in J)
        j_only = sum(len(J[p] - pair_gt[p]) for p in J)
        gt_only = sum(len(pair_gt[p] - J[p]) for p in J)
        lines.append("\n== Agreement with exhaustive enumeration ==")
        lines.append("method-pair findings in both: %d" % both)
        lines.append("found by pair analysis only: %d" % j_only)
        lines.append("found by exhaustive only (pair-level): %d" % gt_only)
        lines.append("methods whose smallest enabling set has 3+ options (missed): %d" % len(three_plus))
        lines.append("methods that disappear when an option is turned on (suppression, missed): %d" % len(nonmono))
        lines.append("NOTE: the pair graphs are a subset of the exhaustive graphs, so pair-level "
                     "agreement is expected by construction. The informative numbers are the "
                     "misses and the cost.")

    text = "\n".join(lines)
    (work / "summary.txt").write_text(text)
    print("\n" + text)
    print("\nWrote %s and %s" % (work / "summary.txt", work / "J_pairs.csv"))


if __name__ == "__main__":
    main()