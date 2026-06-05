package com.commonsware.knosh.app

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Maps [items] through [block] with at most [parallel] coroutines running concurrently. Returns results in input order.
 * When [parallel] is `1`, the work runs sequentially without a [Semaphore].
 *
 * @param T the input element type
 * @param R the output element type
 * @param items the inputs to map over
 * @param parallel the maximum number of concurrent invocations of [block]; must be at least 1
 * @param block the suspending transform applied to each item
 * @return the list of results in the same order as [items]
 */
internal suspend fun <T, R> parallelMap(items: List<T>, parallel: Int, block: suspend (T) -> R): List<R> {
  require(parallel >= 1) { "parallel must be >= 1, got: $parallel" }

  if (parallel == 1) return items.map { block(it) }

  val semaphore = Semaphore(permits = parallel)

  return coroutineScope { items.map { item -> async { semaphore.withPermit { block(item) } } }.awaitAll() }
}
