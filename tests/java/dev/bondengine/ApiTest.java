package dev.bondengine;

import dev.bondengine.api.ApiApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = ApiApplication.class)
@AutoConfigureMockMvc
class ApiTest {
    @Autowired MockMvc mvc;

    static final String ONE = """
            {"bond": {"id": "A", "faceValue": "1000000", "couponRate": "0.06", "issueDate": "2020-01-15",
                      "maturityDate": "2030-01-15", "frequency": "SEMI_ANNUAL", "dayCount": "THIRTY_360"},
             "settlementDate": "2024-04-10", "quote": {"type": "YIELD", "value": "0.06"}}
            """;

    @Test void pricesOne() throws Exception {
        mvc.perform(post("/v1/price").contentType(MediaType.APPLICATION_JSON).content(ONE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bondId").value("A"))
                .andExpect(jsonPath("$.accruedInterest").value("1.4166666667"))
                .andExpect(jsonPath("$.yield").value("0.060000000000"))
                .andExpect(jsonPath("$.risk.dv01").isString());
    }

    @Test void batchOfSampleData() throws Exception {
        mvc.perform(post("/v1/batch").contentType(MediaType.APPLICATION_JSON)
                        .content(Files.readString(Path.of("data/sample/bonds.json"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(12))
                .andExpect(jsonPath("$.failed").value(0))
                .andExpect(jsonPath("$.results[0].result.bondId").value("GSEC-7.18-2033"))
                .andExpect(jsonPath("$.results[11].result.bondId").value("HY-12.50-2028"));
    }

    @Test void batchReportsPerItemErrors() throws Exception {
        mvc.perform(post("/v1/batch").contentType(MediaType.APPLICATION_JSON)
                        .content("[" + ONE + "," + ONE.replace("\"0.06\"}}", "\"0.06\", \"x\": 1}, \"settlementDate\": \"bad\"}") + "]"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.failed").value(1))
                .andExpect(jsonPath("$.results[1].error").exists());
    }

    @Test void malformedJsonIsProblemDetail() throws Exception {
        mvc.perform(post("/v1/price").contentType(MediaType.APPLICATION_JSON).content("{\"bond\":"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Invalid pricing request"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.startsWith("malformed JSON")));
    }

    @Test void validationErrorNamesField() throws Exception {
        mvc.perform(post("/v1/price").contentType(MediaType.APPLICATION_JSON).content(ONE.replace("\"0.06\",", "0.06,")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("$.bond.couponRate")));
    }

    @Test void unattainablePriceIs422() throws Exception {
        mvc.perform(post("/v1/price").contentType(MediaType.APPLICATION_JSON)
                        .content(ONE.replace("\"YIELD\", \"value\": \"0.06\"", "\"CLEAN_PRICE\", \"value\": \"100000000\"")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.title").value("Request cannot be priced"));
    }

    @Test void health() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
    }
}
