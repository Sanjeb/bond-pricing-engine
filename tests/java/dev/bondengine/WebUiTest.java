package dev.bondengine;

import dev.bondengine.api.ApiApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = ApiApplication.class)
@AutoConfigureMockMvc
class WebUiTest {
    @Autowired MockMvc mvc;

    @Test void rootServesThePricingForm() throws Exception {
        // Spring Boot's welcome page maps "/" by forwarding to index.html; MockMvc records the forward
        // rather than following it, so the page body is asserted on the forwarded resource.
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("index.html"));
        mvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<form id=\"price-form\"")))
                .andExpect(content().string(containsString("/v1/price")));
    }
}
