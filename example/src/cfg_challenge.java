/**
 * CHALLENGE 1 — Control Flow Graph (CFG) with Bugs
 *
 * This program is supposed to:
 *   1. Load the compiled `Example.class` file using SootUp.
 *   2. Find the method `add(int, int)` inside it.
 *   3. Build and print its Control Flow Graph (CFG).
 *
 * It currently does NOT work correctly. There are 3 bugs to find and fix.
 *
 * HINTS (reveal to students at your discretion):
 *   - Bug 1 is in how the classpath input location is configured.
 *   - Bug 2 is in how the method signature is constructed.
 *   - Bug 3 is in how the CFG is traversed.
 *
 * =============================================================
 * TARGET CLASS — save as Example.java and compile with: javac Example.java
 * =============================================================
 *
 * public class Example {
 *     public int add(int a, int b) {
 *         if (a > 0) {
 *             return a + b;
 *         } else {
 *             return b;
 *         }
 *     }
 * }
 *
 * =============================================================
 * DEPENDENCIES (Maven pom.xml excerpt):
 * =============================================================
 *
 * <dependency>
 *     <groupId>org.sootup.java</groupId>
 *     <artifactId>sootup.java.bytecode</artifactId>
 *     <version>1.3.0</version>
 * </dependency>
 * <dependency>
 *     <groupId>org.sootup.java</groupId>
 *     <artifactId>sootup.java.core</artifactId>
 *     <version>1.3.0</version>
 * </dependency>
 * <dependency>
 *     <groupId>org.sootup</groupId>
 *     <artifactId>sootup.core</artifactId>
 *     <version>1.3.0</version>
 * </dependency>
 *
 * =============================================================
 * HOW TO RUN (after fixing the bugs):
 *   javac Example.java
 *   javac -cp .:sootup-deps.jar CFGChallenge.java
 *   java  -cp .:sootup-deps.jar CFGChallenge
 * =============================================================
 */

import sootup.core.inputlocation.EagerInputLocation;          // BUG 1: Wrong import.
                                                               // EagerInputLocation is for
                                                               // manually pre-loaded classes,
                                                               // NOT for loading .class files
                                                               // from a directory.
                                                               // Fix: use
                                                               // JavaClassPathAnalysisInputLocation
import sootup.core.model.SootMethod;
import sootup.core.signatures.MethodSignature;
import sootup.core.types.ClassType;
import sootup.java.bytecode.inputlocation.JavaClassPathAnalysisInputLocation;
import sootup.java.core.JavaIdentifierFactory;
import sootup.java.core.JavaSootMethod;
import sootup.java.core.views.JavaView;
import sootup.core.graph.StmtGraph;
import sootup.core.jimple.common.stmt.Stmt;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

public class CFGChallenge {

    public static void main(String[] args) {

        // -------------------------------------------------------
        // STEP 1: Set up the input location (where .class files live)
        // -------------------------------------------------------

        // BUG 1: EagerInputLocation() takes pre-loaded bytecode — it does NOT
        // scan a directory for .class files. This will produce an empty view
        // and no classes will be found.
        //
        // FIX: Replace with:
        //   JavaClassPathAnalysisInputLocation inputLocation =
        //       new JavaClassPathAnalysisInputLocation(".");
        EagerInputLocation inputLocation = new EagerInputLocation(Collections.emptyList());

        JavaView view = new JavaView(List.of(inputLocation));

        // -------------------------------------------------------
        // STEP 2: Look up the target class and method
        // -------------------------------------------------------

        JavaIdentifierFactory factory = JavaIdentifierFactory.getInstance();
        ClassType classType = factory.getClassType("Example");

        // BUG 2: The parameter list is EMPTY — but add() takes two ints.
        // SootUp will fail to find the method and return an empty Optional.
        //
        // FIX: Replace the parameter list with:
        //   List.of("int", "int")
        MethodSignature methodSig = factory.getMethodSignature(
                classType,
                "add",
                "int",
                List.of()       // BUG 2: Should be List.of("int", "int")
        );

        Optional<JavaSootMethod> methodOpt = view.getMethod(methodSig);

        if (methodOpt.isEmpty()) {
            System.out.println("[ERROR] Method not found: " + methodSig);
            System.out.println("        Check that Example.class is on the classpath");
            System.out.println("        and that the method signature is correct.");
            return;
        }

        JavaSootMethod method = methodOpt.get();
        System.out.println("Found method: " + method.getSignature());

        // -------------------------------------------------------
        // STEP 3: Build and traverse the CFG
        // -------------------------------------------------------

        StmtGraph<?> cfg = method.getBody().getStmtGraph();

        System.out.println("\n--- CFG Blocks ---");

        // BUG 3: cfg.getNodes() does not exist in SootUp's StmtGraph API.
        // StmtGraph works at the statement level, not a "node" level.
        //
        // FIX: Replace with cfg.getStmts() to iterate all statements, e.g.:
        //   for (Stmt stmt : cfg.getStmts()) {
        //       System.out.println("  STMT: " + stmt);
        //       System.out.println("  Successors: " + cfg.successors(stmt));
        //   }
        for (Object node : cfg.getNodes()) {   // BUG 3: getNodes() does not exist
            System.out.println("  Node: " + node);
        }
    }
}