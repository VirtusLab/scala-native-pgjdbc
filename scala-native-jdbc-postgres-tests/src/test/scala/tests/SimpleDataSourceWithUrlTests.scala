/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.jdbc2.optional.SimpleDataSource

/**
 * Ported from pgjdbc's SimpleDataSourceWithUrlTest.java.
 * Performs the basic tests defined in the superclass. Configures via setUrl method.
 */
class SimpleDataSourceWithUrlTests extends BaseDataSourceTests:

  override protected def initializeDataSource(): Unit =
    if bds == null then
      bds = new SimpleDataSource()
      bds.setUrl(s"jdbc:postgresql://${TestUtil.getServer()}:${TestUtil.getPort()}/${TestUtil.getDatabase()}?prepareThreshold=${TestUtil.getPrepareThreshold()}")
      bds.setUser(TestUtil.getUser())
      bds.setPassword(TestUtil.getPassword())
      bds.setProtocolVersion(TestUtil.getProtocolVersion())

end SimpleDataSourceWithUrlTests
