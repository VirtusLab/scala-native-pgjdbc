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

  /** The JavaBeans properties of `T` (pgjdbc PGPropertyTest.dataSourceProperties uses
    * `java.beans.Introspector`), computed at compile time by [[BeanIntrospection]] because Scala
    * Native has no java.beans and no `Method.invoke`.
    */
  inline def beanProperties[T]: Array[BeanProperty] = BeanIntrospection.properties[T]

  /** `System.setProperties(props)` (pgjdbc PGPropertyTest.isPresentWithParseURLResult).
    *
    * Scala Native's javalib (checked 0.5.12) has no `System.setProperties`; a reachable call does not
    * link. Its `System.getProperties()` returns the live system properties object, so the test's
    * `System.setProperties(System.getProperties())` (after editing that object in place) changes
    * nothing. This checks that it really is that object and does nothing; anything else would need
    * the missing method.
    */
  def setSystemProperties(props: java.util.Properties): Unit =
    if !(props eq System.getProperties()) then
      throw new UnsupportedOperationException(
        "System.setProperties with a different Properties object is not available on Scala Native"
      )

  /** Never called: BaseDataSourceTests.testJndi is skipped on Scala Native (TestUtil.NoJndi). It
    * exists so the shared test links; javax.naming.InitialContext, java.rmi.MarshalledObject and
    * `Class.getDeclaredConstructor` used by the JVM version do not exist here.
    */
  def jndiRebindAndLookup(name: String, obj: Object): Object =
    throw new UnsupportedOperationException(TestUtil.NoJndi)
