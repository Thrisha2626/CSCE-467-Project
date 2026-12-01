public class Application {
    // Options. One field per declaration so the script can rewrite each one.
    static boolean caching;
    static boolean logging;

    public static void main(String[] args) {
        new Application().processRequest();
    }

    void processRequest() {
        if (caching) checkCache();
        performComputation();
        if (logging) logResult();
        if (caching && logging) logCacheStats();
    }

    void checkCache() { }
    void performComputation() { }
    void logResult() { }
    void logCacheStats() { }
}
