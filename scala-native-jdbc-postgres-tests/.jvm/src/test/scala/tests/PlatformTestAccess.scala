package tests

import org.postgresql.core.{PGStream, QueryExecutor}

import java.util.TimeZone

/** Access to driver internals that pgjdbc's tests read through reflection.
  *
  * JVM version: the tests run against real pgjdbc, so this is pgjdbc's own reflection code, unchanged.
  * The Scala Native version (`.native/src/test/scala`) reads the same fields directly, because Scala
  * Native has no `Class.getDeclaredField`; a reachable call to it does not even link.
  */
object PlatformTestAccess:

  /** The connection's PGStream (pgjdbc ConnectionTest.pGStreamSettings). */
  def pgStream(queryExecutor: QueryExecutor): PGStream =
    val f = queryExecutor.getClass().getSuperclass().getDeclaredField("pgStream")
    f.setAccessible(true)
    f.get(queryExecutor).asInstanceOf[PGStream]

  /** The cached default time zone of a PreparedStatement or ResultSet, or null when not set or not
    * readable (pgjdbc TimezoneCachingTest.getTimeZoneCache).
    */
  def timeZoneCache(obj: Any): TimeZone | Null =
    try
      val defaultTimeZoneField = obj.getClass.getDeclaredField("defaultTimeZone")
      defaultTimeZoneField.setAccessible(true)
      defaultTimeZoneField.get(obj).asInstanceOf[TimeZone]
    catch
      case _: Exception => null
