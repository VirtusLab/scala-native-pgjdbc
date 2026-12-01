/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util

import java.util.concurrent.atomic.AtomicInteger

/** A facility for threads to schedule tasks for future execution in a
  * background thread.
  *
  * Scala Native's javalib does not provide `java.util.Timer` (checked up to
  * 0.5.12). This shadow follows the JDK class: one background thread per
  * timer, a binary-heap task queue ordered by next execution time, the same
  * argument checks and exception messages, fixed-delay (negative period) and
  * fixed-rate (positive period) repetition, and `cancel`/`purge` semantics.
  *
  * Difference: the JDK also registers a cleaner that stops the timer thread
  * once the `Timer` object becomes unreachable. That is not done here; the
  * thread runs until `cancel()` is called (pgjdbc's `SharedTimer` always
  * cancels its timer when the last user releases it) or, for a daemon timer,
  * until the process exits.
  */
class Timer(name: String, isDaemon: Boolean) {

  /** The timer task queue, shared with the timer thread. */
  private val queue = new TaskQueue()

  /** The timer thread. */
  private val thread = new TimerThread(queue)

  locally {
    thread.setName(name)
    thread.setDaemon(isDaemon)
    thread.start()
  }

  def this() = this("Timer-" + Timer.serialNumber(), false)
  def this(isDaemon: Boolean) = this("Timer-" + Timer.serialNumber(), isDaemon)
  def this(name: String) = this(name, false)

  /** Schedules the specified task for execution after the specified delay. */
  def schedule(task: TimerTask, delay: Long): Unit = {
    if (delay < 0) throw new IllegalArgumentException("Negative delay.")
    sched(task, System.currentTimeMillis() + delay, 0)
  }

  /** Schedules the specified task for execution at the specified time. */
  def schedule(task: TimerTask, time: Date): Unit =
    sched(task, time.getTime(), 0)

  /** Schedules the specified task for repeated fixed-delay execution,
    * beginning after the specified delay.
    */
  def schedule(task: TimerTask, delay: Long, period: Long): Unit = {
    if (delay < 0) throw new IllegalArgumentException("Negative delay.")
    if (period <= 0) throw new IllegalArgumentException("Non-positive period.")
    sched(task, System.currentTimeMillis() + delay, -period)
  }

  /** Schedules the specified task for repeated fixed-delay execution,
    * beginning at the specified time.
    */
  def schedule(task: TimerTask, firstTime: Date, period: Long): Unit = {
    if (period <= 0) throw new IllegalArgumentException("Non-positive period.")
    sched(task, firstTime.getTime(), -period)
  }

  /** Schedules the specified task for repeated fixed-rate execution, beginning
    * after the specified delay.
    */
  def scheduleAtFixedRate(task: TimerTask, delay: Long, period: Long): Unit = {
    if (delay < 0) throw new IllegalArgumentException("Negative delay.")
    if (period <= 0) throw new IllegalArgumentException("Non-positive period.")
    sched(task, System.currentTimeMillis() + delay, period)
  }

  /** Schedules the specified task for repeated fixed-rate execution, beginning
    * at the specified time.
    */
  def scheduleAtFixedRate(task: TimerTask, firstTime: Date, period: Long): Unit = {
    if (period <= 0) throw new IllegalArgumentException("Non-positive period.")
    sched(task, firstTime.getTime(), period)
  }

  /** Schedule the specified timer task for execution at the specified time
    * with the specified period, in milliseconds. If period is positive, the
    * task is scheduled for repeated execution; if period is zero, the task is
    * scheduled for one-time execution. Time is specified in Date.getTime()
    * format.
    */
  private def sched(task: TimerTask, time: Long, period0: Long): Unit = {
    if (time < 0) throw new IllegalArgumentException("Illegal execution time.")

    // Constrain value of period sufficiently to prevent numeric
    // overflow while still being effectively infinitely large.
    var period = period0
    if (Math.abs(period) > (java.lang.Long.MAX_VALUE >> 1)) period >>= 1

    queue.synchronized {
      if (!thread.newTasksMayBeScheduled)
        throw new IllegalStateException("Timer already cancelled.")

      task.lock.synchronized {
        if (task.state != TimerTask.VIRGIN)
          throw new IllegalStateException("Task already scheduled or cancelled")
        task.nextExecutionTime = time
        task.period = period
        task.state = TimerTask.SCHEDULED
      }

      queue.add(task)
      if (queue.getMin() eq task) queue.notify()
    }
  }

  /** Terminates this timer, discarding any currently scheduled tasks. Does not
    * interfere with a currently executing task (if it exists).
    */
  def cancel(): Unit = queue.synchronized {
    thread.newTasksMayBeScheduled = false
    queue.clear()
    queue.notify() // In case queue was already empty.
  }

  /** Removes all cancelled tasks from this timer's task queue. Returns the
    * number of tasks removed from the queue.
    */
  def purge(): Int = {
    var result = 0
    queue.synchronized {
      var i = queue.size()
      while (i > 0) {
        if (queue.get(i).state == TimerTask.CANCELLED) {
          queue.quickRemove(i)
          result += 1
        }
        i -= 1
      }
      if (result != 0) queue.heapify()
    }
    result
  }
}

private object Timer {

  /** This ID is used to generate thread names. */
  private val nextSerialNumber = new AtomicInteger(0)

  private def serialNumber(): Int = nextSerialNumber.getAndIncrement()
}

/** The timer's task execution thread, which waits for tasks on the timer queue,
  * executes them when they fire, reschedules repeating tasks, and removes
  * cancelled tasks and spent non-repeating tasks from the queue.
  */
private[util] final class TimerThread(queue: TaskQueue) extends Thread {

  /** Set to false by the reaper (here: by `Timer.cancel`) to inform us that
    * there are no more live references to our Timer object. Guarded by the
    * queue's monitor.
    */
  var newTasksMayBeScheduled: Boolean = true

  override def run(): Unit = {
    try {
      mainLoop()
    } finally {
      // Someone killed this Thread, behave as if Timer cancelled
      queue.synchronized {
        newTasksMayBeScheduled = false
        queue.clear() // Eliminate obsolete references
      }
    }
  }

  /** The main timer loop. */
  private def mainLoop(): Unit = {
    var running = true
    while (running) {
      try {
        var task: TimerTask | Null = null
        var taskFired = false
        queue.synchronized {
          // Wait for queue to become non-empty
          while (queue.isEmpty() && newTasksMayBeScheduled) queue.wait()
          if (queue.isEmpty()) {
            running = false // Queue is empty and will forever remain; die
          } else {
            // Queue nonempty; look at first evt and do the right thing
            val t = queue.getMin()
            var currentTime = 0L
            var executionTime = 0L
            var cancelled = false
            t.lock.synchronized {
              if (t.state == TimerTask.CANCELLED) {
                queue.removeMin()
                cancelled = true // No action required, poll queue again
              } else {
                currentTime = System.currentTimeMillis()
                executionTime = t.nextExecutionTime
                taskFired = executionTime <= currentTime
                if (taskFired) {
                  if (t.period == 0) { // Non-repeating, remove
                    queue.removeMin()
                    t.state = TimerTask.EXECUTED
                  } else { // Repeating task, reschedule
                    queue.rescheduleMin(
                      if (t.period < 0) currentTime - t.period
                      else executionTime + t.period
                    )
                  }
                }
              }
            }
            if (!cancelled) {
              task = t
              if (!taskFired) // Task hasn't yet fired; wait
                queue.wait(executionTime - currentTime)
            }
          }
        }
        if (taskFired) // Task fired; run it, holding no locks
          task.nn.run()
      } catch {
        case _: InterruptedException =>
      }
    }
  }
}

/** A priority queue of TimerTasks, ordered on nextExecutionTime: a balanced
  * binary heap in `queue(1..size)` where `queue(n)`'s children are
  * `queue(2*n)` and `queue(2*n+1)`.
  */
private[util] final class TaskQueue {
  private var queue = new Array[TimerTask | Null](128)

  /** The number of tasks in the priority queue. */
  private var count = 0

  /** Returns the number of tasks currently on the queue. */
  def size(): Int = count

  /** Adds a new task to the priority queue. */
  def add(task: TimerTask): Unit = {
    // Grow backing store if necessary
    if (count + 1 == queue.length)
      queue = Arrays.copyOf(queue, 2 * queue.length)
    count += 1
    queue(count) = task
    fixUp(count)
  }

  /** Return the "head task" of the priority queue. */
  def getMin(): TimerTask = queue(1).nn

  /** Return the ith task in the priority queue, where i ranges from 1 (the
    * head task) to the number of tasks on the queue, inclusive.
    */
  def get(i: Int): TimerTask = queue(i).nn

  /** Remove the head task from the priority queue. */
  def removeMin(): Unit = {
    queue(1) = queue(count)
    queue(count) = null // Drop extra reference to prevent memory leak
    count -= 1
    fixDown(1)
  }

  /** Removes the ith element from queue without regard for maintaining the
    * heap invariant.
    */
  def quickRemove(i: Int): Unit = {
    // Java assert (disabled by default, no -ea), not executed: i <= size
    queue(i) = queue(count)
    queue(count) = null // Drop extra ref to prevent memory leak
    count -= 1
  }

  /** Sets the nextExecutionTime associated with the head task to the
    * specified value, and adjusts priority queue accordingly.
    */
  def rescheduleMin(newTime: Long): Unit = {
    queue(1).nn.nextExecutionTime = newTime
    fixDown(1)
  }

  /** Returns true if the priority queue contains no elements. */
  def isEmpty(): Boolean = count == 0

  /** Removes all elements from the priority queue. */
  def clear(): Unit = {
    // Null out task references to prevent memory leak
    var i = 1
    while (i <= count) {
      queue(i) = null
      i += 1
    }
    count = 0
  }

  private def next(i: Int): Long = queue(i).nn.nextExecutionTime

  private def swap(a: Int, b: Int): Unit = {
    val tmp = queue(a)
    queue(a) = queue(b)
    queue(b) = tmp
  }

  /** Establishes the heap invariant assuming it holds except possibly for the
    * leaf-node indexed by k.
    */
  private def fixUp(k0: Int): Unit = {
    var k = k0
    var done = false
    while (!done && k > 1) {
      val j = k >> 1
      if (next(j) <= next(k)) done = true
      else {
        swap(j, k)
        k = j
      }
    }
  }

  /** Establishes the heap invariant in the subtree rooted at k, which is
    * assumed to satisfy the heap invariant except possibly for node k itself.
    */
  private def fixDown(k0: Int): Unit = {
    var k = k0
    var j = k << 1
    var done = false
    while (!done && j <= count && j > 0) {
      if (j < count && next(j) > next(j + 1)) j += 1 // j indexes smallest kid
      if (next(k) <= next(j)) done = true
      else {
        swap(j, k)
        k = j
        j = k << 1
      }
    }
  }

  /** Establishes the heap invariant in the entire tree, assuming nothing
    * about the order of the elements prior to the call.
    */
  def heapify(): Unit = {
    var i = count / 2
    while (i >= 1) {
      fixDown(i)
      i -= 1
    }
  }
}
