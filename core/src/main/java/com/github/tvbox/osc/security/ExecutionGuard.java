package com.github.tvbox.osc.security;

/** Client-owned policy; TV retains its existing behavior until it installs a policy. */
public final class ExecutionGuard {
    public interface Policy { void require(String capability); }
    private static volatile Policy policy;

    private ExecutionGuard() {}

    public static synchronized void install(Policy value) {
        if (value == null) throw new IllegalArgumentException("Missing execution policy");
        if (policy != null) throw new IllegalStateException("Execution policy is already installed");
        policy = value;
    }

    public static void require(String capability) {
        Policy current = policy;
        if (current != null) current.require(capability);
    }

    public static boolean available(String capability) {
        try { require(capability); return true; }
        catch (IllegalArgumentException | IllegalStateException unavailable) { return false; }
    }
}
