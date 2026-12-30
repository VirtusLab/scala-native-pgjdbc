/*
 * Copyright (c) 2007, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.util.concurrent.TimeUnit

class NetworkTimeoutTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  test("setNetworkTimeout") {
    val conn = TestUtil.openDB()
    try
      conn.setNetworkTimeout(null, 0)
    finally
      TestUtil.closeDB(conn)
  }

  test("setNetworkTimeoutInvalid") {
    val conn = TestUtil.openDB()
    try
      intercept[SQLException] {
        conn.setNetworkTimeout(null, -1)
      }
    finally
      TestUtil.closeDB(conn)
  }

  test("setNetworkTimeoutValid") {
    val conn = TestUtil.openDB()
    try
      conn.setNetworkTimeout(null, TimeUnit.SECONDS.toMillis(5).toInt)
      assertEquals(conn.getNetworkTimeout().toLong, TimeUnit.SECONDS.toMillis(5))
    finally
      TestUtil.closeDB(conn)
  }

  test("setNetworkTimeoutEnforcement") {
    val conn = TestUtil.openDB()
    var stmt: Statement = null
    try
      conn.setNetworkTimeout(null, TimeUnit.SECONDS.toMillis(1).toInt)
      stmt = conn.createStatement()
      intercept[SQLException] {
        stmt.execute("SELECT pg_sleep(2)")
      }
      assert(conn.isClosed())
    finally
      TestUtil.closeQuietly(stmt)
      TestUtil.closeDB(conn)
  }
