/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

import munit.FunSuite

/** Regression test: PgConnection's leakHandle used to be a write-only private field, which was
  * eliminated, so the GC collected the handle and LazyCleaner closed the connection while in use.
  * Needs the docker PostgreSQL (PG_TEST_URL / PG_TEST_USER / PG_TEST_PASSWORD).
  */
class LeakHandleGcTest extends FunSuite {
  test("live connection survives GC") {
    val url = sys.env.getOrElse("PG_TEST_URL", "jdbc:postgresql://localhost:5432/test")
    val props = new java.util.Properties()
    props.setProperty("user", sys.env.getOrElse("PG_TEST_USER", "testuser"))
    props.setProperty("password", sys.env.getOrElse("PG_TEST_PASSWORD", "testpass"))
    val con = new org.postgresql.Driver().connect(url, props).nn
    var sink = 0L
    var round = 0
    while (round < 30) {
      var i = 0
      while (i < 20000) { sink += new Array[Byte](1024).length; i += 1 }
      System.gc()
      Thread.sleep(20)
      val rs = con.createStatement().executeQuery("select 1")
      assert(rs.next(), s"round $round")
      round += 1
    }
    con.close()
    assert(sink > 0)
  }
}
