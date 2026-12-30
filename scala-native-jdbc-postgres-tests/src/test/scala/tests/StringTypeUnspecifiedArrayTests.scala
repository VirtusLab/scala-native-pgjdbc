/*
 * Copyright (c) 2007, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.Connection

import org.postgresql.PGProperty
import org.postgresql.geometric.PGbox

/** Ported from pgjdbc's StringTypeUnspecifiedArrayTest.java. */
class StringTypeUnspecifiedArrayTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private def fixture(binaryMode: BinaryMode) = FunFixture[Connection](
    setup = _ =>
      val props = binaryMode.connProps
      PGProperty.STRING_TYPE.set(props, "unspecified")
      TestUtil.openDB(props)
    ,
    teardown = c =>
      TestUtil.closeDB(c)
  )

  for binaryMode <- List(BinaryMode.Regular, BinaryMode.Force) do

    fixture(binaryMode).test(s"testCreateArrayWithNonCachedType ($binaryMode)") { con =>
      val in = new scala.Array[PGbox](0)
      val a = con.createArrayOf("box", in.asInstanceOf[scala.Array[AnyRef]])
      assertEquals(a.getBaseType(), 1111)
    }
