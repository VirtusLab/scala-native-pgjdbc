/*
 * Copyright (c) 2025, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

import java.util.Properties

import org.postgresql.PGProperty
import org.postgresql.core.{Encoding, PGStream, ProtocolVersion}
import org.postgresql.util.HostSpec

/** End-to-end smoke test for [[org.postgresql.core.PGStream]]. Verifies that
  * the libpq-backed connection wrapper can open a real connection to the
  * docker-compose postgres instance, set/inspect connection state, and clean up
  * via close().
  *
  * Connection params come from PG_TEST_* env vars (matching the libpq smoke
  * test) so this can be pointed at any reachable Postgres without recompiling.
  */
class PGStreamSmokeTest extends munit.FunSuite:

  private def hostSpec: HostSpec =
    val host = sys.env.getOrElse("PG_TEST_HOST", "localhost")
    val port = sys.env.getOrElse("PG_TEST_PORT", "5432").toInt
    new HostSpec(host, port)

  private def info: Properties =
    val p = new Properties()
    PGProperty.USER.set(p, sys.env.getOrElse("PG_TEST_USER", "test"))
    PGProperty.PASSWORD.set(p, sys.env.getOrElse("PG_TEST_PASSWORD", "test"))
    PGProperty.PG_DBNAME.set(p, sys.env.getOrElse("PG_TEST_DB", "test"))
    p

  test("connect, set protocol version, close") {
    val stream = PGStream.connect(hostSpec, info)
    try
      assert(!stream.isClosed(), "stream should be open right after connect")
      assert(stream.getConn() != null, "raw libpq pointer should be non-null")
      assertEquals(stream.getHostSpec(), hostSpec)

      stream.setProtocolVersion(ProtocolVersion.v3_0)
      assertEquals(stream.getProtocolVersion(), ProtocolVersion.v3_0)
    finally stream.close()

    assert(stream.isClosed(), "stream should be closed after close()")
  }

  test("encoding round-trips through libpq") {
    val stream = PGStream.connect(hostSpec, info)
    try
      val utf8 = Encoding.getDatabaseEncoding("UTF8")
      stream.setEncoding(utf8)
      // We don't compare Encoding instances by identity — just confirm the getter
      // returns the value we just set without throwing.
      assertEquals(stream.getEncoding().name(), utf8.name())
    finally stream.close()
  }

  test("connect with bad credentials raises a useful error") {
    val bad = new Properties()
    PGProperty.USER.set(bad, "definitely_not_a_real_user_xyz")
    PGProperty.PASSWORD.set(bad, "wrong")
    PGProperty.PG_DBNAME.set(bad, sys.env.getOrElse("PG_TEST_DB", "test"))

    val ex = intercept[java.sql.SQLException] {
      PGStream.connect(hostSpec, bad)
    }
    // Just ensure libpq's error message made it into the exception text.
    assert(
      ex.getMessage != null && ex.getMessage.toLowerCase.contains("authent")
        || ex.getMessage.toLowerCase.contains("role")
        || ex.getMessage.toLowerCase.contains("password"),
      s"unexpected error message: ${ex.getMessage}"
    )
  }
