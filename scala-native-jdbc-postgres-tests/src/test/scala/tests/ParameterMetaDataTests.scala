/*
 * Copyright (c) 2005, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*

/** Ported from pgjdbc's ParameterMetaDataTest.java. Parameterized across BinaryMode. */
class ParameterMetaDataTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private def paramFixture(binaryMode: BinaryMode): FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB(binaryMode.connProps)
      TestUtil.assumeNotSimpleQueryMode(
        c,
        "simple protocol only does not support describe statement requests"
      )
      TestUtil.createTable(c, "parametertest",
        "a int4, b float8, c text, d point, e timestamp with time zone")
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "parametertest")
      c.close()
  )

  for binaryMode <- BinaryMode.values do
    val fixture = paramFixture(binaryMode)

    fixture.test(s"testParameterMD (binary = $binaryMode)") { con =>
      val pstmt = con.prepareStatement(
        "SELECT a FROM parametertest WHERE b = ? AND c = ? AND d >^ ? ")
      val pmd = pstmt.getParameterMetaData()

      assertEquals(pmd.getParameterCount(), 3)
      assertEquals(pmd.getParameterType(1), Types.DOUBLE)
      assertEquals(pmd.getParameterTypeName(1), "float8")
      assertEquals(pmd.getParameterClassName(1), "java.lang.Double")
      assertEquals(pmd.getParameterType(2), Types.VARCHAR)
      assertEquals(pmd.getParameterTypeName(2), "text")
      assertEquals(pmd.getParameterClassName(2), "java.lang.String")
      assertEquals(pmd.getParameterType(3), Types.OTHER)
      assertEquals(pmd.getParameterTypeName(3), "point")
      assertEquals(pmd.getParameterClassName(3), "org.postgresql.geometric.PGpoint")

      pstmt.close()
    }

    fixture.test(s"testFailsOnBadIndex (binary = $binaryMode)") { con =>
      val pstmt = con.prepareStatement(
        "SELECT a FROM parametertest WHERE b = ? AND c = ?")
      val pmd = pstmt.getParameterMetaData()
      intercept[SQLException] {
        pmd.getParameterType(0)
      }
      intercept[SQLException] {
        pmd.getParameterType(3)
      }
      pstmt.close()
    }

    fixture.test(s"testMultiStatement (binary = $binaryMode)") { con =>
      val pstmt = con.prepareStatement(
        "SELECT a FROM parametertest WHERE b = ? AND c = ? ; SELECT b FROM parametertest WHERE a = ?")
      val pmd = pstmt.getParameterMetaData()

      assertEquals(pmd.getParameterCount(), 3)
      assertEquals(pmd.getParameterType(1), Types.DOUBLE)
      assertEquals(pmd.getParameterTypeName(1), "float8")
      assertEquals(pmd.getParameterType(2), Types.VARCHAR)
      assertEquals(pmd.getParameterTypeName(2), "text")
      assertEquals(pmd.getParameterType(3), Types.INTEGER)
      assertEquals(pmd.getParameterTypeName(3), "int4")

      pstmt.close()
    }

    fixture.test(s"testTypeChangeWithUnknown (binary = $binaryMode)") { con =>
      val pstmt = con.prepareStatement(
        "SELECT a FROM parametertest WHERE c = ? AND e = ?")
      val pmd = pstmt.getParameterMetaData()

      pstmt.setString(1, "Hi")
      pstmt.setTimestamp(2, new Timestamp(0L))

      val rs = pstmt.executeQuery()
      rs.close()
      pstmt.close()
    }

end ParameterMetaDataTests
