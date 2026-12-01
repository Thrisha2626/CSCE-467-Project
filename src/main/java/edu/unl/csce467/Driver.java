package edu.unl.csce467;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

// NOTE: package names below match SootUp 2.x/3.x as best we know. If the
// compiler reports "package does not exist", look up the class in your IDE
// (Ctrl+Space / Alt+Enter) or the SootUp docs and fix only these imports.
import sootup.callgraph.CallGraph;
import sootup.callgraph.CallGraphAlgorithm;
import sootup.callgraph.ClassHierarchyAnalysisAlgorithm;
import sootup.core.inputlocation.AnalysisInputLocation;
import sootup.core.signatures.MethodSignature;
import sootup.java.bytecode.frontend.inputlocation.JavaClassPathAnalysisInputLocation;
import sootup.java.bytecode.frontend.inputlocation.JrtFileSystemAnalysisInputLocation;
import sootup.java.core.views.JavaView;

/**
 * Builds one SootUp CHA call graph per compiled variant of a program.
 *
 * Usage:
 *   Driver <entryClass> <outDir> <name=classDir> [<name=classDir> ...]
 *
 * For every name=classDir pair it writes <outDir>/<name>.txt (one reachable
 * method signature per line, sorted), <outDir>/<name>.dot (Graphviz call graph),
 * and a row in <outDir>/timings.csv.
 *
 * Optional: set the environment variable EXTRA_CP to a path-separator-separated
 * list of jars/directories (e.g. library dependencies) to add to every analysis.
 *
 * This class is intentionally thin: all analysis is done by SootUp. Choosing
 * which options are on/off is done by scripts/run_experiment.py, which builds
 * one compiled variant per configuration.
 */
public class Driver {

    public static void main(String[] args) throws IOException {
        if (args.length < 3) {
            System.err.println("Usage: Driver <entryClass> <outDir> <name=classDir>...");
            System.exit(2);
        }
        String entryClass = args[0];
        Path outDir = Paths.get(args[1]);
        Files.createDirectories(outDir);

        List<String> extra = new ArrayList<>();
        String extraCp = System.getenv("EXTRA_CP");
        if (extraCp != null && !extraCp.isBlank()) {
            for (String p : extraCp.split(java.io.File.pathSeparator)) {
                if (!p.isBlank()) extra.add(p);
            }
        }

        // Warm-up (untimed) so JIT/class-loading cost is not charged to the first graph.
        String firstDir = args[2].substring(args[2].indexOf('=') + 1);
        buildCallGraph(entryClass, firstDir, extra);

        StringBuilder timings = new StringBuilder("name,millis,methods\n");
        for (int i = 2; i < args.length; i++) {
            int eq = args[i].indexOf('=');
            String name = args[i].substring(0, eq);
            String dir = args[i].substring(eq + 1);

            long start = System.nanoTime();
            CallGraph cg = buildCallGraph(entryClass, dir, extra);
            long millis = (System.nanoTime() - start) / 1_000_000;

            Set<String> methods = new TreeSet<>();
            for (MethodSignature s : cg.getMethodSignatures()) {
                methods.add(s.toString());
            }
            Files.write(outDir.resolve(name + ".txt"), methods);
            // Graphviz DOT export (not included in the timing above)
            Files.writeString(outDir.resolve(name + ".dot"),
                    cg.exportAsDot().collect(Collectors.joining("\n")));

            timings.append(name).append(',').append(millis).append(',')
                   .append(methods.size()).append('\n');
            System.out.println(name + ": " + methods.size() + " methods, " + millis + " ms");
        }
        Files.writeString(outDir.resolve("timings.csv"), timings.toString());
    }

    /** Builds a fresh view and a CHA call graph from the entry method. */
    static CallGraph buildCallGraph(String entryClass, String classDir, List<String> extra) {
        List<AnalysisInputLocation> locations = new ArrayList<>();
        locations.add(new JavaClassPathAnalysisInputLocation(classDir));
        for (String e : extra) {
            locations.add(new JavaClassPathAnalysisInputLocation(e));
        }
        // JDK classes (java.lang.Object, ...) so CHA can resolve library calls.
        locations.add(new JrtFileSystemAnalysisInputLocation());

        // Fresh view per configuration: SootUp caches method bodies per view.
        JavaView view = new JavaView(locations);

        MethodSignature entry = view.getIdentifierFactory().getMethodSignature(
                entryClass, "main", "void", List.of("java.lang.String[]"));

        CallGraphAlgorithm cha = new ClassHierarchyAnalysisAlgorithm(view);
        return cha.initialize(List.of(entry));
    }
}