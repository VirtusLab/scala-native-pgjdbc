/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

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

  /** A ResultSet's `columnNameIndexMap`, or null when not set or not a PgResultSet (pgjdbc
    * ResultSetTest.getResultSetColumnNameIndexMap).
    */
  def columnNameIndexMap(rs: java.sql.ResultSet): java.util.Map[String, Integer] | Null =
    org.postgresql.jdbc.NativeTestAccess.columnNameIndexMap(rs)

  /** The JVM binary name of a class, what `cls.getName()` returns on the JVM (pgjdbc
    * ResultSetMetaDataTest.testClassesMatch compares it with ResultSetMetaData.getColumnClassName).
    *
    * Scala Native keeps primitive arrays' types (`byte[]` is its own class, `classOf[Array[Byte]]`), but
    * names them after its runtime classes: `scala.scalanative.runtime.ByteArray` instead of `[B`. The
    * eight primitive array classes are mapped to their JVM names by class identity; every other class
    * keeps `getName()`. Reference arrays are one class without an element type on Native and cannot
    * be named this way (TestUtil.NoTypedReferenceArrays).
    */
  def jvmClassName(cls: Class[?]): String =
    if cls eq classOf[Array[Byte]] then "[B"
    else if cls eq classOf[Array[Short]] then "[S"
    else if cls eq classOf[Array[Int]] then "[I"
    else if cls eq classOf[Array[Long]] then "[J"
    else if cls eq classOf[Array[Float]] then "[F"
    else if cls eq classOf[Array[Double]] then "[D"
    else if cls eq classOf[Array[Char]] then "[C"
    else if cls eq classOf[Array[Boolean]] then "[Z"
    else cls.getName()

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

  /** pgjdbc BaseDataSourceTest.testJndi's round trip (`ic.rebind(name, ds)`, then `ic.lookup(name)`)
    * with the behaviour of pgjdbc's MiniJndiContext, which the JVM version uses through a real
    * `InitialContext`.
    *
    * Scala Native has no `javax.naming.InitialContext` (the core module only shims `Reference`,
    * `Referenceable`, `ObjectFactory`, ...), no `Class.getDeclaredConstructor` and no
    * `java.rmi.MarshalledObject`, so the one-entry "context" is this method:
    *   - rebind: a `Referenceable` is stored as its `getReference()`. MiniJndiContext's fallback for
    *     other `Serializable` objects (a `MarshalledObject`) needs Java serialization, so anything that
    *     is not `Referenceable` throws `NamingException` (the data sources under test are all
    *     `Referenceable`, so the fallback is never taken by the test on either platform);
    *   - lookup: instead of `Class.forName(ref.getFactoryClassName()).getDeclaredConstructor()
    *     .newInstance()`, the factory class name is matched explicitly against the driver's object
    *     factories (an unknown name throws `NamingException`, as a failing reflective construction
    *     does in MiniJndiContext), then `fac.getObjectInstance(ref, null, null, null)` dereferences it.
    */
  @throws[javax.naming.NamingException]
  def jndiRebindAndLookup(name: String, obj: Object): Object =
    val ref: javax.naming.Reference = obj match
      case r: javax.naming.Referenceable => r.getReference()
      case _ =>
        throw new javax.naming.NamingException("Object to store in JNDI is neither Referenceable nor Serializable")
    val fac: javax.naming.spi.ObjectFactory = ref.getFactoryClassName() match
      case "org.postgresql.ds.common.PGObjectFactory" => new org.postgresql.ds.common.PGObjectFactory()
      case "org.postgresql.xa.PGXADataSourceFactory" => new org.postgresql.xa.PGXADataSourceFactory()
      case other =>
        throw new javax.naming.NamingException(s"Unable to dereference to object: unknown factory $other")
    try fac.getObjectInstance(ref, null, null, null).asInstanceOf[Object]
    catch
      case e: Exception =>
        throw new javax.naming.NamingException(s"Unable to dereference to object: $e")
