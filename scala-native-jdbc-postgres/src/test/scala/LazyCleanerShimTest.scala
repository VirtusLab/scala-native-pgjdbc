/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

import java.time.Duration
import java.time.Duration.ofSeconds
import java.util.{ArrayList, Arrays, List as JList, UUID}
import java.util.concurrent.atomic.{AtomicBoolean, AtomicInteger}

import org.postgresql.util.{LazyCleaner, LazyCleanerImpl}

/** Mirrors pgjdbc's LazyCleanerTest
  * (vendor/pgjdbc/pgjdbc/src/test/java/org/postgresql/util/LazyCleanerTest.java)
  * against the Scala Native shim (WeakReference nodes, poll + timed wait).
  * The Java 8 branches (`JavaVersion.v1_8`) apply: this is the PhantomReference
  * implementation, not the java.lang.ref.Cleaner one.
  */
class LazyCleanerShimTest extends munit.FunSuite {

  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  /** Await.until, with a GC on every round: Scala Native's GC scans stacks
    * conservatively, so a stale stack slot can keep a referent alive for a
    * cycle or two.
    */
  private def awaitUntil(
      message: String,
      timeout: Duration,
      condition: () => Boolean
  ): Unit = {
    val deadline = System.nanoTime() + timeout.toNanos()
    while (!condition()) {
      if (System.nanoTime() > deadline) fail(message)
      System.gc()
      Thread.sleep(50)
    }
  }

  private def awaitThreadNamed(name: String): Unit =
    awaitUntil(
      s"a thread named $name should exist while the cleaner blocks",
      ofSeconds(5),
      () => {
        val threads = new Array[Thread](Thread.activeCount() + 16)
        val n = Thread.enumerate(threads)
        threads.take(n).exists(th => th != null && th.getName() == name)
      }
    )

  // Allocation in a separate frame so no live stack slot of the test keeps it.
  private def newObjects(n: Int): JList[AnyRef] = {
    val list = new ArrayList[AnyRef]()
    var i = 0
    while (i < n) { list.add(new Array[Byte](64)); i += 1 }
    list
  }

  private def registerAll(
      t: LazyCleanerImpl,
      list: JList[AnyRef],
      collected: Array[String]
  ): JList[LazyCleaner.Cleanable[RuntimeException]] = {
    val cleaners = new ArrayList[LazyCleaner.Cleanable[RuntimeException]]()
    var i = 0
    while (i < list.size()) {
      val ii = i
      cleaners.add(
        t.register(
          list.get(i),
          new LazyCleaner.CleaningAction[RuntimeException] {
            def onClean(leak: Boolean): Unit = {
              collected(ii) = if (leak) "LEAK" else "NO LEAK"
              if (ii == 0) {
                throw new RuntimeException(
                  "Exception from cleanup action to verify if the cleaner thread would survive"
                )
              }
            }
          }
        )
      )
      i += 1
    }
    cleaners
  }

  test("phantomCleaner") {
    val list = newObjects(3)
    val t = new LazyCleanerImpl("Cleaner", ofSeconds(5))
    val collected = new Array[String](list.size())
    val cleaners = registerAll(t, list, collected)

    assert(
      t.isThreadRunning(),
      "cleanup thread should be running, and it should wait for the leaks"
    )

    cleaners.get(1).clean()

    list.set(0, null)
    System.gc()
    System.gc()

    list.clear()
    System.gc()
    System.gc()

    awaitUntil(
      "The cleanup thread should detect leaks and terminate within 5-10 seconds after GC",
      ofSeconds(20),
      () => !t.isThreadRunning()
    )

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
    val list = newObjects(1)

    val cleanable: LazyCleaner.Cleanable[RuntimeException] =
      t.register(
        list.get(0),
        new LazyCleaner.CleaningAction[RuntimeException] {
          def onClean(leak: Boolean): Unit = cleaned.set(true)
        }
      )

    assert(
      t.isThreadRunning(),
      "cleanup thread should be running when there are objects to monitor"
    )

    // Manually clean the object
    cleanable.clean()

    // Verify it was cleaned
    assert(cleaned.get(), "Object should be cleaned after manual clean")

    // Clear the reference and verify cleanup thread eventually stops
    list.clear()
    System.gc()
    System.gc()

    awaitUntil(
      "Cleanup thread should stop when no objects remain",
      ofSeconds(10),
      () => !t.isThreadRunning()
    )
  }

  // The registrations of exceptionsDuringCleanupAreHandled, in their own frame:
  // Scala Native scans stacks conservatively, so temporaries of the test body
  // could otherwise keep the referents reachable.
  private def registerThrowingAndPlain(
      t: LazyCleanerImpl,
      list: JList[AnyRef],
      cleanupCount: AtomicInteger,
      secondCleaned: AtomicBoolean
  ): Unit = {
    // Register object that throws during cleanup
    t.register(
      list.get(0),
      new LazyCleaner.CleaningAction[RuntimeException] {
        def onClean(leak: Boolean): Unit = {
          cleanupCount.incrementAndGet()
          throw new IllegalStateException("test exception from CleaningAction")
        }
      }
    )

    // Register another object that should still be cleaned
    t.register(
      list.get(1),
      new LazyCleaner.CleaningAction[RuntimeException] {
        def onClean(leak: Boolean): Unit = secondCleaned.set(true)
      }
    )
  }

  test("exceptionsDuringCleanupAreHandled") {
    val t = new LazyCleanerImpl("test-cleaner", ofSeconds(5))

    val cleanupCount = new AtomicInteger(0)
    val list = newObjects(2)

    val secondCleaned = new AtomicBoolean(false)
    registerThrowingAndPlain(t, list, cleanupCount, secondCleaned)

    assert(
      t.isThreadRunning(),
      "cleanup thread should be running when there are objects to monitor"
    )

    // Trigger cleanup
    list.clear()
    System.gc()
    System.gc()

    awaitUntil(
      "Both cleanups should complete despite exception",
      ofSeconds(10),
      () => cleanupCount.get() == 1 && secondCleaned.get()
    )

    awaitUntil(
      "Cleanup thread should stop after all objects are cleaned",
      ofSeconds(10),
      () => !t.isThreadRunning()
    )
  }

  test("exceptionOnCleanRethrowsToCaller") {
    val t = new LazyCleanerImpl("test-cleaner", ofSeconds(5))
    val obj = new Object()
    val expectedException = new RuntimeException("test exception")

    val cleanable = t.register(
      obj,
      new LazyCleaner.CleaningAction[RuntimeException] {
        def onClean(leak: Boolean): Unit = throw expectedException
      }
    )

    val thrownException = intercept[RuntimeException](cleanable.clean())
    assert(
      thrownException eq expectedException,
      "Expected same exception instance to be thrown"
    )
  }

  // Scala Native shim specific checks below.

  test("clean is idempotent and suppresses the later GC notification") {
    val t = new LazyCleanerImpl("idempotent-cleaner", Duration.ofMillis(200))
    val calls = new AtomicInteger(0)
    val leaks = new AtomicInteger(0)
    val list = newObjects(1)
    val cleanable = t.register(
      list.get(0),
      new LazyCleaner.CleaningAction[RuntimeException] {
        def onClean(leak: Boolean): Unit = {
          calls.incrementAndGet()
          if (leak) leaks.incrementAndGet()
        }
      }
    )
    cleanable.clean()
    cleanable.clean()
    assertEquals(calls.get(), 1)
    list.clear()
    awaitUntil(
      "cleanup thread should stop",
      ofSeconds(10),
      () => !t.isThreadRunning()
    )
    assertEquals(calls.get(), 1)
    assertEquals(leaks.get(), 0)
  }

  test("thread keeps waiting for the TTL, then stops; restarts on register") {
    val t = new LazyCleanerImpl("ttl-cleaner", ofSeconds(2))
    val list = newObjects(1)
    val c = t.register(
      list.get(0),
      new LazyCleaner.CleaningAction[RuntimeException] {
        def onClean(leak: Boolean): Unit = ()
      }
    )
    assert(t.isThreadRunning())
    // wait until the cleaner thread is inside the timed wait (it renames itself
    // there); a clean() before the thread first checks the list would let it
    // exit right away, which is pgjdbc's behaviour too
    awaitThreadNamed("ttl-cleaner")
    c.clean()
    val cleanedAt = System.nanoTime()
    // the cleaner is blocked in the timed wait; it notices the empty list only
    // when the wait times out (ReferenceQueue.remove(timeout) would block forever)
    Thread.sleep(300)
    assert(t.isThreadRunning(), "thread should linger until the TTL elapses")
    awaitUntil(
      "cleanup thread should stop after the TTL",
      ofSeconds(10),
      () => !t.isThreadRunning()
    )
    val elapsedMillis = (System.nanoTime() - cleanedAt) / 1000000L
    assert(elapsedMillis >= 1500L, s"stopped too early: $elapsedMillis ms")

    val c2 = t.register(
      list.get(0),
      new LazyCleaner.CleaningAction[RuntimeException] {
        def onClean(leak: Boolean): Unit = ()
      }
    )
    assert(t.isThreadRunning(), "register should restart the thread")
    c2.clean()
    awaitUntil(
      "restarted cleanup thread should stop",
      ofSeconds(10),
      () => !t.isThreadRunning()
    )
  }

  test("thread is named while it blocks") {
    val name = "named-cleaner-" + UUID.randomUUID().toString()
    val t = new LazyCleanerImpl(name, ofSeconds(2))
    val list = newObjects(1)
    val c = t.register(
      list.get(0),
      new LazyCleaner.CleaningAction[RuntimeException] {
        def onClean(leak: Boolean): Unit = ()
      }
    )
    try {
      awaitThreadNamed(name)
    } finally c.clean()
  }
}
