/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.core.{PGStream, QueryExecutor}

import java.beans.Introspector
import java.io.{IOException, Serializable}
import java.rmi.MarshalledObject
import java.util.{HashMap, Hashtable, TimeZone}
import javax.naming.*
import javax.naming.spi.{InitialContextFactory, ObjectFactory}
import scala.reflect.ClassTag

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

  /** A ResultSet's private `columnNameIndexMap`, or null when not set or not readable (pgjdbc
    * ResultSetTest.getResultSetColumnNameIndexMap).
    */
  def columnNameIndexMap(rs: java.sql.ResultSet): java.util.Map[String, Integer] | Null =
    try
      val field = rs.getClass().getDeclaredField("columnNameIndexMap")
      field.setAccessible(true)
      field.get(rs).asInstanceOf[java.util.Map[String, Integer]]
    catch
      case _: Exception => null

  /** The JVM binary name of a class, `cls.getName()` (pgjdbc ResultSetMetaDataTest.testClassesMatch). */
  def jvmClassName(cls: Class[?]): String = cls.getName()

  /** The JavaBeans properties of `T`, as pgjdbc PGPropertyTest.dataSourceProperties reads them:
    * `Introspector.getBeanInfo(T.class).getPropertyDescriptors()`, with the read/write methods
    * invoked through reflection.
    */
  inline def beanProperties[T](using ct: ClassTag[T]): Array[BeanProperty] =
    beanPropertiesOf(ct.runtimeClass)

  private def beanPropertiesOf(cls: Class[?]): Array[BeanProperty] =
    Introspector.getBeanInfo(cls).getPropertyDescriptors().map { pd =>
      val read = pd.getReadMethod()
      val write = pd.getWriteMethod()
      new BeanProperty(
        pd.getName(),
        if read == null then null else (o: AnyRef) => read.invoke(o),
        if write == null then null else (o: AnyRef, v: AnyRef) => { write.invoke(o, v); () }
      )
    }

  /** `System.setProperties(props)` (pgjdbc PGPropertyTest.isPresentWithParseURLResult). */
  def setSystemProperties(props: java.util.Properties): Unit =
    System.setProperties(props)

  /** pgjdbc BaseDataSourceTest.testJndi's round trip: `getInitialContext()` (a MiniJndiContext),
    * `ic.rebind(name, ds)`, then `ic.lookup(name)`.
    */
  @throws[NamingException]
  def jndiRebindAndLookup(name: String, obj: Object): Object =
    val ic = getInitialContext()
    ic.rebind(name, obj)
    ic.lookup(name)

  /** pgjdbc BaseDataSourceTest.getInitialContext. */
  private def getInitialContext(): InitialContext =
    val env = new Hashtable[String, Object]()
    env.put(Context.INITIAL_CONTEXT_FACTORY, classOf[MiniJndiContextFactory].getName)
    try
      new InitialContext(env)
    catch
      case e: NamingException =>
        throw new AssertionError(s"Unable to create InitialContext: ${e.getMessage}", e)

/** Mini JNDI context factory for testing. Ported from pgjdbc's MiniJndiContextFactory. */
class MiniJndiContextFactory extends InitialContextFactory:
  override def getInitialContext(environment: Hashtable[?, ?]): Context =
    new MiniJndiContext()

/** Mini JNDI context for testing. Ported from pgjdbc's MiniJndiContext. */
class MiniJndiContext extends Context:
  private val map = new HashMap[String, Object]()

  override def lookup(name: Name): Object = lookup(name.get(0))

  override def lookup(name: String): Object =
    val o = map.get(name)
    if o == null then null
    else o match
      case ref: Reference =>
        try
          val factoryClass = Class.forName(ref.getFactoryClassName())
          val fac = factoryClass.getDeclaredConstructor().newInstance().asInstanceOf[ObjectFactory]
          fac.getObjectInstance(ref, null, this, null)
        catch
          case e: Exception =>
            throw new NamingException(s"Unable to dereference to object: $e")
      case mo: MarshalledObject[?] =>
        try mo.get()
        catch
          case e @ (_: IOException | _: ClassNotFoundException) =>
            throw new NamingException(s"Unable to deserialize object: $e")
      case _ =>
        throw new NamingException("JNDI Object is neither Referenceable nor Serializable")

  override def bind(name: Name, obj: Object): Unit = rebind(name.get(0), obj)
  override def bind(name: String, obj: Object): Unit = rebind(name, obj)
  override def rebind(name: Name, obj: Object): Unit = rebind(name.get(0), obj)

  override def rebind(name: String, obj: Object): Unit =
    obj match
      case r: Referenceable =>
        map.put(name, r.getReference())
      case s: Serializable =>
        try
          val mo = new MarshalledObject[Object](obj)
          map.put(name, mo)
        catch
          case e: IOException =>
            throw new NamingException(s"Unable to serialize object to JNDI: $e")
      case _ =>
        throw new NamingException("Object to store in JNDI is neither Referenceable nor Serializable")

  override def unbind(name: Name): Unit = unbind(name.get(0))
  override def unbind(name: String): Unit = map.remove(name)
  override def rename(oldName: Name, newName: Name): Unit = rename(oldName.get(0), newName.get(0))
  override def rename(oldName: String, newName: String): Unit = map.put(newName, map.remove(oldName))
  override def list(name: Name): NamingEnumeration[NameClassPair] = null
  override def list(name: String): NamingEnumeration[NameClassPair] = null
  override def listBindings(name: Name): NamingEnumeration[Binding] = null
  override def listBindings(name: String): NamingEnumeration[Binding] = null
  override def destroySubcontext(name: Name): Unit = ()
  override def destroySubcontext(name: String): Unit = ()
  override def createSubcontext(name: Name): Context = null
  override def createSubcontext(name: String): Context = null
  override def lookupLink(name: Name): Object = null
  override def lookupLink(name: String): Object = null
  override def getNameParser(name: Name): NameParser = null
  override def getNameParser(name: String): NameParser = null
  override def composeName(name: Name, prefix: Name): Name = null
  override def composeName(name: String, prefix: String): String = null
  override def addToEnvironment(propName: String, propVal: Object): Object = null
  override def removeFromEnvironment(propName: String): Object = null
  override def getEnvironment(): Hashtable[?, ?] = null
  override def close(): Unit = ()
  override def getNameInNamespace(): String = null
