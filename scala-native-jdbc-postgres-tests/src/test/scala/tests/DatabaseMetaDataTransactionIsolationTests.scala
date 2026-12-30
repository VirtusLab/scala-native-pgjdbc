/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*

class DatabaseMetaDataTransactionIsolationTests extends BaseTest:

  // Ported from pgjdbc's DatabaseMetaDataTransactionIsolationTest.java

  // Reset to defaults before each test (mirrors Java @BeforeEach resetTransactionIsolation)
  override def beforeEach(context: BeforeEach): Unit =
    val c = TestUtil.openPrivilegedDB()
    try
      c.setAutoCommit(true)
      val st = c.createStatement()
      try st.execute(
        s"alter database ${TestUtil.getDatabase()} set default_transaction_isolation to DEFAULT"
      )
      finally st.close()
    finally TestUtil.closeDB(c)

  private def mapJdbcIsolationToPg(isolationLevel: Int): String =
    isolationLevel match
      case Connection.TRANSACTION_READ_COMMITTED  => "read committed"
      case Connection.TRANSACTION_READ_UNCOMMITTED => "read uncommitted"
      case Connection.TRANSACTION_REPEATABLE_READ  => "repeatable read"
      case Connection.TRANSACTION_SERIALIZABLE     => "serializable"
      case Connection.TRANSACTION_NONE             => "none"
      case other                                   => s"Unknown isolation level $other"

  private def assertIsolationEquals(expected: String, actual: Int, message: String): Unit =
    assertEquals(mapJdbcIsolationToPg(actual), expected, message)

  /** PostgreSQL does not update pg_catalog.pg_settings when changing
    * default_transaction_isolation, so we reconnect to get the new value. */
  private def getDefaultTransactionIsolation(): Int =
    val c = TestUtil.openDB()
    try c.getMetaData().getDefaultTransactionIsolation()
    finally TestUtil.closeDB(c)

  conn.test("connectionTransactionIsolation") { _ =>
    // Use a fresh connection to avoid side effects
    val c = TestUtil.openDB()
    try
      assertIsolationEquals(
        "read committed",
        c.getTransactionIsolation(),
        "Default connection transaction isolation in PostgreSQL is read committed"
      )
    finally TestUtil.closeDB(c)
  }

  conn.test("metadataDefaultTransactionIsolation") { _ =>
    assertIsolationEquals(
      "read committed",
      getDefaultTransactionIsolation(),
      "Default database transaction isolation in PostgreSQL is read committed"
    )
  }

  // Parameterized: alterDatabaseDefaultTransactionIsolation
  for isolationLevel <- List("read committed", "read uncommitted", "repeatable read", "serializable") do
    test(s"alterDatabaseDefaultTransactionIsolation - $isolationLevel") {
      val c = TestUtil.openPrivilegedDB()
      try
        c.setAutoCommit(true)
        val st = c.createStatement()
        try st.execute(
          s"alter database ${TestUtil.getDatabase()} set default_transaction_isolation to '$isolationLevel'"
        )
        finally st.close()

        assertIsolationEquals(
          isolationLevel,
          getDefaultTransactionIsolation(),
          s"Default transaction isolation should be $isolationLevel"
        )
      finally
        // Restore to default
        val st = c.createStatement()
        try st.execute(
          s"alter database ${TestUtil.getDatabase()} set default_transaction_isolation to DEFAULT"
        )
        finally st.close()
        TestUtil.closeDB(c)
    }

  // Parameterized: alterConnectionTransactionIsolation
  for isolationLevel <- List("read committed", "read uncommitted", "repeatable read", "serializable") do
    conn.test(s"alterConnectionTransactionIsolation - $isolationLevel") { c =>
      c.setAutoCommit(false)
      val st = c.createStatement()
      try st.execute(s"set transaction ISOLATION LEVEL $isolationLevel")
      finally st.close()

      assertIsolationEquals(
        isolationLevel,
        c.getTransactionIsolation(),
        s"Connection transaction isolation should be $isolationLevel"
      )
      c.setAutoCommit(true)
    }

  // Parameterized: setConnectionTransactionIsolation
  for isolationLevel <- List(
    Connection.TRANSACTION_SERIALIZABLE,
    Connection.TRANSACTION_REPEATABLE_READ,
    Connection.TRANSACTION_READ_COMMITTED,
    Connection.TRANSACTION_READ_UNCOMMITTED
  ) do
    conn.test(s"setConnectionTransactionIsolation - ${mapJdbcIsolationToPg(isolationLevel)}") { c =>
      c.setAutoCommit(false)
      c.setTransactionIsolation(isolationLevel)

      assertIsolationEquals(
        mapJdbcIsolationToPg(isolationLevel),
        c.getTransactionIsolation(),
        s"Connection transaction isolation should be $isolationLevel"
      )
      c.setAutoCommit(true)
    }
