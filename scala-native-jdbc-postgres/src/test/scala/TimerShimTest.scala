/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

import munit.FunSuite

import java.util.{Timer, TimerTask}
import java.util.concurrent.{CountDownLatch, TimeUnit}
import java.util.concurrent.atomic.AtomicInteger

/** Checks the java.util.Timer shadow in the core module (javalib has no Timer; the previous
  * shadow never ran tasks, so query timeouts never cancelled anything).
  */
class TimerShimTest extends FunSuite {

  private def task(f: => Unit): TimerTask = new TimerTask { def run(): Unit = f }

  test("a scheduled task runs after its delay, in delay order") {
    val timer = new Timer("TimerShimTest", true)
    try {
      val order = new java.util.concurrent.ConcurrentLinkedQueue[Int]()
      val done = new CountDownLatch(3)
      val start = System.nanoTime()
      timer.schedule(task { order.add(3); done.countDown() }, 300)
      timer.schedule(task { order.add(1); done.countDown() }, 50)
      timer.schedule(task { order.add(2); done.countDown() }, 150)
      assert(done.await(5, TimeUnit.SECONDS), "tasks did not run")
      val ms = (System.nanoTime() - start) / 1000000
      assert(ms >= 290, s"ran too early: $ms ms")
      assertEquals(order.toString, "[1, 2, 3]")
    } finally timer.cancel()
  }

  test("a cancelled task does not run and purge removes it") {
    val timer = new Timer(true)
    try {
      val ran = new AtomicInteger()
      val t = task(ran.incrementAndGet())
      timer.schedule(t, 100)
      assert(t.cancel(), "cancel of a scheduled task returns true")
      assert(!t.cancel(), "second cancel returns false")
      assertEquals(timer.purge(), 1)
      Thread.sleep(250)
      assertEquals(ran.get(), 0)
    } finally timer.cancel()
  }

  test("fixed-delay repetition runs repeatedly until cancelled") {
    val timer = new Timer(true)
    try {
      val latch = new CountDownLatch(3)
      val t = task(latch.countDown())
      timer.schedule(t, 0, 20)
      assert(latch.await(5, TimeUnit.SECONDS), "repeating task did not repeat")
      t.cancel()
    } finally timer.cancel()
  }

  test("argument and state checks match the JDK") {
    val timer = new Timer(true)
    val t = task(())
    intercept[IllegalArgumentException](timer.schedule(t, -1))
      .let(e => assertEquals(e.getMessage, "Negative delay."))
    intercept[IllegalArgumentException](timer.schedule(t, 0, 0))
      .let(e => assertEquals(e.getMessage, "Non-positive period."))
    timer.schedule(t, 10000)
    intercept[IllegalStateException](timer.schedule(t, 10000))
      .let(e => assertEquals(e.getMessage, "Task already scheduled or cancelled"))
    timer.cancel()
    intercept[IllegalStateException](timer.schedule(task(()), 10))
      .let(e => assertEquals(e.getMessage, "Timer already cancelled."))
  }

  extension [A](a: A) private def let(f: A => Unit): Unit = f(a)
}
