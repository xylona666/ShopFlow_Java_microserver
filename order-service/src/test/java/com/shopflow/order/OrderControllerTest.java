package com.shopflow.order;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.shopflow.order.inventory.InventoryClient;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class OrderControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    InventoryClient inventory;

    private static final String ORDER = """
            {"customerId": "cust-9", "lines": [{"sku": "HELMET-M", "quantity": 1}]}
            """;

    @Test
    void confirmedOrderIs201AndCanBeFetched() throws Exception {
        when(inventory.reserve(any(), any()))
                .thenReturn(new InventoryClient.Reservation(true, "", Map.of("HELMET-M", 5900L)));

        String location = mvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(ORDER))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.totalCents").value(5900))
                .andExpect(jsonPath("$.lines[0].unitPriceCents").value(5900))
                .andExpect(header().exists("Location"))
                .andReturn().getResponse().getHeader("Location");

        mvc.perform(get(location)).andExpect(status().isOk()).andExpect(jsonPath("$.customerId").value("cust-9"));
    }

    @Test
    void rejectedOrderIs409() throws Exception {
        when(inventory.reserve(any(), any()))
                .thenReturn(new InventoryClient.Reservation(false, "unknown SKU HELMET-M", Map.of()));

        mvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON).content(ORDER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.reason").value("unknown SKU HELMET-M"));
    }

    @Test
    void invalidRequestIs400() throws Exception {
        mvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\": \"\", \"lines\": []}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/orders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\": \"c\", \"lines\": [{\"sku\": \"X\", \"quantity\": 0}]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownOrderIs404() throws Exception {
        mvc.perform(get("/orders/" + UUID.randomUUID())).andExpect(status().isNotFound());
    }
}
