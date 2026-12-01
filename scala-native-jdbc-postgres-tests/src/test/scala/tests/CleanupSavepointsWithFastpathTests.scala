/*
 * Copyright (c) 2024, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.nio.charset.StandardCharsets
import java.sql.{Connection, PreparedStatement, ResultSet, Statement}
import java.util.Properties

import org.postgresql.{PGConnection, PGProperty}
import org.postgresql.largeobject.{LargeObject, LargeObjectManager}

/**
 * Ported from pgjdbc's CleanupSavepointsWithFastpathTest.java.
 * Tests for GitHub issue #3910: cleanupSavepoints=true causes "Unknown Response Type C."
 * error when used with Large Object operations (fastpath).
 *
 * Parameterized across BinaryMode.
 */
class CleanupSavepointsWithFastpathTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  case class Params(binaryMode: BinaryMode):
    override def toString: String = s"binary=$binaryMode"

  private val allParams: List[Params] =
    for binaryMode <- BinaryMode.values.toList
    yield Params(binaryMode)

  private def fixture(params: Params) = FunFixture[Connection](
    setup = _ =>
      val props = params.binaryMode.connProps
      PGProperty.AUTOSAVE.set(props, "always")
      PGProperty.CLEANUP_SAVEPOINTS.set(props, true)
      val c = TestUtil.openDB(props)
      c.setAutoCommit(false)
      c,
    teardown = c => TestUtil.closeDB(c)
  )

  for params <- allParams do
    fixture(params).test(s"testLargeObjectWithCleanupSavepoints ($params)") { con =>
      val stmt = con.createStatement()
      try stmt.execute("SELECT 1")
      finally stmt.close()

      val lom = con.unwrap(classOf[PGConnection]).getLargeObjectAPI()
      val oid = lom.createLO()
      try
        val lo = lom.open(oid)
        try
          val data = "Test data for issue #3910".getBytes(StandardCharsets.UTF_8)
          lo.write(data)
          lo.seek(0)
          val readBack = lo.read(data.length)
          assertEquals(readBack.toList, data.toList, "Large object data should be readable after write")
        finally lo.close()
      finally lom.delete(oid)
    }

    fixture(params).test(s"testMultipleQueriesThenLargeObject ($params)") { con =>
      val stmt = con.createStatement()
      try
        for i <- 0 until 5 do
          stmt.execute(s"SELECT $i")
      finally stmt.close()

      val lom = con.unwrap(classOf[PGConnection]).getLargeObjectAPI()
      val oid = lom.createLO()
      try
        val lo = lom.open(oid)
        try lo.write(Array[Byte](1, 2, 3, 4, 5))
        finally lo.close()
      finally lom.delete(oid)
    }

    fixture(params).test(s"testInterleavedQueriesAndLargeObjects ($params)") { con =>
      val lom = con.unwrap(classOf[PGConnection]).getLargeObjectAPI()
      for i <- 0 until 3 do
        val stmt = con.createStatement()
        val rs = stmt.executeQuery(s"SELECT $i")
        try rs.next()
        finally
          rs.close()
          stmt.close()

        val oid = lom.createLO()
        try
          val lo = lom.open(oid)
          try lo.write(s"Iteration $i".getBytes(StandardCharsets.UTF_8))
          finally lo.close()
        finally lom.delete(oid)
    }

    fixture(params).test(s"testPreparedStatementThenLargeObject ($params)") { con =>
      val ps = con.prepareStatement("SELECT ?")
      try
        ps.setInt(1, 42)
        var rs = ps.executeQuery()
        rs.next()
        rs.close()
        ps.setInt(1, 43)
        rs = ps.executeQuery()
        rs.next()
        rs.close()
      finally ps.close()

      val lom = con.unwrap(classOf[PGConnection]).getLargeObjectAPI()
      val oid = lom.createLO()
      try
        val lo = lom.open(oid)
        try lo.write(new Array[Byte](100))
        finally lo.close()
      finally lom.delete(oid)
    }

    fixture(params).test(s"testLargeObjectWithoutCleanupSavepoints ($params)") { con =>
      val stmt = con.createStatement()
      try stmt.execute("SELECT 1")
      finally stmt.close()

      val lom = con.unwrap(classOf[PGConnection]).getLargeObjectAPI()
      val oid = lom.createLO()
      try
        val lo = lom.open(oid)
        try
          val data = "Baseline test".getBytes(StandardCharsets.UTF_8)
          lo.write(data)
          lo.seek(0)
          val readBack = lo.read(data.length)
          assertEquals(readBack.toList, data.toList)
        finally lo.close()
      finally lom.delete(oid)
    }

end CleanupSavepointsWithFastpathTests
