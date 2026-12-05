package dev.bondengine.io;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import dev.bondengine.domain.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parses pricing requests from JSON. Numeric fields must be JSON strings ("99.875") so no value ever passes
 * through binary floating point on the way in. Every error message carries the JSON path of the bad field.
 *
 * <pre>
 * {"bond": {"id", "faceValue", "couponRate", "issueDate", "maturityDate", "frequency", "dayCount",
 *           "businessDayConvention"?, "holidays"?: [dates]},
 *  "settlementDate": "YYYY-MM-DD",
 *  "quote": {"type": "CLEAN_PRICE" | "YIELD", "value": "..."}}
 * </pre>
 * A batch is either a JSON array of requests or {"requests": [...]}.
 */
public final class RequestParser {

    /** One parsed batch element: exactly one of request / error is non-null. */
    public record Item(int index, PricingRequest request, String error) {}

    private RequestParser() {}

    public static JsonNode readTree(String json) {
        if (json == null || json.isBlank()) throw new ValidationException("request body is empty");
        try {
            return Json.MAPPER.readTree(json);
        } catch (JsonProcessingException e) {
            throw new ValidationException("malformed JSON at line " + e.getLocation().getLineNr()
                    + ", column " + e.getLocation().getColumnNr() + ": " + e.getOriginalMessage());
        }
    }

    public static PricingRequest parseOne(String json) {
        return parseRequest(readTree(json), "$");
    }

    public static List<Item> parseBatch(String json) {
        return parseBatch(readTree(json));
    }

    public static List<Item> parseBatch(JsonNode root) {
        JsonNode arr = root.isArray() ? root : root.get("requests");
        if (arr == null || !arr.isArray())
            throw new ValidationException("$: expected a JSON array or an object with a 'requests' array");
        List<Item> out = new ArrayList<>(arr.size());
        for (int i = 0; i < arr.size(); i++) {
            String path = "requests[" + i + "]";
            try {
                out.add(new Item(i, parseRequest(arr.get(i), path), null));
            } catch (ValidationException e) {
                out.add(new Item(i, null, e.getMessage()));
            }
        }
        return out;
    }

    public static PricingRequest parseRequest(JsonNode n, String path) {
        requireObject(n, path);
        Bond bond = parseBond(n.get("bond"), path + ".bond");
        LocalDate settle = date(n, "settlementDate", path);
        Quote quote = parseQuote(n.get("quote"), path + ".quote");
        return wrap(path, () -> new PricingRequest(bond, settle, quote));
    }

    static Bond parseBond(JsonNode n, String path) {
        requireObject(n, path);
        String id = text(n, "id", path);
        BigDecimal face = decimal(n, "faceValue", path);
        BigDecimal coupon = decimal(n, "couponRate", path);
        LocalDate issue = date(n, "issueDate", path);
        LocalDate maturity = date(n, "maturityDate", path);
        Frequency freq = enumValue(n, "frequency", path, Frequency.class, null);
        DayCountConvention dc = enumValue(n, "dayCount", path, DayCountConvention.class, null);
        BusinessDayConvention bdc = enumValue(n, "businessDayConvention", path, BusinessDayConvention.class,
                BusinessDayConvention.MODIFIED_FOLLOWING);
        List<LocalDate> holidays = new ArrayList<>();
        JsonNode h = n.get("holidays");
        if (h != null && !h.isNull()) {
            if (!h.isArray()) throw new ValidationException(path + ".holidays: expected an array of dates");
            for (int i = 0; i < h.size(); i++) holidays.add(parseDate(h.get(i), path + ".holidays[" + i + "]"));
        }
        return wrap(path, () -> new Bond(id, face, coupon, issue, maturity, freq, dc, bdc, holidays));
    }

    static Quote parseQuote(JsonNode n, String path) {
        requireObject(n, path);
        String type = text(n, "type", path).toUpperCase(Locale.ROOT);
        BigDecimal v = decimal(n, "value", path);
        return wrap(path, () -> switch (type) {
            case "CLEAN_PRICE" -> new Quote.CleanPrice(v);
            case "YIELD" -> new Quote.Yield(v);
            default -> throw new ValidationException(path + ".type: expected CLEAN_PRICE or YIELD, got '" + type + "'");
        });
    }

    private static <T> T wrap(String path, java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (ValidationException e) {
            throw e;
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ValidationException(path + ": " + e.getMessage());
        }
    }

    private static void requireObject(JsonNode n, String path) {
        if (n == null || n.isNull()) throw new ValidationException(path + ": is required");
        if (!n.isObject()) throw new ValidationException(path + ": expected an object");
    }

    private static JsonNode field(JsonNode n, String name, String path) {
        JsonNode v = n.get(name);
        if (v == null || v.isNull()) throw new ValidationException(path + "." + name + ": is required");
        return v;
    }

    private static String text(JsonNode n, String name, String path) {
        JsonNode v = field(n, name, path);
        if (!v.isTextual()) throw new ValidationException(path + "." + name + ": expected a string");
        return v.asText();
    }

    private static BigDecimal decimal(JsonNode n, String name, String path) {
        JsonNode v = field(n, name, path);
        if (v.isNumber())
            throw new ValidationException(path + "." + name + ": numbers must be JSON strings (e.g. \"" + v.asText()
                    + "\") to preserve precision");
        if (!v.isTextual()) throw new ValidationException(path + "." + name + ": expected a decimal string");
        try {
            return new BigDecimal(v.asText().trim());
        } catch (NumberFormatException e) {
            throw new ValidationException(path + "." + name + ": '" + v.asText() + "' is not a valid decimal");
        }
    }

    private static LocalDate date(JsonNode n, String name, String path) {
        return parseDate(field(n, name, path), path + "." + name);
    }

    private static LocalDate parseDate(JsonNode v, String path) {
        if (v == null || !v.isTextual()) throw new ValidationException(path + ": expected an ISO date string YYYY-MM-DD");
        try {
            return LocalDate.parse(v.asText());
        } catch (DateTimeParseException e) {
            throw new ValidationException(path + ": '" + v.asText() + "' is not a valid ISO date (YYYY-MM-DD)");
        }
    }

    private static <E extends Enum<E>> E enumValue(JsonNode n, String name, String path, Class<E> type, E dflt) {
        JsonNode v = n.get(name);
        if ((v == null || v.isNull()) && dflt != null) return dflt;
        String s = text(n, name, path).toUpperCase(Locale.ROOT).replace('/', '_').replace('-', '_');
        try {
            return Enum.valueOf(type, s);
        } catch (IllegalArgumentException e) {
            throw new ValidationException(path + "." + name + ": '" + v.asText() + "' is not one of "
                    + java.util.Arrays.toString(type.getEnumConstants()));
        }
    }
}
