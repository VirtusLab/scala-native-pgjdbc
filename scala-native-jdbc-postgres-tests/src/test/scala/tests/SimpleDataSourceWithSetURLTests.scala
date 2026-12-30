/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.Driver.parseURL
import org.postgresql.PGProperty
import org.postgresql.jdbc2.optional.SimpleDataSource

/**
 * Ported from pgjdbc's SimpleDataSourceWithSetURLTest.java.
 * Performs the basic tests defined in the superclass. Configures via setURL method.
 */
class SimpleDataSourceWithSetURLTests extends BaseDataSourceTests:

  override protected def initializeDataSource(): Unit =
    if bds == null then
      bds = new SimpleDataSource()
      bds.setURL(s"jdbc:postgresql://${TestUtil.getServer()}:${TestUtil.getPort()}/${TestUtil.getDatabase()}?prepareThreshold=${TestUtil.getPrepareThreshold()}")
      bds.setUser(TestUtil.getUser())
      bds.setPassword(TestUtil.getPassword())
      bds.setProtocolVersion(TestUtil.getProtocolVersion())

  dsFixture.test("testGetURL") { _ =>
    con = getDataSourceConnection()
    val url = bds.getURL()
    val properties = parseURL(url, null)
    assertEquals(properties.getProperty(PGProperty.PG_HOST.getName()), TestUtil.getServer())
    assertEquals(properties.getProperty(PGProperty.PG_PORT.getName()), TestUtil.getPort().toString)
    assertEquals(properties.getProperty(PGProperty.PG_DBNAME.getName()), TestUtil.getDatabase())
    assertEquals(properties.getProperty(PGProperty.PREPARE_THRESHOLD.getName()), TestUtil.getPrepareThreshold().toString)
    con.close()
  }

  dsFixture.test("testSetURL") { _ =>
    initializeDataSource()
    assertEquals(bds.getServerName(), TestUtil.getServer())
    assertEquals(bds.getPortNumber(), TestUtil.getPort().toInt)
    assertEquals(bds.getDatabaseName(), TestUtil.getDatabase())
    assertEquals(bds.getPrepareThreshold(), TestUtil.getPrepareThreshold())
  }

end SimpleDataSourceWithSetURLTests
