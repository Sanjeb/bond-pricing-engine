package dev.bondengine;

import dev.bondengine.cli.BatchRunner;
import dev.bondengine.domain.Quote;
import dev.bondengine.io.RequestParser;
import dev.bondengine.io.ValidationException;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class IoCliTest {
    static final String OK = """
            {"bond": {"id": "A", "faceValue": "1000", "couponRate": "0.05", "issueDate": "2024-01-15",
                      "maturityDate": "2030-01-15", "frequency": "SEMI_ANNUAL", "dayCount": "ACT/ACT_ICMA"},
             "settlementDate": "2026-03-02", "quote": {"type": "clean_price", "value": "99.875"}}
            """;

    @Test void parsesExactDecimals() {
        var r = RequestParser.parseOne(OK);
        assertEquals(new Quote.CleanPrice(new BigDecimal("99.875")), r.quote());
        assertEquals(new BigDecimal("0.05"), r.bond().couponRate());
    }

    @Test void rejectsJsonNumbers() {
        var ex = assertThrows(ValidationException.class, () -> RequestParser.parseOne(OK.replace("\"99.875\"", "99.875")));
        assertTrue(ex.getMessage().contains("$.quote.value"), ex.getMessage());
    }

    @Test void malformedJsonHasLocation() {
        var ex = assertThrows(ValidationException.class, () -> RequestParser.parseOne("{\"bond\": "));
        assertTrue(ex.getMessage().startsWith("malformed JSON"), ex.getMessage());
    }

    @Test void clearErrorsWithPaths() {
        assertMsg(OK.replace("\"SEMI_ANNUAL\"", "\"WEEKLY\""), "$.bond.frequency");
        assertMsg(OK.replace("\"2026-03-02\"", "\"2026-02-30\""), "$.settlementDate");
        assertMsg(OK.replace("\"0.05\"", "\"abc\""), "$.bond.couponRate");
        assertMsg(OK.replace("\"2026-03-02\"", "\"2031-01-01\""), "must be before maturityDate");
        assertMsg(OK.replace("\"clean_price\"", "\"spread\""), "CLEAN_PRICE or YIELD");
        assertMsg("[]", "expected an object");
    }

    @Test void batchKeepsGoodItemsAndReportsBad() {
        var items = RequestParser.parseBatch("[" + OK + "," + OK.replace("\"A\"", "\"\"") + "]");
        assertNotNull(items.get(0).request());
        assertTrue(items.get(1).error().startsWith("requests[1].bond"), items.get(1).error());
    }

    @Test void cliBatchOnSampleData() {
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();
        int code = BatchRunner.run(new String[]{"batch", "data/sample/bonds.json"}, new PrintStream(out), new PrintStream(err));
        assertEquals(0, code, err.toString());
        assertTrue(out.toString().contains("\"failed\" : 0"));
        assertTrue(out.toString().contains("\"cleanPrice\" : \"101.4250000000\""), out.toString());
    }

    @Test void cliUsageAndMissingFile() {
        var sink = new PrintStream(new ByteArrayOutputStream());
        assertEquals(1, BatchRunner.run(new String[]{}, sink, sink));
        assertEquals(1, BatchRunner.run(new String[]{"batch", "nope.json"}, sink, sink));
    }

    static void assertMsg(String json, String fragment) {
        String m = assertThrows(ValidationException.class,
                () -> RequestParser.parseRequest(RequestParser.readTree(json), "$")).getMessage();
        assertTrue(m.contains(fragment), m);
    }
}
