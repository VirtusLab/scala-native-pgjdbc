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

/** Ported from pgjdbc's SimpleJdbc42Test.java. */
class SimpleJdbc42Tests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  conn.test("testSupportsRefCursors") { con =>
    assert(con.getMetaData().supportsRefCursors())
  }
