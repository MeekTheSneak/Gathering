package dev.gathering.core.scryfall;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * A long job over a list, done a few at a time so that other work gets in between.
 * <p>Everything that reads cards shares very few threads, one of them on purpose, and a job that is one task is
 * one that nothing else can get in front of however urgent it is. So the next batch is not handed over until the
 * one before it is done: whatever arrived in the meantime is already in the queue, and goes first if it matters
 * more.
 */
public final class InBatches {

    private InBatches() {
    }

    /**
     * Does all of it, and adds up what each batch says it managed.
     *
     * @param atOnce how many go in one batch
     * @param batch  does one, wherever it belongs, and completes with its count
     * @return the total, or the failure of the first batch that failed, which is also the last one tried: a queue
     *         that is full or has been shut down is not worth asking for the rest
     */
    public static <T> CompletableFuture<Integer> count(
            List<T> all, int atOnce, Function<List<T>, CompletableFuture<Integer>> batch) {
        return countFrom(List.copyOf(all), 0, Math.max(1, atOnce), batch, 0);
    }

    /** A loop for as long as batches are done when they come back, because calling itself for each ran out of stack. */
    private static <T> CompletableFuture<Integer> countFrom(
            List<T> all, int from, int atOnce, Function<List<T>, CompletableFuture<Integer>> batch, int soFar) {
        int managed = soFar;
        for (int at = from; at < all.size(); at += atOnce) {
            int next = Math.min(all.size(), at + atOnce);
            CompletableFuture<Integer> one = batch.apply(all.subList(at, next));
            if (!one.isDone() || one.isCompletedExceptionally()) {
                int before = managed;
                return one.thenCompose(more -> countFrom(all, next, atOnce, batch, before + more));
            }
            managed += one.join();
        }
        return CompletableFuture.completedFuture(managed);
    }
}
