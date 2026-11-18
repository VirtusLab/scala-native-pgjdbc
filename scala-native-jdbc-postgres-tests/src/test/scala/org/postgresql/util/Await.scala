package org.postgresql.util

import java.time.Duration

/** Ported from pgjdbc's test helper org.postgresql.util.Await. */
object Await:

  @throws[InterruptedException]
  def until(message: String, timeout: Duration, condition: Await.Condition): Unit =
    val deadline = System.currentTimeMillis() + timeout.toMillis()
    while !condition.get() do
      if System.currentTimeMillis() > deadline then
        throw new AssertionError("Condition not met within " + timeout + ": " + message)
      Thread.sleep(100)

  trait Condition:
    def get(): Boolean
