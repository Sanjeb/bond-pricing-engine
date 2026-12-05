package dev.bondengine;

import dev.bondengine.api.ApiApplication;
import dev.bondengine.cli.BatchRunner;

import java.util.Arrays;

/** Entry point: {@code batch <file>}, {@code bench [n]}, {@code serve [spring args]}. */
public final class Main {
    private Main() {}

    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("serve")) {
            ApiApplication.main(Arrays.copyOfRange(args, 1, args.length));
            return;
        }
        System.exit(BatchRunner.run(args, System.out, System.err));
    }
}
