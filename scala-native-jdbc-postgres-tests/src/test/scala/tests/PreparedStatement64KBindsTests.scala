/*
 * Copyright (c) 2022, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import org.postgresql.PGProperty
import org.postgresql.jdbc.PreferQueryMode
import org.postgresql.util.PSQLState

/** Ported from pgjdbc's PreparedStatement64KBindsTest.java. */
class PreparedStatement64KBindsTests extends munit.FunSuite:

  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  case class TestCase(
    numBinds: Int,
    preferQueryMode: PreferQueryMode,
    binaryMode: BinaryMode
  ):
    def name: String =
      s"executeWith65535BindsWorks [numBinds=$numBinds, preferQueryMode=$preferQueryMode, binaryMode=$binaryMode]"

  private val testCases: List[TestCase] =
    for
      preferQueryMode <- PreferQueryMode.values.toList
      binaryMode <- List(BinaryMode.Regular, BinaryMode.Force)
      numBinds <- List(32766, 32767, 32768, 65534, 65535, 65536)
    yield TestCase(numBinds, preferQueryMode, binaryMode)

  for tc <- testCases do
    val fixture = FunFixture[Connection](
      setup = { _ =>
        val props = tc.binaryMode.connProps
        PGProperty.PREFER_QUERY_MODE.set(props, tc.preferQueryMode.value())
        TestUtil.openDB(props)
      },
      teardown = { con =>
        TestUtil.closeDB(con)
      }
    )

    fixture.test(tc.name) { con =>
      val sql = Seq.fill(tc.numBinds)("?").mkString("select ARRAY[", ",", "]")

      try
        val ps = con.prepareStatement(sql)
        try
          for i <- 1 to tc.numBinds do
            ps.setString(i, "v" + i)

          val expected = java.util.Arrays.toString(
            (1 to tc.numBinds).map(i => "v" + i).toArray[Object]
          )

          val rs = ps.executeQuery()
          try
            rs.next()
            val res = rs.getArray(1)
            val elements = res.getArray().asInstanceOf[scala.Array[Object]]
            val actual = java.util.Arrays.toString(elements)

            if tc.preferQueryMode == PreferQueryMode.SIMPLE || tc.numBinds <= 65535 then
              assertEquals(actual, expected, s"SELECT query with ${tc.numBinds} should work")
            else
              fail(s"con.prepareStatement(...${tc.numBinds} binds) should fail since the wire protocol allows only 65535 parameters")
          finally
            rs.close()
        finally
          ps.close()
      catch
        case e: SQLException =>
          if tc.preferQueryMode != PreferQueryMode.SIMPLE && tc.numBinds > 65535 then
            assertEquals(
              e.getSQLState(),
              PSQLState.INVALID_PARAMETER_VALUE.getState(),
              s"con.prepareStatement(...${tc.numBinds} binds) should fail since the wire protocol allows only 65535 parameters. SQL State is "
            )
          else
            throw e
    }
