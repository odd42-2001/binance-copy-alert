package com.April.binancecopyalert;

/**
 * State for one monitor, confined to its owner's main thread.
 * Workers carry an immutable Token and return to the owner before committing results.
 */
final class MonitorState {
    private String target;
    private long generation;
    private boolean monitoring;
    private boolean destroyed;
    private boolean pendingFull;
    private volatile Token current;

    String target() {
        return target;
    }

    boolean setTarget(String identity) {
        if (target == null ? identity == null : target.equals(identity)) return false;
        target = identity;
        generation++;
        current = null;
        pendingFull = false;
        return true;
    }

    boolean monitoring() {
        return monitoring;
    }

    void setMonitoring(boolean enabled) {
        monitoring = enabled && !destroyed;
    }

    void stop() {
        monitoring = false;
        generation++;
        current = null;
        pendingFull = false;
    }

    void destroy() {
        stop();
        destroyed = true;
    }

    Token begin(boolean full) {
        if (destroyed) return null;
        if (current != null) {
            if (full && !current.full) pendingFull = true;
            return null;
        }
        current = new Token(target, generation, full);
        return current;
    }

    boolean accepts(Token token) {
        return !destroyed && token != null && current == token
            && token.generation == generation
            && (target == null ? token.target == null : target.equals(token.target));
    }

    boolean finish(Token token) {
        if (!accepts(token)) return false;
        current = null;
        return true;
    }

    boolean takePendingFull() {
        boolean pending = pendingFull;
        pendingFull = false;
        return pending;
    }

    boolean busy() {
        return current != null;
    }

    static final class Token {
        final String target;
        final long generation;
        final boolean full;

        private Token(String target, long generation, boolean full) {
            this.target = target;
            this.generation = generation;
            this.full = full;
        }
    }
}
