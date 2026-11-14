package tests

import java.sql.*

/** Ported from pgjdbc's SimpleJdbc42Test.java. */
class SimpleJdbc42Tests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  conn.test("testSupportsRefCursors".ignore) { con =>
    assert(con.getMetaData().supportsRefCursors())
  }
