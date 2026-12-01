/*
 * Copyright (c) 2010, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.util.concurrent.*

/**
 * Ported from pgjdbc's AbortTest.java (org.postgresql.test.jdbc4.jdbc41).
 *
 * Tests Connection.abort() behavior per JDBC 4.1 spec.
 */
class AbortTests extends BaseTest:

  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val SLEEP_SECONDS = 30
  private val SLEEP_MILLISECONDS = SLEEP_SECONDS * 1000

  conn.test("testAbort") { con =>
    val executor = Executors.newFixedThreadPool(2)
    val startTime = System.currentTimeMillis()

    val workerFuture: Future[SQLException | Null] = executor.submit(new Callable[SQLException | Null] {
      def call(): SQLException | Null =
        try
          val stmt = con.createStatement()
          stmt.execute(s"SELECT pg_sleep($SLEEP_SECONDS)")
          null
        catch
          case e: SQLException => e
    })

    val abortFuture: Future[SQLException | Null] = executor.submit(new Callable[SQLException | Null] {
      def call(): SQLException | Null =
        val abortExecutor = Executors.newSingleThreadExecutor()
        try
          con.abort(abortExecutor)
        catch
          case e: SQLException => return e
        abortExecutor.shutdown()
        try
          abortExecutor.awaitTermination(SLEEP_SECONDS, TimeUnit.SECONDS)
        catch
          case _: InterruptedException => ()
        null
    })

    val workerException = workerFuture.get()
    val endTime = System.currentTimeMillis()
    val abortException = abortFuture.get()

    if abortException != null then throw abortException
    if workerException == null then fail("Statement execution should have been aborted")
    assert(endTime - startTime < SLEEP_MILLISECONDS.toLong * 95 / 100)
    assert(con.isClosed())
  }

  conn.test("testAbortOnClosedConnection") { con =>
    con.close()
    try
      con.abort(Executors.newSingleThreadExecutor())
    catch
      case e: SQLException => fail(e.getMessage())
  }

  conn.test("abortWithNullExecutor") { con =>
    intercept[SQLException] {
      con.abort(null)
    }
  }
