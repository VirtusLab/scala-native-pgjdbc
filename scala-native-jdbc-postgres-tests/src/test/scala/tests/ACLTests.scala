/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.jdbc.PgConnection
import org.postgresql.jdbc.PgDatabaseMetaData

/** Ported from pgjdbc's test/jdbc2/TestACL.java. */
class ACLTests extends munit.FunSuite {

  test("parseACL") {
    val pgConnection: PgConnection = null
    val a = new PgDatabaseMetaData(pgConnection) {}
    a.parseACL("{jurka=arwdRxt/jurka,permuser=rw*/jurka}", "jurka")
    a.parseACL("{jurka=a*r*w*d*R*x*t*/jurka,permuser=rw*/jurka}", "jurka")
    a.parseACL("{=,jurka=arwdRxt,permuser=rw}", "jurka")
    a.parseACL("{jurka=arwdRxt/jurka,permuser=rw*/jurka,grantuser=w/permuser}", "jurka")
    a.parseACL("{jurka=a*r*w*d*R*x*t*/jurka,permuser=rw*/jurka,grantuser=w/permuser}", "jurka")
    a.parseACL(
        "{jurka=arwdRxt/jurka,permuser=rw*/jurka,grantuser=w/permuser,\"group permgroup=a/jurka\"}",
        "jurka")
    a.parseACL(
        "{jurka=a*r*w*d*R*x*t*/jurka,permuser=rw*/jurka,grantuser=w/permuser,\"group permgroup=a/jurka\"}",
        "jurka")
  }
}
