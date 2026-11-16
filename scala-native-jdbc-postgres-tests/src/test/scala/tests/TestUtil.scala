package tests

import java.sql.*
import scala.util.Try
import scala.concurrent.duration.*

enum BinaryMode:
  case Regular, Force

  def connProps: java.util.Properties =
    val props = new java.util.Properties()
    this match
      case Force =>
        props.setProperty("prepareThreshold", "-1")
        props.setProperty("binaryTransferEnable", "16") // Oid.BOOL
      case Regular => // defaults
    props

object TestUtil:

  /** True when the suite runs on Scala Native (javalib reports `java.vm.name` = "Scala Native"). */
  val isScalaNative: Boolean = System.getProperty("java.vm.name") == "Scala Native"

  /** Why tests that check Java object serialization are assumed away on Scala Native.
    *
    * pgjdbc's `PSQLException`/`PSQLWarning` (via `ServerErrorMessage`, which is `Serializable`) must
    * survive `ObjectOutputStream.writeObject` so that application servers can ship them across JVMs
    * (RMI/EJB remoting, session replication, distributed caches). The driver itself never serializes
    * them; the tests only guard that property.
    *
    * Java object serialization does not exist on Scala Native: it needs runtime reflection over fields
    * and constructors, class descriptors and `serialVersionUID` lookup, none of which Scala Native
    * provides. javalib has no `ObjectOutputStream`; the stub in scala-native-jdbc's core module throws
    * `UnsupportedOperationException`. There is also no RMI, JNDI or cross-JVM transport that could depend
    * on the property, so the check has nothing to verify on this platform. The rest of each test (the
    * driver raising the SQLException / SQLWarning) still runs. The classes keep `Serializable` and
    * their fields as in pgjdbc, so the JVM build still checks the property.
    */
  val NoJavaSerialization: String =
    "Java object serialization (ObjectOutputStream) does not exist on Scala Native; " +
      "see TestUtil.NoJavaSerialization"

  /** Why pgjdbc's JNDI test (BaseDataSourceTest.testJndi) is assumed away on Scala Native.
    *
    * The test binds a DataSource into a JNDI `InitialContext` backed by pgjdbc's MiniJndiContext and
    * looks it up again: the context stores `BaseDataSource.getReference()` and dereferences it by
    * creating the named `ObjectFactory` (PGObjectFactory) with
    * `Class.forName(name).getDeclaredConstructor().newInstance()`, falling back to Java serialization
    * (`java.rmi.MarshalledObject`) for non-Referenceable objects.
    *
    * Scala Native has none of that: no `javax.naming.InitialContext` or naming SPI, no
    * `Class.getDeclaredConstructor` (a reachable call does not link), no RMI and no Java
    * serialization. There is no JNDI container a Native application could look a DataSource up in,
    * so the test has nothing to check on this platform. The JVM build keeps it; the Reference
    * round trip itself (`getReference`/`setFromReference`) still runs on Native in
    * BaseDataSourceFailoverUrlsTests. The JVM helper is in `.jvm/src/test/scala/tests/PlatformTestAccess.scala`.
    */
  val NoJndi: String =
    "JNDI (javax.naming.InitialContext, reflective ObjectFactory construction) does not exist on " +
      "Scala Native; see TestUtil.NoJndi"

  /** Why tests that check the runtime class of a reference array differ on Scala Native.
    *
    * On the JVM every reference array knows its element type: a `String[]` reports
    * `getClass().getName() == "[Ljava.lang.String;"` and `getComponentType() == String.class`.
    * Scala Native (checked up to 0.5.12) has one class for all of them,
    * `scala.scalanative.runtime.ObjectArray`, whose `getComponentType()` is hard-coded to
    * `Object` (nativelib `runtime/Class.scala`). `ObjectArray` is `final` and `getClass` is final,
    * so neither the driver nor a wrapper can make a decoded `String[]` or `String[][]` report its
    * element type. Primitive arrays (`int[]`, `byte[]`, ...) are not affected.
    *
    * What still holds, and what tests check instead: the values decoded by `java.sql.Array.getArray()`
    * are the same objects as on the JVM (Strings, Integers, nested arrays), and casting the result
    * to the expected array type (`(String[]) arr.getArray()`) succeeds. Only reflection on the array
    * object itself (`getClass`, `getComponentType`) differs. The driver-side consequences (choosing
    * an encoder for `setObject` with a Java array) are handled in the driver; see the arrays design
    * notes in `docs/ARRAYS.md`.
    */
  val NoTypedReferenceArrays: String =
    "Scala Native reference arrays carry no element type (all are ObjectArray); " +
      "see TestUtil.NoTypedReferenceArrays"
  def getURL(): String =
    sys.env.getOrElse("PG_TEST_URL", "jdbc:postgresql://localhost:5432/test")

  def getUser(): String =
    sys.env.getOrElse("PG_TEST_USER", "testuser")

  def getPassword(): String =
    sys.env.getOrElse("PG_TEST_PASSWORD", "testpass")

  def getPrivilegedUser(): String =
    sys.env.getOrElse("PG_TEST_PRIVILEGED_USER", "test")

  def getPrivilegedPassword(): String =
    sys.env.getOrElse("PG_TEST_PRIVILEGED_PASSWORD", "test")

  /** Extract host from JDBC URL, e.g. "localhost" from "jdbc:postgresql://localhost:5432/test" */
  def getServer(): String =
    val url = getURL()
    val afterScheme = url.stripPrefix("jdbc:postgresql://")
    val hostPort = afterScheme.takeWhile(c => c != '/' && c != '?')
    val host = if hostPort.contains(":") then hostPort.takeWhile(_ != ':') else hostPort
    if host.isEmpty then "localhost" else host

  /** Extract port from JDBC URL, e.g. "5432" from "jdbc:postgresql://localhost:5432/test" */
  def getPort(): String =
    val url = getURL()
    val afterScheme = url.stripPrefix("jdbc:postgresql://")
    val hostPort = afterScheme.takeWhile(c => c != '/' && c != '?')
    if hostPort.contains(":") then hostPort.split(":").last
    else "5432"

  /** Extract database name from JDBC URL, e.g. "test" from "jdbc:postgresql://localhost:5432/test" */
  def getDatabase(): String =
    val url = getURL()
    val afterScheme = url.stripPrefix("jdbc:postgresql://")
    val afterHost = afterScheme.dropWhile(c => c != '/' && c != '?')
    val dbPart = if afterHost.startsWith("/") then afterHost.drop(1) else afterHost
    dbPart.takeWhile(c => c != '?' && c != '&')

  def openDB(): Connection =
    ensurePostgresRunning()
    DriverManager.getConnection(getURL(), getUser(), getPassword())

  def openDB(extraProps: java.util.Properties): Connection =
    ensurePostgresRunning()
    val props = new java.util.Properties()
    props.setProperty("user", getUser())
    props.setProperty("password", getPassword())
    props.putAll(extraProps)
    DriverManager.getConnection(getURL(), props)

  def openDB(host: String, port: Int, extraProps: java.util.Properties): Connection =
    ensurePostgresRunning()
    val url = s"jdbc:postgresql://$host:$port/${getDatabase()}"
    val props = new java.util.Properties()
    props.setProperty("user", getUser())
    props.setProperty("password", getPassword())
    props.putAll(extraProps)
    DriverManager.getConnection(url, props)

  def closeDB(con: Connection): Unit =
    if con != null then con.close()

  def createTable(con: Connection, name: String, columns: String): Unit =
    dropTable(con, name)
    val stmt = con.createStatement()
    try stmt.executeUpdate(s"CREATE TABLE $name ($columns)")
    finally stmt.close()

  def createTempTable(con: Connection, name: String, columns: String): Unit =
    dropTable(con, name)
    val stmt = con.createStatement()
    try stmt.executeUpdate(s"CREATE TEMP TABLE $name ($columns)")
    finally stmt.close()

  def dropTable(con: Connection, name: String): Unit =
    val stmt = con.createStatement()
    try stmt.executeUpdate(s"DROP TABLE IF EXISTS $name")
    finally stmt.close()

  def createSchema(con: Connection, schema: String): Unit =
    dropSchema(con, schema)
    val stmt = con.createStatement()
    try stmt.executeUpdate(s"CREATE SCHEMA $schema")
    finally stmt.close()

  def dropSchema(con: Connection, schema: String): Unit =
    val stmt = con.createStatement()
    try stmt.executeUpdate(s"DROP SCHEMA IF EXISTS $schema CASCADE")
    finally stmt.close()

  def dropSequence(con: Connection, name: String): Unit =
    val stmt = con.createStatement()
    try stmt.executeUpdate(s"DROP SEQUENCE IF EXISTS $name")
    finally stmt.close()

  def insertSQL(table: String, values: String): String =
    s"INSERT INTO $table VALUES ($values)"

  def insertSQL(table: String, columns: String, values: String): String =
    s"INSERT INTO $table ($columns) VALUES ($values)"

  def selectSQL(table: String, columns: String): String =
    s"SELECT $columns FROM $table"

  def selectSQL(table: String, columns: String, where: String): String =
    s"SELECT $columns FROM $table WHERE $where"

  def selectSQL(table: String, columns: String, where: String, other: String): String =
    val s = s"SELECT $columns FROM $table WHERE $where"
    s"$s $other"

  def fix(v: Int, l: Int): String =
    val s = "0000000000".substring(0, l) + v.toString
    s.substring(s.length - l)

  def haveIntegerDateTimes(con: Connection): Boolean =
    con match
      case pg: org.postgresql.jdbc.PgConnection =>
        pg.getQueryExecutor().getIntegerDateTimes()
      case _ => false

  def haveMinimumServerVersion(con: Connection, version: org.postgresql.core.Version): Boolean =
    con match
      case pg: org.postgresql.jdbc.PgConnection =>
        pg.haveMinimumServerVersion(version)
      case _ => false

  /** Throws AssumptionViolatedException if callable statements are not supported (simple mode). */
  def assumeCallableStatementsSupported(con: Connection): Unit =
    val preferQueryMode = con.unwrap(classOf[org.postgresql.PGConnection]).getPreferQueryMode()
    munit.Assertions.assume(
      preferQueryMode != org.postgresql.jdbc.PreferQueryMode.SIMPLE,
      "callable statements are not fully supported in simple protocol execution mode"
    )

  def execute(con: Connection, sql: String): Unit =
    val stmt = con.createStatement()
    try stmt.execute(sql)
    finally stmt.close()

  def createView(con: Connection, name: String, sql: String): Unit =
    execute(con, s"CREATE OR REPLACE VIEW $name AS $sql")

  def dropView(con: Connection, name: String): Unit =
    execute(con, s"DROP VIEW IF EXISTS $name")

  def createMaterializedView(con: Connection, name: String, sql: String): Unit =
    execute(con, s"CREATE MATERIALIZED VIEW $name AS $sql")

  def dropMaterializedView(con: Connection, name: String): Unit =
    execute(con, s"DROP MATERIALIZED VIEW IF EXISTS $name")

  def createEnumType(con: Connection, name: String, values: String): Unit =
    dropType(con, name)
    execute(con, s"CREATE TYPE $name AS ENUM ($values)")

  def createCompositeType(con: Connection, name: String, columns: String, shouldDrop: Boolean = true): Unit =
    if shouldDrop then dropType(con, name)
    execute(con, s"CREATE TYPE $name AS ($columns)")

  def dropType(con: Connection, name: String): Unit =
    execute(con, s"DROP TYPE IF EXISTS $name CASCADE")

  def createDomain(con: Connection, name: String, definition: String): Unit =
    execute(con, s"CREATE DOMAIN $name AS $definition")

  def dropDomain(con: Connection, name: String): Unit =
    execute(con, s"DROP DOMAIN IF EXISTS $name CASCADE")

  def openPrivilegedDB(): Connection =
    ensurePostgresRunning()
    DriverManager.getConnection(getURL(), getPrivilegedUser(), getPrivilegedPassword())

  def closeQuietly(rs: ResultSet): Unit =
    try if rs != null then rs.close()
    catch case _: Exception => ()

  def closeQuietly(stmt: Statement): Unit =
    try if stmt != null then stmt.close()
    catch case _: Exception => ()

  def closeQuietly(ps: PreparedStatement): Unit =
    try if ps != null then ps.close()
    catch case _: Exception => ()

  private def isPostgresReachable(): Boolean =
    Try {
      val conn = DriverManager.getConnection(getURL(), getPrivilegedUser(), getPrivilegedPassword())
      conn.close()
      true
    }.getOrElse(false)

  private def ensurePostgresRunning(): Unit =
    if !isPostgresReachable() then
      startDockerCompose()
      waitForPostgres()

  private def startDockerCompose(): Unit =
    val pb = new ProcessBuilder("docker", "compose", "up", "-d")
    pb.directory(new java.io.File(repoRoot()))
    pb.inheritIO()
    val process = pb.start()
    process.waitFor()

  private def waitForPostgres(maxAttempts: Int = 30, delayMs: Long = 1000): Unit =
    var attempts = 0
    while attempts < maxAttempts && !isPostgresReachable() do
      Thread.sleep(delayMs)
      attempts += 1
    if attempts >= maxAttempts then
      throw new RuntimeException(
        s"PostgreSQL not reachable after $maxAttempts attempts. " +
        "Make sure docker-compose is running or set PG_TEST_URL/PG_TEST_USER/PG_TEST_PASSWORD."
      )

  def queryForString(conn: Connection, sql: String): String =
    val stmt = conn.createStatement()
    val rs = stmt.executeQuery(sql)
    assert(rs.next(), s"Query should have returned exactly one row but none was found: $sql")
    val value = rs.getString(1)
    assert(!rs.next(), s"Query should have returned exactly one row but more than one found: $sql")
    rs.close()
    stmt.close()
    value

  def terminateBackend(conn: Connection): Boolean =
    val pgConn = conn.unwrap(classOf[org.postgresql.PGConnection])
    val pid = pgConn.getBackendPID()
    // Open a separate connection to terminate the backend
    val privConn = openDB()
    try
      val stmt = privConn.prepareStatement("SELECT pg_terminate_backend(?)")
      stmt.setInt(1, pid)
      val rs = stmt.executeQuery()
      rs.next()
      val terminated = rs.getBoolean(1)
      rs.close()
      stmt.close()
      if !terminated then return false
      // Wait for backend to actually terminate
      val started = System.currentTimeMillis()
      while System.currentTimeMillis() - started < 30000 do
        val checkStmt = privConn.prepareStatement(
          "SELECT EXISTS (SELECT * FROM pg_stat_activity WHERE pid = ?)"
        )
        checkStmt.setInt(1, pid)
        val checkRs = checkStmt.executeQuery()
        checkRs.next()
        val alive = checkRs.getBoolean(1)
        checkRs.close()
        checkStmt.close()
        if !alive then return true
        Thread.sleep(10)
      false
    finally
      privConn.close()

  def assertNumberOfRows(con: Connection, tableName: String, expectedRows: Int, message: String): Unit =
    val ps = con.prepareStatement(s"select count(*) from $tableName as t")
    try
      val rs = ps.executeQuery()
      assert(rs.next(), s"count(*) from $tableName should return a row")
      val actual = rs.getInt(1)
      assert(actual == expectedRows, s"$message: expected $expectedRows rows but got $actual")
      rs.close()
    finally
      ps.close()

  def getTransactionState(con: Connection): org.postgresql.core.TransactionState =
    con.unwrap(classOf[org.postgresql.jdbc.PgConnection]).getTransactionState()

  def assertTransactionState(message: String, con: Connection, expected: org.postgresql.core.TransactionState): Unit =
    val actual = getTransactionState(con)
    assert(actual == expected, s"$message: expected $expected but got $actual")

  def getPrepareThreshold(): Int = 5

  def getProtocolVersion(): Int = 0

  def executeQuery(con: Connection, sql: String): ResultSet =
    val stmt = con.createStatement()
    stmt.executeQuery(sql)

  def findColumn(stmt: PreparedStatement, label: String): Int =
    val rs = stmt.executeQuery()
    try
      if !rs.next() then return 0
      try
        rs.findColumn(label)
      catch
        case _: SQLException => 0
    finally rs.close()

  def join(list: java.util.List[String]): String =
    val sb = new StringBuilder()
    var first = true
    val it = list.iterator()
    while it.hasNext() do
      if !first then sb.append("\n")
      sb.append(it.next())
      first = false
    sb.toString()

  def resultSetToLines(rs: ResultSet): java.util.List[String] =
    val result = new java.util.ArrayList[String]()
    val md = rs.getMetaData()
    val colCount = md.getColumnCount()
    while rs.next() do
      val sb = new StringBuilder()
      var i = 1
      while i <= colCount do
        if i > 1 then sb.append(",")
        val value = rs.getString(i)
        if value == null then sb.append("null")
        else sb.append(value)
        i += 1
      result.add(sb.toString())
    result

  val TEST_URL_PROPERTY_PREFIX = "test.url."

  def setTestUrlProperty(props: java.util.Properties, property: org.postgresql.PGProperty, value: String): Unit =
    props.setProperty(TEST_URL_PROPERTY_PREFIX + property.getName(), value)

  def getTestUrlProperty(props: java.util.Properties, property: org.postgresql.PGProperty): String =
    props.getProperty(TEST_URL_PROPERTY_PREFIX + property.getName(), property.getDefaultValue())

  def getSslTestCertPath(filename: String): String =
    val certDir = sys.env.getOrElse("PG_SSL_TEST_CERT_PATH",
      repoRoot() + "/vendor/pgjdbc/certdir")
    certDir + "/" + filename

  def assumeHaveMinimumServerVersion(version: org.postgresql.core.Version): Unit =
    val conn = openDB()
    try
      val have = haveMinimumServerVersion(conn, version)
      munit.Assertions.assume(have, s"Server version must be at least $version")
    finally
      closeDB(conn)

  def assumeSslTestsEnabled(): Unit =
    val enabled = sys.env.getOrElse("PG_SSL_TESTS_ENABLED", "false").toBoolean
    munit.Assertions.assume(enabled, "SSL tests are not enabled (set PG_SSL_TESTS_ENABLED=true)")

  def queryForBoolean(conn: Connection, sql: String): Boolean =
    val stmt = conn.createStatement()
    val rs = stmt.executeQuery(sql)
    assert(rs.next(), s"Query should have returned exactly one row but none was found: $sql")
    val value = rs.getBoolean(1)
    assert(!rs.next(), s"Query should have returned exactly one row but more than one found: $sql")
    rs.close()
    stmt.close()
    value

  private def repoRoot(): String =
    // Walk up from CWD looking for docker-compose.yml
    var dir = new java.io.File(System.getProperty("user.dir"))
    while dir != null && !new java.io.File(dir, "docker-compose.yml").exists() do
      dir = dir.getParentFile()
    if dir != null then dir.getAbsolutePath()
    else System.getProperty("user.dir")
