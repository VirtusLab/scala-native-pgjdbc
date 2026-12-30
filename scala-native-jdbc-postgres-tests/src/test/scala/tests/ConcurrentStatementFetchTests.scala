/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, PreparedStatement, ResultSet}
import java.util.Properties

import org.postgresql.core.ServerVersion

/**
 * Ported from pgjdbc's ConcurrentStatementFetchTest.java.
 * Parameterized across AutoCommit, fetchSize, and BinaryMode.
 */
class ConcurrentStatementFetchTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  enum AutoCommit:
    case YES, NO

  case class Params(autoCommit: AutoCommit, fetchSize: Int, binaryMode: BinaryMode):
    override def toString: String = s"autoCommit=$autoCommit, fetchSize=$fetchSize, binary=$binaryMode"

  private val allParams: List[Params] =
    for
      autoCommit <- AutoCommit.values.toList
      fetchSize <- List(1, 2, 20)
      binaryMode <- BinaryMode.values.toList
    yield Params(autoCommit, fetchSize, binaryMode)

  private def fixture(params: Params) = FunFixture[Connection](
    setup = _ =>
      val props = params.binaryMode.connProps
      val c = TestUtil.openDB(props)
      c.setAutoCommit(params.autoCommit == AutoCommit.YES)
      c,
    teardown = c => TestUtil.closeDB(c)
  )

  for params <- allParams do
    fixture(params).test(s"testFetchTwoStatements ($params)") { con =>
      // This test fails at 8.2 in autocommit=false, works with 8.4+
      if params.autoCommit == AutoCommit.NO then
        assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_4),
          "Requires server >= 8.4 for autocommit=false")

      var ps1: PreparedStatement = null
      var ps2: PreparedStatement = null
      try
        ps1 = con.prepareStatement("select * from generate_series(0, 9)")
        ps1.setFetchSize(params.fetchSize)
        val rs1 = ps1.executeQuery()
        ps2 = con.prepareStatement("select * from generate_series(10, 19)")
        ps2.setFetchSize(params.fetchSize)
        val rs2 = ps2.executeQuery()

        for i <- 0 until 10 do
          assert(rs1.next())
          assert(rs2.next())
          assertEquals(rs1.getInt(1), i, s"Row#$i, resultset 1")
          assertEquals(rs2.getInt(1), i + 10, s"Row#$i, resultset 2")
        assert(!rs1.next())
        assert(!rs2.next())
      finally
        TestUtil.closeQuietly(ps1)
        TestUtil.closeQuietly(ps2)
    }

end ConcurrentStatementFetchTests
