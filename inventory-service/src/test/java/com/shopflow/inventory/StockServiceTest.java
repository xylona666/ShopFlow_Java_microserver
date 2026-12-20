package com.shopflow.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class StockServiceTest {

    @Autowired
    StockService stock;

    @Autowired
    ProductRepository products;

    private static List<StockService.Line> lines(Object... skuQty) {
        List<StockService.Line> out = new ArrayList<>();
        for (int i = 0; i < skuQty.length; i += 2) {
            out.add(new StockService.Line((String) skuQty[i], (Integer) skuQty[i + 1]));
        }
        return out;
    }

    @Test
    void reserveTakesStockAndReturnsPrices() {
        int before = stock.available("HELMET-M");
        var result = stock.reserve(UUID.randomUUID(), lines("HELMET-M", 2));

        assertThat(result.reserved()).isTrue();
        assertThat(result.unitPriceCents()).containsEntry("HELMET-M", 5900L);
        assertThat(stock.available("HELMET-M")).isEqualTo(before - 2);
    }

    @Test
    void reserveIsAllOrNothing() {
        // HELMET-M is locked and taken first (SKU order), then PUMP-FLOOR fails: the helmet must be put back.
        int helmetsBefore = stock.available("HELMET-M");
        var result = stock.reserve(UUID.randomUUID(), lines("HELMET-M", 1, "PUMP-FLOOR", 10_000));

        assertThat(result.reserved()).isFalse();
        assertThat(result.reason()).contains("PUMP-FLOOR");
        assertThat(stock.available("HELMET-M")).isEqualTo(helmetsBefore);
    }

    @Test
    void unknownSkuIsRejected() {
        var result = stock.reserve(UUID.randomUUID(), lines("NOPE", 1));
        assertThat(result.reserved()).isFalse();
        assertThat(result.reason()).contains("unknown SKU");
    }

    @Test
    void retryingTheSameOrderDoesNotTakeStockTwice() {
        UUID order = UUID.randomUUID();
        int before = stock.available("LIGHT-SET");

        assertThat(stock.reserve(order, lines("LIGHT-SET", 3)).reserved()).isTrue();
        assertThat(stock.reserve(order, lines("LIGHT-SET", 3)).reserved()).isTrue();

        assertThat(stock.available("LIGHT-SET")).isEqualTo(before - 3);
    }

    @Test
    void releaseGivesStockBackOnce() {
        UUID order = UUID.randomUUID();
        int before = stock.available("HELMET-M");
        stock.reserve(order, lines("HELMET-M", 4));

        assertThat(stock.release(order)).isTrue();
        assertThat(stock.release(order)).isFalse();
        assertThat(stock.available("HELMET-M")).isEqualTo(before);
        assertThat(stock.reserve(order, lines("HELMET-M", 4)).reserved()).isFalse();
    }

    @Test
    void concurrentOrdersNeverOversell() throws Exception {
        products.save(new Product("RACE-TEST", "Limited item", 1000, 3));
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            tasks.add(() -> stock.reserve(UUID.randomUUID(), lines("RACE-TEST", 1)).reserved());
        }
        int succeeded = 0;
        for (Future<Boolean> f : pool.invokeAll(tasks)) {
            if (f.get()) {
                succeeded++;
            }
        }
        pool.shutdown();

        assertThat(succeeded).isEqualTo(3);
        assertThat(stock.available("RACE-TEST")).isZero();
    }
}
