package dev.bondengine.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.bondengine.domain.PricingRequest;
import dev.bondengine.domain.PricingResult;
import dev.bondengine.engine.BondEngine;
import dev.bondengine.io.RequestParser;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping(path = "/v1", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
public class PricingController {
    static final int MAX_BATCH = 100_000;

    private final BondEngine engine;
    private final ObjectMapper mapper;

    public PricingController(BondEngine engine, ObjectMapper mapper) {
        this.engine = engine;
        this.mapper = mapper;
    }

    /** Body is read as text so the strict string-number parser (not Jackson binding) sees every field. */
    @PostMapping("/price")
    public PricingResult price(@RequestBody String body) {
        return engine.price(RequestParser.parseOne(body));
    }

    /** Per-item results in input order; invalid items carry an error and do not fail the batch. */
    @PostMapping("/batch")
    public ObjectNode batch(@RequestBody String body) {
        List<RequestParser.Item> items = RequestParser.parseBatch(body);
        if (items.size() > MAX_BATCH)
            throw new dev.bondengine.io.ValidationException("batch size " + items.size() + " exceeds limit " + MAX_BATCH);
        List<PricingRequest> valid = items.stream().filter(i -> i.request() != null).map(RequestParser.Item::request).toList();
        List<BondEngine.Outcome> priced = engine.priceAll(valid, Runtime.getRuntime().availableProcessors());
        ArrayNode results = mapper.createArrayNode();
        int failed = 0, p = 0;
        for (RequestParser.Item it : items) {
            ObjectNode n = results.addObject().put("index", it.index());
            String error = it.error();
            if (error == null) {
                BondEngine.Outcome o = priced.get(p++);
                if (o.error() == null) n.set("result", mapper.valueToTree(o.result()));
                error = o.error();
            }
            if (error != null) {
                failed++;
                n.put("error", error);
            }
        }
        ObjectNode root = mapper.createObjectNode();
        root.put("count", items.size()).put("failed", failed).set("results", results);
        return root;
    }
}
