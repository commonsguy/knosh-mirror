package com.commonsware.knosh.app

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

val ParallelMapTest by testSuite {
  test("parallelMap with parallel=1 preserves order and runs sequentially") {
    val seen = mutableListOf<Int>()
    val mutex = Mutex()

    val result =
      parallelMap(listOf(1, 2, 3, 4), parallel = 1) { item ->
        mutex.withLock { seen += item }
        item * 10
      }

    result shouldContainExactly listOf(10, 20, 30, 40)
    seen shouldContainExactly listOf(1, 2, 3, 4)
  }

  test("parallelMap returns results in input order regardless of completion order") {
    val result =
      parallelMap(listOf(1, 2, 3, 4), parallel = 4) { item ->
        delay((5 - item) * 10L)
        item * 10
      }

    result shouldContainExactly listOf(10, 20, 30, 40)
  }

  test("parallelMap caps concurrent in-flight work at the configured parallelism") {
    val inFlight = AtomicInteger(0)
    val peak = AtomicInteger(0)

    parallelMap((1..16).toList(), parallel = 3) { _ ->
      val current = inFlight.incrementAndGet()
      peak.updateAndGet { existing -> maxOf(existing, current) }
      delay(20)
      inFlight.decrementAndGet()
    }

    peak.get() shouldBeLessThanOrEqual 3
  }

  test("parallelMap propagates the first exception from a worker") {
    shouldThrow<IllegalStateException> {
      parallelMap(listOf(1, 2, 3), parallel = 2) { item -> if (item == 2) error("boom") else item }
    }
  }

  test("parallelMap throws when parallel is less than 1") {
    shouldThrow<IllegalArgumentException> { parallelMap(listOf(1), parallel = 0) { it } }
  }
}
