/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.PGProperty
import org.postgresql.util.PGPropertyUtil

import java.util.Properties

/** Ported from pgjdbc's util/PGPropertyUtilTest.java. */
class PGPropertyUtilTests extends munit.FunSuite:

  test("propertiesConsistencyCheck") {
    // PGPORT
    var properties = new Properties()
    PGProperty.PG_PORT.set(properties, "0")
    assert(!PGPropertyUtil.propertiesConsistencyCheck(properties))
    PGProperty.PG_PORT.set(properties, "1")
    assert(PGPropertyUtil.propertiesConsistencyCheck(properties))
    PGProperty.PG_PORT.set(properties, "5432")
    assert(PGPropertyUtil.propertiesConsistencyCheck(properties))
    PGProperty.PG_PORT.set(properties, "65535")
    assert(PGPropertyUtil.propertiesConsistencyCheck(properties))
    PGProperty.PG_PORT.set(properties, "65536")
    assert(!PGPropertyUtil.propertiesConsistencyCheck(properties))
    PGProperty.PG_PORT.set(properties, "abcdef")
    assert(!PGPropertyUtil.propertiesConsistencyCheck(properties))
    // any other not handled
    properties = new Properties()
    properties.setProperty("not-handled-key", "not-handled-value")
    assert(PGPropertyUtil.propertiesConsistencyCheck(properties))
  }

  // data for next two test methods
  private val TRANSLATION_TABLE: Array[Array[String]] = Array(
    Array("allowEncodingChanges", "allowEncodingChanges"),
    Array("port", "PGPORT"),
    Array("host", "PGHOST"),
    Array("dbname", "PGDBNAME"),
  )

  test("translatePGServiceToPGProperty") {
    for row <- TRANSLATION_TABLE do
      assertEquals(PGPropertyUtil.translatePGServiceToPGProperty(row(0)), row(1))
  }

  test("translatePGPropertyToPGService") {
    for row <- TRANSLATION_TABLE do
      assertEquals(PGPropertyUtil.translatePGPropertyToPGService(row(1)), row(0))
  }

end PGPropertyUtilTests
