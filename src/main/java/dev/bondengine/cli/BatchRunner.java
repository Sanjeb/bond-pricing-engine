package dev.bondengine.cli;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.bondengine.domain.PricingRequest;
import dev.bondengine.domain.PricingResult;
import dev.bondengine.engine.BondEngine;
import dev.bondengine.io.Json;
import dev.bondengine.io.RequestParser;
import dev.bondengine.io.ValidationException;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * CLI. {@code batch <file>}: prices a JSON batch, writes JSON results to stdout and a summary table to stderr;
 * exit 0 if all items priced, 2 if some failed, 1 on unreadable input. {@code bench [n]}: built-in benchmark.
 */
public final class BatchRunner {
    private final BondEngine engine = new BondEngine();

    public static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length == 0) {
            err.println("usage: batch <file.json> | bench [portfolioSize] | serve");
            return 1;
        }
        BatchRunner r = new BatchRunner();
        return switch (args[0]) {
            case "batch" -> args.length < 2 ? usage(err) : r.batch(Path.of(args[1]), out, err);
            case "bench" -> r.bench(args.length > 1 ? Integer.parseInt(args[1]) : 20_000, out);
            default -> usage(err);
        };
    }

    private static int usage(PrintStream err) {
        err.println("usage: batch <file.json> | bench [portfolioSize] | serve");
        return 1;
    }

    int batch(Path file, PrintStream out, PrintStream err) {
        String json;
        try {
            json = Files.readString(file);
        } catch (IOException e) {
            err.println("error: cannot read " + file + ": " + e.getMessage());
            return 1;
        }
        List<RequestParser.Item> items;
        try {
            items = RequestParser.parseBatch(json);
        } catch (ValidationException e) {
            err.println("error: " + e.getMessage());
            return 1;
        }
        List<PricingRequest> valid = items.stream().filter(i -> i.request() != null).map(RequestParser.Item::request).toList();
        List<BondEngine.Outcome> priced = engine.priceAll(valid, Runtime.getRuntime().availableProcessors());

        ArrayNode results = Json.MAPPER.createArrayNode();
        int failures = 0, p = 0;
        err.printf("%-20s %14s %14s %12s %14s %10s %10s %12s%n",
                "id", "clean", "dirty", "accrued", "yield", "macD", "modD", "dv01");
        for (RequestParser.Item it : items) {
            ObjectNode node = results.addObject().put("index", it.index());
            String error = it.error();
            PricingResult res = null;
            if (error == null) {
                BondEngine.Outcome o = priced.get(p++);
                error = o.error();
                res = o.result();
            }
            if (error != null) {
                failures++;
                node.put("error", error);
                err.printf("%-20s ERROR %s%n", "#" + it.index(), error);
            } else {
                node.set("result", Json.MAPPER.valueToTree(res));
                err.printf("%-20s %14.6f %14.6f %12.6f %13.6f%% %10.4f %10.4f %12.6f%n", res.bondId(),
                        res.cleanPrice(), res.dirtyPrice(), res.accruedInterest(),
                        res.yield().movePointRight(2), res.risk().macaulayDuration(),
                        res.risk().modifiedDuration(), res.risk().dv01());
            }
        }
        ObjectNode root = Json.MAPPER.createObjectNode();
        root.put("count", items.size()).put("failed", failures).set("results", results);
        try {
            out.println(Json.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(root));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return failures == 0 ? 0 : 2;
    }

    int bench(int n, PrintStream out) {
        List<PricingRequest> portfolio = BenchmarkData.portfolio(n, 42);
        out.printf("Built-in benchmark: %d synthetic bonds, %d CPUs, %s %s%n", n,
                Runtime.getRuntime().availableProcessors(), System.getProperty("java.vm.name"),
                System.getProperty("java.version"));
        // warm-up
        for (int i = 0; i < 3; i++) engine.priceAll(portfolio, 4);

        int samples = Math.min(n, 20_000);
        long[] lat = new long[samples];
        for (int i = 0; i < samples; i++) {
            long t0 = System.nanoTime();
            engine.price(portfolio.get(i));
            lat[i] = System.nanoTime() - t0;
        }
        Arrays.sort(lat);
        out.printf("single price() latency: p50=%.1f us  p99=%.1f us  (n=%d, mixed yield/price quotes)%n",
                lat[samples / 2] / 1e3, lat[(int) (samples * 0.99)] / 1e3, samples);

        List<String> rows = new ArrayList<>();
        for (int threads : new int[]{1, 2, 4, 8}) {
            double best = 0;
            for (int rep = 0; rep < 3; rep++) {
                long t0 = System.nanoTime();
                long failed = engine.priceAll(portfolio, threads).stream().filter(o -> o.error() != null).count();
                if (failed > 0) throw new IllegalStateException(failed + " benchmark bonds failed to price");
                double secs = (System.nanoTime() - t0) / 1e9;
                best = Math.max(best, n / secs);
            }
            rows.add(String.format("batch throughput threads=%d: %,.0f bonds/s", threads, best));
        }
        rows.forEach(out::println);
        return 0;
    }
}
