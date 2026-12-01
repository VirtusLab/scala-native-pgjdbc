/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.{ByteArrayOutputStream, ObjectOutputStream}
import java.sql.*

/**
 * Ported from pgjdbc's MiscTest.java.
 *
 * Some simple tests based on problems reported by users.
 */
class MiscTests extends BaseTest:

  // --- databaseSelectNullBug ---
  conn.test("databaseSelectNullBug - selecting from pg_database returns non-null ResultSet") { con =>
    val st = con.createStatement()
    val rs = st.executeQuery("select datname from pg_database")
    assert(rs != null)

    while rs.next() do
      rs.getString(1)

    rs.close()
    st.close()
  }

  // --- singleThreadCancel ---
  conn.test("singleThreadCancel - cancel does not break subsequent queries") { con =>
    val stmt = con.createStatement()
    for i <- 0 until 100 do
      val rs = stmt.executeQuery("SELECT 1")
      rs.close()
      stmt.cancel()
  }

  // --- error ---
  conn.test("error - division by zero throws serializable SQLException") { con =>
    con.setAutoCommit(false)
    val stmt = con.createStatement()
    val ex = intercept[SQLException] {
      stmt.execute("select 1/0")
    }
    // Verify that the SQLException is serializable.
    // Scala Native: no Java object serialization, see TestUtil.NoJavaSerialization.
    assume(!TestUtil.isScalaNative, TestUtil.NoJavaSerialization)
    val baos = new ByteArrayOutputStream()
    val oos = new ObjectOutputStream(baos)
    oos.writeObject(ex)
    oos.close()

    con.commit()
  }

  // --- warning ---
  conn.test("warning - SQLWarning is serializable") { con =>
    val stmt = con.createStatement()
    stmt.execute("CREATE TEMP TABLE t(a int primary key)")
    var warning = stmt.getWarnings()
    // We should get a warning about primary key index creation
    // it's possible we won't depending on the server's client_min_messages setting.
    while warning != null do
      // Verify that the SQLWarning is serializable.
      // Scala Native: no Java object serialization, see TestUtil.NoJavaSerialization.
      assume(!TestUtil.isScalaNative, TestUtil.NoJavaSerialization)
      val baos = new ByteArrayOutputStream()
      val oos = new ObjectOutputStream(baos)
      oos.writeObject(warning)
      oos.close()
      warning = warning.getNextWarning()

    stmt.close()
  }

  // --- xtestLocking ---
  conn.test("xtestLocking - locking table blocks inserts until commit".ignore) { con =>
    // TODO: @Disabled in original pgjdbc
    val con2 = TestUtil.openDB()
    try
      TestUtil.createTable(con, "test_lock", "name text")
      val st = con.createStatement()
      val st2 = con2.createStatement()
      con.setAutoCommit(false)
      st.execute("lock table test_lock")
      st2.executeUpdate("insert into test_lock ( name ) values ('hello')")
      con.commit()
      TestUtil.dropTable(con, "test_lock")
    finally
      con2.close()
  }

end MiscTests
