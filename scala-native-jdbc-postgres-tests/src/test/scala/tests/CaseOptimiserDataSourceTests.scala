/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import org.postgresql.core.BaseConnection
import org.postgresql.ds.common.BaseDataSource
import org.postgresql.jdbc2.optional.SimpleDataSource

/**
 * Ported from pgjdbc's CaseOptimiserDataSourceTest.java.
 * DataSource test to ensure the BaseConnection is configured with column sanitiser disabled.
 */
class CaseOptimiserDataSourceTests extends munit.FunSuite:

  private var bds: BaseDataSource = null

  private def initializeDataSource(): Unit =
    if bds == null then
      bds = new SimpleDataSource()
      setupDataSource(bds)
      bds.setDisableColumnSanitiser(true)

  private def setupDataSource(bds: BaseDataSource): Unit =
    bds.setServerName(TestUtil.getServer())
    bds.setPortNumber(TestUtil.getPort().toInt)
    bds.setDatabaseName(TestUtil.getDatabase())
    bds.setUser(TestUtil.getUser())
    bds.setPassword(TestUtil.getPassword())
    bds.setPrepareThreshold(TestUtil.getPrepareThreshold())
    bds.setProtocolVersion(TestUtil.getProtocolVersion())

  private def getDataSourceConnection(): Connection =
    if bds == null then initializeDataSource()
    bds.getConnection()

  val fixture: FunFixture[Unit] = FunFixture[Unit](
    setup = _ =>
      val conn = getDataSourceConnection()
      assert(conn.isInstanceOf[BaseConnection])
      val bc = conn.asInstanceOf[BaseConnection]
      assert(bc.isColumnSanitiserDisabled(),
        "Expected state [TRUE] of base connection configuration failed test.")
      val insert = conn.createStatement()
      TestUtil.createTable(conn, "allmixedup",
        """id int primary key, "DESCRIPTION" varchar(40), "fOo" varchar(3)""")
      insert.execute(TestUtil.insertSQL("allmixedup", "1,'mixed case test', 'bar'"))
      insert.close()
      conn.close(),
    teardown = _ =>
      val conn = getDataSourceConnection()
      val drop = conn.createStatement()
      drop.execute("drop table allmixedup")
      drop.close()
      conn.close()
      bds.setDisableColumnSanitiser(false)
      bds = null
  )

  fixture.test("dataSourceDisabledSanitiserPropertySucceeds") { _ =>
    val label = "FOO"
    val conn = getDataSourceConnection()
    try
      val query = conn.prepareStatement("select * from allmixedup")
      try
        if 0 < TestUtil.findColumn(query, label) then
          fail(s"Did not expect to find the column with the label [$label].")
      finally query.close()
    finally conn.close()
  }

end CaseOptimiserDataSourceTests
