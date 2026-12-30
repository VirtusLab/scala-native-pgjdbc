/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.ds.common.BaseDataSource

/**
 * Ported from pgjdbc's BaseDataSourceFailoverUrlsTest.java.
 * Tests that failover urls survive the parse/rebuild roundtrip with and without specific ports.
 */
class BaseDataSourceFailoverUrlsTests extends munit.FunSuite:

  private val DEFAULT_PORT = "5432"

  private def newDS(): BaseDataSource = new BaseDataSource:
    override def getDescription(): String = "BaseDataSourceFailoverUrlsTest-DS"

  private def jdbcUrlStripParams(in: String): String =
    in.replaceAll("\\?.*$", "")

  private def assertUrlWithoutParamsEquals(expected: String, url: String): Unit =
    assertEquals(jdbcUrlStripParams(url), expected)

  private def roundTripFromUrl(in: String, expected: String): Unit =
    val bds = newDS()

    bds.setUrl(in)
    assertUrlWithoutParamsEquals(expected, bds.getURL())

    bds.setFromReference(bds.getReference())
    assertUrlWithoutParamsEquals(expected, bds.getURL())

    bds.initializeFrom(bds)
    assertUrlWithoutParamsEquals(expected, bds.getURL())

  test("fullDefault") {
    roundTripFromUrl(
      "jdbc:postgresql://server/database",
      s"jdbc:postgresql://server:${DEFAULT_PORT}/database"
    )
  }

  test("twoNoPorts") {
    roundTripFromUrl(
      "jdbc:postgresql://server1,server2/database",
      s"jdbc:postgresql://server1:${DEFAULT_PORT},server2:${DEFAULT_PORT}/database"
    )
  }

  test("twoWithPorts") {
    roundTripFromUrl(
      "jdbc:postgresql://server1:1234,server2:2345/database",
      "jdbc:postgresql://server1:1234,server2:2345/database"
    )
  }

  test("twoFirstPort") {
    roundTripFromUrl(
      "jdbc:postgresql://server1,server2:2345/database",
      s"jdbc:postgresql://server1:${DEFAULT_PORT},server2:2345/database"
    )
  }

  test("twoLastPort") {
    roundTripFromUrl(
      "jdbc:postgresql://server1:2345,server2/database",
      s"jdbc:postgresql://server1:2345,server2:${DEFAULT_PORT}/database"
    )
  }

  test("nullPorts") {
    val bds = newDS()
    bds.setDatabaseName("database")
    bds.setPortNumbers(null)
    assertUrlWithoutParamsEquals("jdbc:postgresql://localhost/database", bds.getURL())
    assertEquals(bds.getPortNumber(), 0)
    assertEquals(bds.getPortNumbers()(0), 0)
  }

  test("emptyPorts") {
    val bds = newDS()
    bds.setDatabaseName("database")
    bds.setPortNumbers(new Array[Int](0))
    assertUrlWithoutParamsEquals("jdbc:postgresql://localhost/database", bds.getURL())
    assertEquals(bds.getPortNumber(), 0)
    assertEquals(bds.getPortNumbers()(0), 0)
  }

  test("wrongNumberOfPorts") {
    val bds = newDS()
    bds.setDatabaseName("database")
    bds.setServerNames(Array("localhost", "localhost1"))
    bds.setPortNumbers(Array(6432))
    intercept[IllegalArgumentException] {
      bds.getUrl()
    }
  }

end BaseDataSourceFailoverUrlsTests
