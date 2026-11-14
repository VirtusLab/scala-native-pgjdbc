package tests

import java.io.{IOException, Serializable}
import java.rmi.MarshalledObject
import java.sql.*
import java.util.{HashMap, Hashtable}

import org.postgresql.PGConnection
import org.postgresql.ds.common.BaseDataSource
import org.postgresql.util.PSQLException

import javax.naming.*
import javax.naming.spi.{InitialContextFactory, ObjectFactory}

/**
 * Ported from pgjdbc's BaseDataSourceTest.java.
 * Common tests for all the BaseDataSource implementations.
 * Abstract class - subclasses must implement initializeDataSource().
 */
abstract class BaseDataSourceTests extends munit.FunSuite:
  val DATA_SOURCE_JNDI = "BaseDataSource"

  protected var bds: BaseDataSource = null
  protected var con: Connection = null

  protected def initializeDataSource(): Unit

  protected def getDataSourceConnection(): Connection =
    if bds == null then initializeDataSource()
    bds.getConnection()

  protected def setupDataSource(bds: BaseDataSource): Unit =
    bds.setServerName(TestUtil.getServer())
    bds.setPortNumber(TestUtil.getPort().toInt)
    bds.setDatabaseName(TestUtil.getDatabase())
    bds.setUser(TestUtil.getUser())
    bds.setPassword(TestUtil.getPassword())
    bds.setPrepareThreshold(TestUtil.getPrepareThreshold())
    bds.setProtocolVersion(TestUtil.getProtocolVersion())

  lazy val dsFixture: FunFixture[Unit] = FunFixture[Unit](
    setup = _ =>
      bds = null
      con = null
      val c = TestUtil.openDB()
      TestUtil.createTable(c, "poolingtest", "id int4 not null primary key, name varchar(50)")
      val stmt = c.createStatement()
      stmt.executeUpdate("INSERT INTO poolingtest VALUES (1, 'Test Row 1')")
      stmt.executeUpdate("INSERT INTO poolingtest VALUES (2, 'Test Row 2')")
      stmt.close()
      TestUtil.closeDB(c),
    teardown = _ =>
      if con != null then
        try con.close() catch case _: Exception => ()
      val c = TestUtil.openDB()
      TestUtil.dropTable(c, "poolingtest")
      TestUtil.closeDB(c)
  )

  dsFixture.test("testCreateDataSource".ignore) { _ =>
    initializeDataSource()
  }

  dsFixture.test("testGetConnection".ignore) { _ =>
    con = getDataSourceConnection()
    con.close()
  }

  dsFixture.test("testUseConnection".ignore) { _ =>
    con = getDataSourceConnection()
    val st = con.createStatement()
    val rs = st.executeQuery("SELECT COUNT(*) FROM poolingtest")
    assert(rs.next(), "Should have one row in SELECT COUNT result set")
    val count = rs.getInt(1)
    assert(!rs.next(), "Should only have one row in SELECT COUNT result set")
    assertEquals(count, 2, s"Count returned $count expecting 2")
    rs.close()
    st.close()
    con.close()
  }

  dsFixture.test("testDdlOverConnection".ignore) { _ =>
    con = getDataSourceConnection()
    TestUtil.createTable(con, "poolingtest", "id int4 not null primary key, name varchar(50)")
    con.close()
  }

  protected def testNotPooledEnabled: Boolean = true

  if testNotPooledEnabled then
    dsFixture.test("testNotPooledConnection".ignore) { _ =>
      val con1 = getDataSourceConnection()
      con1.close()
      val con2 = getDataSourceConnection()
      con2.close()
      assert(con1 ne con2)
    }

  dsFixture.test("testPGConnection".ignore) { _ =>
    con = getDataSourceConnection()
    try
      con.asInstanceOf[PGConnection].getNotifications()
      con.close()
    catch
      case e: Exception =>
        fail(s"Unable to call PGConnection method on pooled connection due to ${e.getClass.getName} (${e.getMessage})")
  }

  dsFixture.test("testJndi".ignore) { _ =>
    initializeDataSource()
    val oldbds = bds
    val oldurl = bds.getURL()
    val ic = getInitialContext()
    try
      ic.rebind(DATA_SOURCE_JNDI, bds)
      bds = ic.lookup(DATA_SOURCE_JNDI).asInstanceOf[BaseDataSource]
      assertNotEquals(bds, null, "Got null looking up DataSource from JNDI!")
      compareJndiDataSource(oldbds, bds)
    catch
      case e: NamingException =>
        fail(e.getMessage)

    val oldbds2 = bds
    val url = bds.getURL()
    // inline testUseConnection
    con = getDataSourceConnection()
    val st = con.createStatement()
    val rs = st.executeQuery("SELECT COUNT(*) FROM poolingtest")
    assert(rs.next(), "Should have one row in SELECT COUNT result set")
    val jndiCount = rs.getInt(1)
    assert(!rs.next(), "Should only have one row in SELECT COUNT result set")
    assertEquals(jndiCount, 2, s"Count returned $jndiCount expecting 2")
    rs.close()
    st.close()
    con.close()

    assert(oldbds2 eq bds, s"Test should not have changed DataSource ($bds != $oldbds2)!")
    assertEquals(oldurl, url, "Test should not have changed DataSource URL")
  }

  protected def getInitialContext(): InitialContext =
    val env = new Hashtable[String, Object]()
    env.put(Context.INITIAL_CONTEXT_FACTORY, classOf[MiniJndiContextFactory].getName)
    try
      new InitialContext(env)
    catch
      case e: NamingException =>
        fail(s"Unable to create InitialContext: ${e.getMessage}")
        null

  protected def compareJndiDataSource(oldbds: BaseDataSource, newbds: BaseDataSource): Unit =
    assert(!(oldbds eq newbds), "DataSource was dereferenced, should have been serialized or recreated")

end BaseDataSourceTests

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
