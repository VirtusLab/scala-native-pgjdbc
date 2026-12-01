/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import org.postgresql.core.JavaVersion

import java.time.Duration.ofSeconds
import java.util.{ArrayList, Arrays, List, UUID}
import java.util.concurrent.atomic.{AtomicBoolean, AtomicInteger}

/** Ported from pgjdbc's org.postgresql.util.LazyCleanerTest. */
class LazyCleanerTests extends munit.FunSuite:

  test("phantomCleaner") {
    // Scala Native: pgjdbc builds the list inline with Arrays.asList(new Object(), ...). Scala Native's
    // GC scans stacks conservatively, so objects allocated in this frame stay reachable through stale
    // stack slots and are never collected; they are allocated in a non-inlined helper instead.
    val list: List[Object] = LazyCleanerTests.newObjects(3)

    val t = new LazyCleanerImpl("Cleaner", ofSeconds(5))

    val collected = new Array[String](list.size())
    val cleaners: List[LazyCleaner.Cleanable[RuntimeException]] = new ArrayList()
    for i <- 0 until list.size() do
      val ii = i
      cleaners.add(
        t.register[RuntimeException](
          list.get(i),
          leak => {
            collected(ii) = if leak then "LEAK" else "NO LEAK"
            if ii == 0 then
              throw new RuntimeException(
                "Exception from cleanup action to verify if the cleaner thread would survive"
              )
          }
        )
      )

    if JavaVersion.getRuntimeVersion() == JavaVersion.v1_8 then
      assert(t.isThreadRunning(),
        "cleanup thread should be running, and it should wait for the leaks")

    cleaners.get(1).clean()

    list.set(0, null)
    System.gc()
    System.gc()

    list.clear()
    System.gc()
    System.gc()

    if JavaVersion.getRuntimeVersion() == JavaVersion.v1_8 then
      Await.until(
        "The cleanup thread should detect leaks and terminate within 5-10 seconds after GC",
        ofSeconds(10),
        () => !t.isThreadRunning()
      )
    else
      // Allow some room for Java's Cleaner to clean the refs
      Thread.sleep(1000)

    assertEquals(
      Arrays.asList(collected*).toString(),
      Arrays.asList("LEAK", "NO LEAK", "LEAK").toString(),
      "Second object has been released properly, so it should be reported as NO LEAK"
    )
  }

  test("cleanupCompletesAfterManualClean") {
    val threadName = UUID.randomUUID().toString()
    val t = new LazyCleanerImpl(threadName, ofSeconds(5))

    val cleaned = new AtomicBoolean()
    val list: List[Object] = new ArrayList[Object]()
    list.add(new Object())

    val cleanable: LazyCleaner.Cleanable[RuntimeException] =
      t.register[RuntimeException](
        list.get(0),
        leak => cleaned.set(true)
      )

    if JavaVersion.getRuntimeVersion() == JavaVersion.v1_8 then
      assert(t.isThreadRunning(),
        "cleanup thread should be running when there are objects to monitor")

    // Manually clean the object
    cleanable.clean()

    // Verify it was cleaned
    assert(cleaned.get(), "Object should be cleaned after manual clean")

    // Clear the reference and verify cleanup thread eventually stops
    list.clear()
    System.gc()
    System.gc()

    if JavaVersion.getRuntimeVersion() == JavaVersion.v1_8 then
      Await.until(
        "Cleanup thread should stop when no objects remain",
        ofSeconds(10),
        () => !t.isThreadRunning()
      )
  }

  test("exceptionsDuringCleanupAreHandled") {
    val t = new LazyCleanerImpl("test-cleaner", ofSeconds(5))

    val cleanupCount = new AtomicInteger(0)
    // Scala Native: pgjdbc adds `new Object()` to an empty list before each `t.register(list.get(i), ...)`.
    // The objects are allocated up front, and registered, in non-inlined helpers instead, because Scala
    // Native's conservative stack scanning would keep objects referenced from this frame alive (see
    // phantomCleaner, where the registration already runs in a lambda).
    val list: List[Object] = LazyCleanerTests.newObjects(2)

    // Register object that throws during cleanup
    LazyCleanerTests.registerAt[RuntimeException](
      t, list, 0,
      leak => {
        cleanupCount.incrementAndGet()
        throw new IllegalStateException("test exception from CleaningAction")
      }
    )

    // Register another object that should still be cleaned
    val secondCleaned = new AtomicBoolean(false)
    LazyCleanerTests.registerAt[RuntimeException](
      t, list, 1,
      leak => secondCleaned.set(true)
    )

    if JavaVersion.getRuntimeVersion() == JavaVersion.v1_8 then
      assert(t.isThreadRunning(),
        "cleanup thread should be running when there are objects to monitor")

    // Trigger cleanup
    list.clear()
    System.gc()
    System.gc()

    Await.until(
      "Both cleanups should complete despite exception",
      ofSeconds(10),
      () => cleanupCount.get() == 1 && secondCleaned.get()
    )

    if JavaVersion.getRuntimeVersion() == JavaVersion.v1_8 then
      Await.until(
        "Cleanup thread should stop after all objects are cleaned",
        ofSeconds(10),
        () => !t.isThreadRunning()
      )
  }

  test("exceptionOnCleanRethrowsToCaller") {
    val t = new LazyCleanerImpl("test-cleaner", ofSeconds(5))
    val obj = new Object()
    val expectedException = new RuntimeException("test exception")

    val cleanable: LazyCleaner.Cleanable[RuntimeException] =
      t.register[RuntimeException](obj, leak => throw expectedException)

    val thrownException = intercept[RuntimeException](cleanable.clean())
    assert(thrownException eq expectedException, "Expected same exception instance to be thrown")
  }

object LazyCleanerTests:
  /** A list of `n` fresh objects, allocated outside the calling test's stack frame (see phantomCleaner). */
  @noinline def newObjects(n: Int): List[Object] =
    val list: List[Object] = new ArrayList[Object]()
    for _ <- 0 until n do list.add(new Object())
    list

  /** `t.register(list.get(i), action)`, outside the calling test's stack frame (see phantomCleaner). */
  @noinline def registerAt[T <: Throwable](
      t: LazyCleanerImpl,
      list: List[Object],
      i: Int,
      action: LazyCleaner.CleaningAction[T]
  ): LazyCleaner.Cleanable[T] =
    t.register[T](list.get(i), action)
