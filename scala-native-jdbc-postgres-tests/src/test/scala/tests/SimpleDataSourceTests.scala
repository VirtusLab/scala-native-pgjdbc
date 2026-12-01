/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.ds.PGSimpleDataSource
import org.postgresql.jdbc2.optional.SimpleDataSource

/**
 * Ported from pgjdbc's SimpleDataSourceTest.java.
 * Performs the basic tests defined in the superclass. Just adds the configuration logic.
 */
class SimpleDataSourceTests extends BaseDataSourceTests:

  override protected def initializeDataSource(): Unit =
    if bds == null then
      bds = new SimpleDataSource()
      setupDataSource(bds)

  dsFixture.test("testTypoPostgresUrl") { _ =>
    val ds = new PGSimpleDataSource()
    val url = "jdbc:postgres://localhost:5432/test"
    intercept[IllegalArgumentException] {
      ds.setUrl(url)
    }
  }

end SimpleDataSourceTests
