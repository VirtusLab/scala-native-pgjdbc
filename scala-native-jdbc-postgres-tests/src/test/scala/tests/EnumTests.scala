/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Array as SqlArray, Connection, PreparedStatement, ResultSet, SQLException}
import java.util.Arrays

/**
 * Ported from pgjdbc's EnumTest.java.
 * Parameterized across BinaryMode (Regular/Force).
 */
class EnumTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(60, "s")

  private def enumFixture(binaryMode: BinaryMode) = FunFixture[Connection](
    setup = _ =>
      val c = TestUtil.openDB(binaryMode.connProps)
      TestUtil.createEnumType(c, "flag", "'duplicate','spike','new'")
      c
    ,
    teardown = c =>
      TestUtil.dropType(c, "flag")
      c.close()
  )

  for binaryMode <- List(BinaryMode.Regular, BinaryMode.Force) do

    enumFixture(binaryMode).test(s"testEnumArray ($binaryMode)") { conn =>
      val pstmt = conn.prepareStatement("SELECT '{duplicate,new}'::flag[]")
      val rs = pstmt.executeQuery()
      assert(rs.next())
      val array = rs.getArray(1)
      assertNotEquals(array, null, "{duplicate,new} should come up as a non-null array")
      val objectArray = array.getArray().asInstanceOf[Array[Object]]
      assertEquals(
        Arrays.deepToString(objectArray),
        "[duplicate, new]",
        "{duplicate,new} should come up as Java array with two entries"
      )
      assertEquals(
        objectArray(0).getClass.getName + ", " + objectArray(1).getClass.getName,
        "java.lang.String, java.lang.String",
        "Enum array entries should come up as strings"
      )
      rs.close()
      pstmt.close()
    }

    enumFixture(binaryMode).test(s"testEnumArrayArray ($binaryMode)") { conn =>
      val value = "{{duplicate,new},{spike,spike}}"
      val pstmt = conn.prepareStatement(s"SELECT '$value'::flag[][]")
      val rs = pstmt.executeQuery()
      assert(rs.next())
      val array = rs.getArray(1)
      assertNotEquals(array, null, s"$value should come up as a non-null array")
      val objectArray = array.getArray().asInstanceOf[Array[Object]]
      assertEquals(
        Arrays.deepToString(objectArray),
        "[[duplicate, new], [spike, spike]]",
        s"$value should come up as Java array with two entries"
      )
      if (!TestUtil.referenceArrayTypesErased) {
        assertEquals(
          objectArray(0).getClass.getName + ", " + objectArray(1).getClass.getName,
          "[Ljava.lang.String;, [Ljava.lang.String;",
          "Enum array entries should come up as strings"
        )
      } else {
        // Scala Native: reference arrays carry no element type, see TestUtil.NoTypedReferenceArrays.
        // The sub-arrays cannot report "[Ljava.lang.String;", so check what the class name stands
        // for: each entry is an array whose elements are Strings.
        for (entry <- objectArray) {
          assert(entry.getClass.isArray, s"${TestUtil.NoTypedReferenceArrays}: $entry is not an array")
          for (e <- entry.asInstanceOf[Array[Object]])
            assertEquals(e.getClass.getName, "java.lang.String", "Enum array entries should come up as strings")
        }
      }
      rs.close()
      pstmt.close()
    }
