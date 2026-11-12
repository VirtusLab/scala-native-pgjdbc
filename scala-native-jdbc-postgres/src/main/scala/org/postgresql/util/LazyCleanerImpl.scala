/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
/* changes were made to move it into the org.postgresql.util package
 *
 * Copyright 2022 Juan Lopes
 *
 * Licensed under the Apache License, Version 2.0
 */

package org.postgresql.util

import java.lang.ref.{PhantomReference, Reference, ReferenceQueue}
import java.time.Duration
import java.util.concurrent.ForkJoinPool
import java.util.function.BooleanSupplier
import java.util.logging.{Level, Logger}

/** LazyCleaner is a utility class that allows to register objects for deferred
  * cleanup.
  *
  * This is the Java 8 compatible implementation that uses PhantomReferences and
  * ForkJoinPool for deferred cleanup operations.
  */
class LazyCleanerImpl(threadName: String, threadTtl: Duration)
    extends LazyCleaner {

  private val queue = new ReferenceQueue[AnyRef]()
  private var threadRunning: Boolean = false
  private var first: LazyCleanerImpl.Node[_] | Null = null

  override def register[T <: Throwable](
      obj: AnyRef,
      action: LazyCleaner.CleaningAction[T]
  ): LazyCleaner.Cleanable[T] = {
    assert(
      obj ne action.asInstanceOf[AnyRef],
      "object handle should not be the same as cleaning action, otherwise " +
        "the object will never become phantom reachable, so the action will never trigger"
    )
    add(new LazyCleanerImpl.Node[T](obj, action, queue, this))
  }

  def isThreadRunning(): Boolean = synchronized {
    threadRunning
  }

  private[util] def checkEmpty(): Boolean = synchronized {
    if (first == null) {
      threadRunning = false
      true
    } else {
      false
    }
  }

  private def add[T <: Throwable](
      node: LazyCleanerImpl.Node[T]
  ): LazyCleanerImpl.Node[T] = synchronized {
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
    ForkJoinPool
      .commonPool()
      .execute(new Runnable {
        override def run(): Unit = {
          // Scala Native has no classloader leak concern — the JVM's
          // Thread.setContextClassLoader call is intentionally omitted.
          val blocker = new LazyCleanerImpl.RefQueueBlocker[AnyRef](
            queue,
            threadName,
            threadTtl,
            new BooleanSupplier { def getAsBoolean(): Boolean = checkEmpty() }
          )
          while (!checkEmpty()) {
            try {
              ForkJoinPool.managedBlock(blocker)
              val ref = blocker.drainOne()
              if (ref != null) {
                ref.asInstanceOf[LazyCleanerImpl.Node[_]].onClean(true)
              }
            } catch {
              case _: InterruptedException =>
                if (!blocker.isReleasable()) {
                  return // terminate cleanup thread
                }
              // ignore interrupt if queue not empty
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

  private[util] def remove(node: LazyCleanerImpl.Node[_]): Boolean =
    synchronized {
      if (node.nextNode eq node) {
        return false
      }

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

      node.nextNode = node
      node.prevNode = node
      true
    }
}

object LazyCleanerImpl {
  private val LOGGER = Logger.getLogger(classOf[LazyCleanerImpl].getName)

  private val instance: LazyCleanerImpl = new LazyCleanerImpl(
    "PostgreSQL-JDBC-Cleaner",
    Duration.ofMillis(
      java.lang.Long.getLong("pgjdbc.config.cleanup.thread.ttl", 30000L)
    )
  )

  def getInstance(): LazyCleanerImpl = instance

  private class RefQueueBlocker[T](
      queue: ReferenceQueue[T],
      threadName: String,
      blockTimeout: Duration,
      shouldTerminate: BooleanSupplier
  ) extends ForkJoinPool.ManagedBlocker {
    private val blockTimeoutMillis = blockTimeout.toMillis
    private var ref: Reference[_ <: T] | Null = null

    override def isReleasable(): Boolean = {
      if (ref != null || shouldTerminate.getAsBoolean()) return true
      ref = queue.poll()
      ref != null
    }

    override def block(): Boolean = {
      if (isReleasable()) return true
      val currentThread = Thread.currentThread()
      val oldName = currentThread.getName
      try {
        currentThread.setName(threadName)
        ref = queue.remove(blockTimeoutMillis)
      } finally {
        currentThread.setName(oldName)
      }
      false
    }

    def drainOne(): Reference[_ <: T] | Null = {
      val r = ref
      ref = null
      r
    }
  }

  private[util] class Node[T <: Throwable](
      referent: AnyRef,
      action: LazyCleaner.CleaningAction[T],
      queue: ReferenceQueue[AnyRef],
      owner: LazyCleanerImpl
  ) extends PhantomReference[AnyRef](referent, queue)
      with LazyCleaner.Cleanable[T]
      with LazyCleaner.CleaningAction[T] {

    var prevNode: Node[_] | Null = null
    var nextNode: Node[_] | Null = null

    @throws[T]
    override def clean(): Unit = onClean(false)

    @throws[T]
    override def onClean(leak: Boolean): Unit = {
      if (!owner.remove(this)) return
      action.onClean(leak)
    }
  }
}
