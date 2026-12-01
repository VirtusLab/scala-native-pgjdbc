/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.SQLException
import java.util.logging.{Handler, Level, LogManager, LogRecord}
import java.util.regex.Pattern
import scala.collection.mutable.ListBuffer

import org.postgresql.core.TypeInfo
import org.postgresql.jdbc.PgConnection

/**
 * Ported from pgjdbc's DatabaseMetaDataCacheTest.java.
 * Tests for caching of DatabaseMetadata.
 */
class DatabaseMetaDataCacheTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val SQL_TYPE_QUERY_LOG_FILTER = Pattern.compile("querying SQL typecode for pg type")
  private val SQL_TYPE_CACHE_LOG_FILTER = Pattern.compile("caching all SQL typecodes")

  /** Inline port of TestLogHandler. */
  class TestLogHandler extends Handler:
    val records = new java.util.concurrent.ConcurrentLinkedQueue[LogRecord]()

    override def publish(record: LogRecord): Unit = records.add(record)
    override def flush(): Unit = ()
    override def close(): Unit = ()

    def getRecordsMatching(messagePattern: Pattern): List[LogRecord] =
      val matches = ListBuffer[LogRecord]()
      val it = records.iterator()
      while it.hasNext do
        val r = it.next()
        val message = r.getMessage()
        if message != null && messagePattern.matcher(message).find() then
          matches += r
      matches.toList

  case class TestFixture(con: PgConnection, log: TestLogHandler, driverLogger: java.util.logging.Logger, oldLevel: Level)

  private val fixture = FunFixture[TestFixture](
    setup = _ =>
      val con = TestUtil.openDB().asInstanceOf[PgConnection]
      val log = new TestLogHandler()
      val driverLogger = LogManager.getLogManager().getLogger("org.postgresql")
      val oldLevel = driverLogger.getLevel()
      driverLogger.addHandler(log)
      driverLogger.setLevel(Level.ALL)
      TestFixture(con, log, driverLogger, oldLevel),
    teardown = f =>
      TestUtil.closeDB(f.con)
      f.driverLogger.removeHandler(f.log)
      f.driverLogger.setLevel(f.oldLevel)
  )

  fixture.test("getSQLTypeQueryCache") { f =>
    val ti = f.con.getTypeInfo()

    var typeQueries = f.log.getRecordsMatching(SQL_TYPE_QUERY_LOG_FILTER)
    assertEquals(typeQueries.size, 0)

    ti.getSQLType("xid") // must be a type not in the hardcoded 'types' list
    typeQueries = f.log.getRecordsMatching(SQL_TYPE_QUERY_LOG_FILTER)
    assertEquals(typeQueries.size, 1)

    ti.getSQLType("xid") // this time should be from cache
    typeQueries = f.log.getRecordsMatching(SQL_TYPE_QUERY_LOG_FILTER)
    assertEquals(typeQueries.size, 1)
  }

  fixture.test("getTypeInfoUsesCache") { f =>
    f.con.getMetaData().getTypeInfo()

    val typeCacheQuery = f.log.getRecordsMatching(SQL_TYPE_CACHE_LOG_FILTER)
    assertEquals(typeCacheQuery.size, 1,
      "PgDatabaseMetadata.getTypeInfo() did not cache SQL typecodes")

    val typeQueries = f.log.getRecordsMatching(SQL_TYPE_QUERY_LOG_FILTER)
    assertEquals(typeQueries.size, 0,
      "PgDatabaseMetadata.getTypeInfo() resulted in individual queries for SQL typecodes")
  }

  fixture.test("typeForAlias") { f =>
    val ti = f.con.getTypeInfo()
    assertEquals(ti.getTypeForAlias("boolean"), "bool")
    assertEquals(ti.getTypeForAlias("Boolean"), "bool")
    assertEquals(ti.getTypeForAlias("Bool"), "bool")
    assertEquals(ti.getTypeForAlias("bogus"), "bogus")
  }

end DatabaseMetaDataCacheTests
