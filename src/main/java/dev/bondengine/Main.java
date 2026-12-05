package dev.bondengine;

import dev.bondengine.cli.BatchRunner;

/** Entry point: {@code batch <file>}, {@code bench [n]}. */
public final class Main {
    private Main() {}

    public static void main(String[] args) {
        System.exit(BatchRunner.run(args, System.out, System.err));
    }
}
