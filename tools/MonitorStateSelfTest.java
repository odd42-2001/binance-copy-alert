package com.April.binancecopyalert;

/** Dependency-free lifecycle regression tests; run with javac/java. */
public final class MonitorStateSelfTest {
    private static int checks;

    public static void main(String[] args) {
        initialState();
        targetChangeRejectsOldResults();
        startDuringManualCheckKeepsMonitoring();
        stopAndRestartRejectOldResults();
        destroyIsTerminal();
        repeatedFullChecksCoalesce();
        incrementalCheckQueuesOneFullCheck();
        repeatedStartKeepsOneCurrentCheck();
        tokensBelongToOneStateAndOneRequest();
        monitoringFlagAloneDoesNotCancelCheck();
        System.out.println("MonitorStateSelfTest: " + checks + " checks passed (10 scenarios)");
    }

    private static void initialState() {
        MonitorState state = new MonitorState();
        require(state.target() == null, "initial target is unset");
        require(!state.monitoring(), "initial monitoring is off");
        require(!state.busy(), "initial state is idle");
        require(!state.takePendingFull(), "initial state has no pending full check");
        require(!state.accepts(null), "null token is rejected");
        require(!state.finish(null), "null token cannot finish a request");
    }

    private static void targetChangeRejectsOldResults() {
        MonitorState state = target("A");
        state.setMonitoring(true);
        MonitorState.Token old = state.begin(false);
        require(state.begin(true) == null, "full check waits for the current incremental check");
        require(state.setTarget("B"), "changing A to B changes the target");
        require(state.monitoring(), "target change preserves monitoring intent");
        require(!state.busy(), "target change clears the old current request");
        require(!state.takePendingFull(), "target change drops pending work for A");
        require(!state.accepts(old), "A result cannot be committed under B");
        MonitorState.Token current = state.begin(true);
        require("B".equals(current.target), "new token contains B");
        require(current.generation > old.generation, "target change advances the generation");
        require(!state.finish(old), "finishing A is rejected while B is current");
        require(state.accepts(current) && state.busy(), "late A completion does not clear B");
        require(state.finish(current), "B can finish normally");
    }

    private static void startDuringManualCheckKeepsMonitoring() {
        MonitorState state = target("A");
        MonitorState.Token manual = state.begin(true);
        require(manual.full && !state.monitoring(), "one-shot full check starts without monitoring");
        state.setMonitoring(true);
        require(!state.setTarget("A"), "START for the same target does not replace it");
        require(state.accepts(manual), "START keeps the same-target manual result valid");
        require(state.finish(manual), "manual check finishes after START");
        require(state.monitoring(), "manual completion does not stop newly enabled monitoring");
        require(!state.busy(), "manual completion clears the current request");
    }

    private static void stopAndRestartRejectOldResults() {
        MonitorState state = target("A");
        state.setMonitoring(true);
        MonitorState.Token old = state.begin(false);
        state.begin(true);
        state.stop();
        require(!state.monitoring() && !state.busy(), "STOP clears monitoring and current work");
        require(!state.takePendingFull(), "STOP clears pending full work");
        require(!state.accepts(old) && !state.finish(old), "STOP rejects old completion");
        require("A".equals(state.target()), "STOP retains the selected target");
        state.setMonitoring(true);
        MonitorState.Token restarted = state.begin(false);
        require(restarted.generation > old.generation, "restart uses a newer generation");
        require(!state.accepts(old) && !state.finish(old), "restart cannot revive an old result");
        require(state.accepts(restarted) && state.monitoring(), "old completion leaves restart intact");
        require(state.finish(restarted), "restarted request finishes normally");
    }

    private static void destroyIsTerminal() {
        MonitorState state = target("A");
        state.setMonitoring(true);
        MonitorState.Token old = state.begin(false);
        state.begin(true);
        state.destroy();
        require(!state.monitoring() && !state.busy(), "destroy clears monitoring and current work");
        require(!state.takePendingFull(), "destroy clears pending work");
        require(!state.accepts(old) && !state.finish(old), "destroy rejects old completion");
        require(state.begin(true) == null, "destroyed state cannot start another request");
        state.setMonitoring(true);
        require(!state.monitoring(), "destroyed state cannot restart monitoring");
    }

    private static void repeatedFullChecksCoalesce() {
        MonitorState state = target("A");
        MonitorState.Token full = state.begin(true);
        require(full != null && full.full, "first full check starts");
        for (int i = 0; i < 50; i++) {
            require(state.begin(true) == null, "repeated full check is coalesced");
        }
        require(state.begin(false) == null, "incremental check also waits behind a full check");
        require(!state.takePendingFull(), "full checks do not queue another full check");
        require(state.accepts(full), "coalescing preserves the original full check");
        require(state.finish(full) && !state.busy(), "one full completion returns to idle");
    }

    private static void incrementalCheckQueuesOneFullCheck() {
        MonitorState state = target("A");
        MonitorState.Token incremental = state.begin(false);
        require(incremental != null && !incremental.full, "incremental check starts");
        require(state.begin(false) == null, "duplicate incremental check is coalesced");
        require(!state.takePendingFull(), "duplicate incremental does not request a full check");
        for (int i = 0; i < 50; i++) {
            require(state.begin(true) == null, "full check waits behind incremental work");
        }
        require(state.finish(incremental), "incremental work can finish with pending full work");
        require(state.takePendingFull(), "incremental completion leaves one pending full check");
        require(!state.takePendingFull(), "pending full check is consumed exactly once");
        MonitorState.Token full = state.begin(true);
        require(full != null && full.full, "consumed pending work can start one full check");
        require(state.begin(true) == null && !state.takePendingFull(), "running full absorbs new full checks");
        require(state.finish(full), "queued full check can finish");
    }

    private static void repeatedStartKeepsOneCurrentCheck() {
        MonitorState state = target("A");
        state.setMonitoring(true);
        MonitorState.Token current = state.begin(false);
        for (int i = 0; i < 20; i++) {
            state.setMonitoring(true);
            require(!state.setTarget(new String("A")), "same target compares by value");
            require(state.begin(false) == null, "repeated START cannot create another current check");
        }
        require(state.accepts(current) && state.monitoring(), "repeated START keeps current work valid");
        require(state.finish(current), "original request still finishes once");
        require(!state.finish(current), "a completed request cannot finish twice");
    }

    private static void tokensBelongToOneStateAndOneRequest() {
        MonitorState left = target("A");
        MonitorState right = target("A");
        MonitorState.Token first = left.begin(true);
        MonitorState.Token foreign = right.begin(true);
        require(first.generation == foreign.generation, "fixture has matching target and generation");
        require(!left.accepts(foreign) && !left.finish(foreign), "identity check rejects another state's token");
        require(left.accepts(first), "foreign completion does not clear current work");
        require(left.finish(first), "first request finishes");
        MonitorState.Token second = left.begin(true);
        require(!left.accepts(first) && !left.finish(first), "completed token cannot finish a later request");
        require(left.accepts(second), "later request remains current");
    }

    private static void monitoringFlagAloneDoesNotCancelCheck() {
        MonitorState state = target("A");
        state.setMonitoring(true);
        MonitorState.Token current = state.begin(true);
        state.setMonitoring(false);
        require(!state.monitoring(), "monitoring flag can be disabled");
        require(state.accepts(current), "flag setter alone preserves an in-flight check");
        require(state.finish(current), "one-shot completion remains valid after flag change");
    }

    private static MonitorState target(String identity) {
        MonitorState state = new MonitorState();
        require(state.setTarget(identity), "initial target assignment changes the target");
        return state;
    }

    private static void require(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
