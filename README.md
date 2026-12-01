# CSCE 467 Project: option interactions with SootUp

SootUp builds every call graph. A small Python script builds one compiled
variant of the program per option configuration and compares the graphs.

## Requirements
- JDK 17 (`java -version` and `javac -version` must both work)
- Maven 3.9+ (`mvn -version`)
- Python 3.8+ (on Windows use `python` or `py` instead of `python3`; `javac` and `mvn` must be on PATH)

## Layout
- `pom.xml` - SootUp 3.0.1 dependencies and the exec plugin
- `src/main/java/edu/unl/csce467/Driver.java` - builds a CHA call graph per variant with SootUp
- `scripts/run_experiment.py` - builds variants, runs the driver, computes J_ij and comparisons
- Output per graph: `.txt` (reachable methods), `.dot` (Graphviz call graph); add `--render` to also make `.png` files (install Graphviz first)
- `example/` - the caching/logging example from Section II of the report

## Step 1: check that the project builds
    mvn -q compile
If the compiler reports "package ... does not exist" in `Driver.java`, only the
`import sootup...` lines need fixing. Find the right package for that class in
your IDE or the SootUp docs for your version. Also confirm the artifact names in
`pom.xml` exist on Maven Central for version 3.0.1.

## Step 2: run the small example
    python scripts/run_experiment.py --src example/src --options example/options.json --entry-class Application --work work_example

Expected: J for caching+logging contains `<Application: void logCacheStats()>`
and nothing else. Results are in `work_example/summary.txt` and `J_pairs.csv`.

## Step 3: run on Prevayler
1. Get a Prevayler build whose 8 options are static boolean fields (the
   configurable version from the benchmarks of Wong et al. / ConfigCrusher).
   Stock Prevayler has no such fields, so every configuration would give the
   same graph.
2. Write a harness class with `public static void main(String[] args)` that
   creates a Prevayler instance and runs representative operations. Put it in
   the Prevayler source root.
3. Copy `example/options.json` to `prevayler_options.json` and list the 8 options:
   `name`, `file` (path relative to the source root), `field` (the boolean field).
4. Run (add `--classpath a.jar:b.jar` for dependencies):

        python scripts/run_experiment.py --src /path/to/prevayler/src --options prevayler_options.json --entry-class your.harness.Main --work work_prevayler

This builds 256 variants (about 1 javac run each), so expect it to take a while.
`--mode pairs` builds only the 37 graphs. `--skip-build` reuses existing variants.

## Known limits of this setup
- Each option must be declared in its own statement: `static boolean name;`.
  Multi-variable declarations like `static boolean a, b;` are not rewritten.
- Making an option `final` fails to compile if code assigns to it elsewhere
  (for example a setter or command-line parsing). Remove or stub out those
  assignments in the copy being analyzed, and note it in the report.
- Only binary static fields are supported (as stated in the report's Scope paragraph).
- javac removes the dead branches when the field is a compile-time constant, so
  no custom SootUp interceptor is needed.
- The pair graphs are a subset of the 256 graphs, so pair-level agreement with
  exhaustive enumeration holds by construction. The informative results are the
  methods the pair analysis misses and the time saved.
- Keep `--work` inside the project folder (a relative name like `work_example`) so the driver gets space-free relative paths.
- Not fully tested here: the sandbox had no Maven access, so `Driver.java` has not
  been compiled against SootUp 3.0.1.