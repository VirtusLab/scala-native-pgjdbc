/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.util.concurrent.*

/** Ported from pgjdbc's TypeCacheDLLStressTest.java. */
class TypeCacheDLLStressTests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val DURATION = 5 // seconds

  val stressFixture: FunFixture[(Connection, Connection)] = FunFixture[(Connection, Connection)](
    setup = _ => {
      val con1 = TestUtil.openDB()
      val con2 = TestUtil.openDB()
      TestUtil.execute(con1, "CREATE TABLE IF NOT EXISTS create_and_drop_table (user_id serial PRIMARY KEY)")
      (con1, con2)
    },
    teardown = { case (con1, con2) =>
      try
        val cleanup = if con1.isClosed() then TestUtil.openDB() else con1
        try cleanup.setAutoCommit(true) catch { case _: Exception => () }
        TestUtil.dropTable(cleanup, "create_and_drop_table")
        if cleanup ne con1 then cleanup.close()
      catch { case _: Exception => () }
      TestUtil.closeDB(con1)
      TestUtil.closeDB(con2)
    }
  )

  stressFixture.test("createDropTableAndGetTypeInfo - concurrent type cache and DDL stress") { case (con, con2) =>
    val executor = Executors.newFixedThreadPool(2)

    val typeInfoCache: Future[Void] = executor.submit(new Callable[Void] {
      def call(): Void = {
        while (!Thread.currentThread().isInterrupted()) {
          val rs = con.getMetaData().getTypeInfo()
          rs.close()
        }
        null
      }
    })

    val createAndDrop: Future[Void] = executor.submit(new Callable[Void] {
      def call(): Void = {
        val stmt = con2.createStatement()
        while (!Thread.currentThread().isInterrupted()) {
          stmt.execute("DROP TABLE create_and_drop_table")
          stmt.execute(
            "CREATE TABLE create_and_drop_table" +
            "( user_id serial PRIMARY KEY, username VARCHAR (50) UNIQUE NOT NULL" +
            ", password VARCHAR (50) NOT NULL, email VARCHAR (355) UNIQUE NOT NULL" +
            ", created_on TIMESTAMP NOT NULL, last_login TIMESTAMP)"
          )
        }
        null
      }
    })

    try {
      typeInfoCache.get(DURATION.toLong, TimeUnit.SECONDS)
    } catch {
      case e: ExecutionException =>
        createAndDrop.cancel(true)
        throw e.getCause()
      case _: TimeoutException =>
        // Test is expected to run as long as it can
    }

    typeInfoCache.cancel(true)
    createAndDrop.cancel(true)

    try {
      createAndDrop.get(DURATION.toLong, TimeUnit.SECONDS)
    } catch {
      case e: ExecutionException =>
        throw e.getCause()
      case _: TimeoutException =>
        // Test is expected to run as long as it can
      case _: CancellationException =>
        // Ignore
    }

    executor.shutdownNow()
  }
