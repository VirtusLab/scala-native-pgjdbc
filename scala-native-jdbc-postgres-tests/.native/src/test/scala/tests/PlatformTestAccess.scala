package tests

import org.postgresql.core.{PGStream, QueryExecutor}

import java.util.TimeZone

/** Access to driver internals that pgjdbc's tests read through reflection.
  *
  * Scala Native version: there is no `Class.getDeclaredField` (a reachable call to it does not link),
  * so the same fields are read directly through package-level accessors in the test tree
  * (`org.postgresql.core.NativeTestAccess`, `org.postgresql.jdbc.NativeTestAccess`). The JVM version
  * (`.jvm/src/test/scala`) keeps pgjdbc's reflection.
  */
object PlatformTestAccess:

  /** The connection's PGStream (pgjdbc ConnectionTest.pGStreamSettings). */
  def pgStream(queryExecutor: QueryExecutor): PGStream =
    org.postgresql.core.NativeTestAccess.pgStream(queryExecutor)

  /** The cached default time zone of a PreparedStatement or ResultSet, or null when not set
    * (pgjdbc TimezoneCachingTest.getTimeZoneCache).
    */
  def timeZoneCache(obj: Any): TimeZone | Null =
    org.postgresql.jdbc.NativeTestAccess.defaultTimeZone(obj)
