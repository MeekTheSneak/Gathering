package dev.gathering.core.scryfall;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class InBatchesTest {

    private static List<Integer> upTo(int count) {
        return IntStream.range(0, count).boxed().toList();
    }

    @Test
    @DisplayName("everything is done once, in order, and what each batch managed is added up")
    void everythingIsDoneOnce() {
        List<List<Integer>> batches = new ArrayList<>();
        int managed = InBatches.count(upTo(25), 10, batch -> {
            batches.add(batch);
            return CompletableFuture.completedFuture(batch.size() - 1);
        }).join();

        assertThat(batches).extracting(List::size).containsExactly(10, 10, 5);
        assertThat(batches.stream().flatMap(List::stream)).containsExactlyElementsOf(upTo(25));
        assertThat(managed).isEqualTo(22);
    }

    @Test
    @DisplayName("nothing to do is done at once")
    void nothingToDo() {
        assertThat(InBatches.count(List.of(), 10, batch -> new CompletableFuture<>())).isCompletedWithValue(0);
    }

    @Test
    @DisplayName("the next batch is not handed over until the one before it is done")
    void oneBatchAtATime() {
        List<CompletableFuture<Integer>> handedOver = new ArrayList<>();
        CompletableFuture<Integer> whole = InBatches.count(upTo(25), 10, batch -> {
            CompletableFuture<Integer> one = new CompletableFuture<>();
            handedOver.add(one);
            return one;
        });

        assertThat(handedOver).hasSize(1);
        handedOver.get(0).complete(10);
        assertThat(handedOver).hasSize(2);
        handedOver.get(1).complete(10);
        assertThat(whole).isNotDone();
        handedOver.get(2).complete(5);
        assertThat(whole).isCompletedWithValue(25);
    }

    @Test
    @DisplayName("a batch that fails is the last one tried")
    void aFailureStopsTheRest() {
        List<List<Integer>> batches = new ArrayList<>();
        CompletableFuture<Integer> whole = InBatches.count(upTo(25), 10, batch -> {
            batches.add(batch);
            return CompletableFuture.failedFuture(new java.io.IOException("stopping"));
        });

        assertThat(whole).isCompletedExceptionally();
        assertThat(batches).hasSize(1);
    }

    @Test
    @DisplayName("a cache of a hundred thousand cards does not run out of stack, answered at once or on a worker")
    void manyBatches() throws InterruptedException {
        List<Integer> many = upTo(100_000);
        assertThat(InBatches.count(many, 64, batch -> CompletableFuture.completedFuture(batch.size())).join())
                .isEqualTo(100_000);

        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            assertThat(InBatches.count(many, 64, batch -> CompletableFuture.supplyAsync(batch::size, worker)).join())
                    .isEqualTo(100_000);
        } finally {
            worker.shutdown();
            worker.awaitTermination(5, TimeUnit.SECONDS);
        }
    }
}
