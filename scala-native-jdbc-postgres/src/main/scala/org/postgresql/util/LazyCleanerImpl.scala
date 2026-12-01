/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

/* changes were made to move it into the org.postgresql.util package
 *
 * Copyright 2022 Juan Lopes
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.postgresql.util

import java.lang.ref.{Reference, ReferenceQueue, WeakReference}
import java.time.Duration
import java.util.concurrent.ForkJoinPool
import java.util.function.BooleanSupplier
import java.util.logging.{Level, Logger}


/** LazyCleaner is a utility class that allows to register objects for deferred
  * cleanup.
  *
  * <p>This is the Java 8 compatible implementation that uses PhantomReferences
  * and ForkJoinPool for deferred cleanup operations.</p>
  *
  * <p>On Java 11+, this class is replaced by a version that uses the native
  * {@link java.lang.ref.Cleaner} API via the multi-release JAR mechanism.</p>
  *
  * <p>Note: this is a driver-internal class</p>
  *
  * Scala Native: the 0.5.x javalib only integrates `WeakReference` with the GC
  * (`PhantomReference` drops its referent and queue and is never enqueued), and
  * `ReferenceQueue.remove(timeout)` computes `wait((deadline - now).min(0L))`,
  * i.e. `wait(0)`, and blocks forever. Hence `Node` extends `WeakReference`
  * and the cleaner thread waits with `poll()` plus a timed wait on the queue
  * monitor (see `RefQueueBlocker.removeWithTimeout`).
  *
  * @param threadName
  *   the name for the cleanup thread
  * @param threadTtl
  *   the maximum time the cleanup thread will wait for references
  */
class LazyCleanerImpl(threadName: String, threadTtl: Duration)
    extends LazyCleaner {

  private val queue: ReferenceQueue[AnyRef] = new ReferenceQueue[AnyRef]()
  private var threadRunning: Boolean = false
  private var first: Node[?] | Null = null

  override def register[T <: Throwable](
      obj: AnyRef,
      action: LazyCleaner.CleaningAction[T]
  ): LazyCleaner.Cleanable[T] = {
    // Java `assert`, disabled by default on the JVM (no -ea), hence not executed:
    // assert obj != action : "object handle should not be the same as cleaning action, otherwise"
    //     + " the object will never become phantom reachable, so the action will never trigger";
    add(new Node[T](obj, action))
  }

  /** Returns whether the cleanup thread is currently running.
    *
    * @return
    *   true if cleanup operations are active
    */
  def isThreadRunning(): Boolean = synchronized {
    threadRunning
  }

  private def checkEmpty(): Boolean = synchronized {
    if (first == null) {
      threadRunning = false
      true
    } else {
      false
    }
  }

  private def add[T <: Throwable](node: Node[T]): Node[T] = synchronized {
    val f = first
    if (f != null) {
      node.nextNode = f
      f.prevNode = node
    }
    first = node

    if (!threadRunning) {
      threadRunning = startThread()
    }
    node
  }

  private def startThread(): Boolean = {
    // We use ForkJoinPool to work around Thread.inheritedAccessControlContext memory leak
    // Java creates FJP threads without caller's access control context, thus we reduce
    // the surface for the leak.
    ForkJoinPool
      .commonPool()
      .execute(() => {
        // Clear setContextClassLoader to avoid leaking the classloader
        // Scala Native: Thread.setContextClassLoader does not exist (there are no
        // class loaders to leak), so this call is omitted.
        val blocker = new LazyCleanerImpl.RefQueueBlocker[AnyRef](
          queue,
          threadName,
          threadTtl,
          new BooleanSupplier { def getAsBoolean(): Boolean = checkEmpty() }
        )
        // Scala Native: the loop's `break` from the catch is the `running` flag. A break inside `try` throws
        // boundary.Break, and on Native a throw runs the system unwinder
        // (docs/benchmark-results/2026-11-21-cpu.md).
        var running = true
        locally {
          while (running && !checkEmpty()) {
            try {
              ForkJoinPool.managedBlock(blocker)
              val ref = blocker.drainOne().asInstanceOf[Node[?] | Null]
              if (ref != null) {
                ref.onClean(true)
              }
            } catch {
              case e: InterruptedException =>
                if (!blocker.isReleasable()) {
                  LazyCleanerImpl.LOGGER.log(
                    Level.FINE,
                    "Got interrupt and the cleanup queue is empty, will terminate the cleanup thread"
                  )
                  running = false
                } else {
                  LazyCleanerImpl.LOGGER.log(
                    Level.FINE,
                    "Got interrupt and the cleanup queue is NOT empty. Will ignore the interrupt"
                  )
                }
              case e: Throwable =>
                LazyCleanerImpl.LOGGER.log(
                  Level.WARNING,
                  "Unexpected exception while executing onClean",
                  e
                )
            }
          }
        }
      })
    true
  }

  private def remove(node: Node[?]): Boolean = synchronized {
    // If already removed, do nothing
    if (node.nextNode eq node) {
      false
    } else {
      // Update list
      if (first eq node) {
        first = node.nextNode
      }
      val next = node.nextNode
      if (next != null) {
        next.prevNode = node.prevNode
      }
      val prev = node.prevNode
      if (prev != null) {
        prev.nextNode = node.nextNode
      }

      // Indicate removal by pointing the cleaner to itself
      node.nextNode = node
      node.prevNode = node

      true
    }
  }

  // Scala Native: extends WeakReference instead of PhantomReference, because only
  // WeakReference is enqueued by the Scala Native GC.
  // TODO: fix upstream when proven correct
  private class Node[T <: Throwable](
      referent: AnyRef,
      action: LazyCleaner.CleaningAction[T]
  ) extends WeakReference[AnyRef](referent, queue)
      with LazyCleaner.Cleanable[T]
      with LazyCleaner.CleaningAction[T] {
    // named prevNode/nextNode: java.lang.ref.Reference already has a final `next`
    var prevNode: Node[?] | Null = null
    var nextNode: Node[?] | Null = null
    // Objects.requireNonNull(referent); // poor man`s reachabilityFence

    @throws[T]
    override def clean(): Unit = {
      onClean(false)
    }

    @throws[T]
    override def onClean(leak: Boolean): Unit = {
      if (remove(this)) {
        action.onClean(leak)
      }
    }
  }
}

object LazyCleanerImpl {
  private val LOGGER: Logger =
    Logger.getLogger(classOf[LazyCleanerImpl].getName())

  private val instance: LazyCleanerImpl = new LazyCleanerImpl(
    "PostgreSQL-JDBC-Cleaner",
    Duration.ofMillis(
      java.lang.Long.getLong("pgjdbc.config.cleanup.thread.ttl", 30000L)
    )
  )

  /** Returns a default cleaner instance.
    *
    * <p>Note: this is driver-internal API.</p>
    * @return
    *   the instance of LazyCleaner
    */
  def getInstance(): LazyCleanerImpl = instance

  /** RefQueueBlocker retrieves references from the reference queue without
    * blocking ForkJoinPool CPU threads.
    *
    * @tparam T
    *   the type of the objects referenced by the {@link Reference}s in the
    *   queue
    */
  private class RefQueueBlocker[T](
      queue: ReferenceQueue[T],
      threadName: String,
      blockTimeout: Duration,
      shouldTerminate: BooleanSupplier
  ) extends ForkJoinPool.ManagedBlocker {
    private var ref: Reference[? <: T] | Null = null
    private val blockTimeoutMillis: Long = blockTimeout.toMillis()

    override def isReleasable(): Boolean = {
      if (ref != null || shouldTerminate.getAsBoolean()) {
        true // already have a ref from a previous call
      } else {
        // non-blocking check
        ref = queue.poll()
        // no need to block if we already have a ref from a previous call
        ref != null
      }
    }

    @throws[InterruptedException]
    override def block(): Boolean = {
      if (isReleasable()) {
        true
      } else {
        val currentThread = Thread.currentThread()
        // ForkJoinPool reuses threads, so we set the thread name just for the blocking operation
        val oldName = currentThread.getName()
        try {
          currentThread.setName(threadName)
          // Perform blocking operation
          ref = removeWithTimeout(blockTimeoutMillis)
        } finally {
          currentThread.setName(oldName)
        }
        false
      }
    }

    /** Scala Native replacement for `queue.remove(timeoutMillis)`: the javalib
      * version computes `wait((deadline - now).min(0L))` = `wait(0)` and never
      * times out. `ReferenceQueue.enqueue` calls `notifyAll()` on the queue
      * while holding its monitor, so polling and waiting under that monitor
      * cannot miss an enqueue. Like `remove(timeout)`, this returns null when
      * the timeout elapses and throws InterruptedException when interrupted.
      */
    // TODO: fix upstream when proven correct
    @throws[InterruptedException]
    private def removeWithTimeout(timeoutMillis: Long): Reference[? <: T] | Null = {
      if (timeoutMillis < 0) throw new IllegalArgumentException()
      val deadline = System.nanoTime() + timeoutMillis * 1000000L
      queue.synchronized {
        var result: Reference[? <: T] | Null = queue.poll()
        var remainingNanos = deadline - System.nanoTime()
        while (result == null && (timeoutMillis == 0 || remainingNanos > 0)) {
          if (timeoutMillis == 0) {
            queue.wait()
          } else {
            // round up so that a sub-millisecond remainder never becomes wait(0)
            queue.wait((remainingNanos + 999999L) / 1000000L)
          }
          result = queue.poll()
          remainingNanos = deadline - System.nanoTime()
        }
        result
      }
    }

    def drainOne(): Reference[? <: T] | Null = {
      val ref = this.ref
      this.ref = null
      ref
    }
  }
}
