/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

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

  /** Why tests that check the runtime class of a reference array differ on Scala Native.
    *
    * On the JVM every reference array knows its element type: a `String[]` reports
    * `getClass().getName() == "[Ljava.lang.String;"` and `getComponentType() == String.class`.
    * Scala Native (checked up to 0.5.14) has one class for all of them,
    * `scala.scalanative.runtime.ObjectArray`, whose `getComponentType()` is
    * `Object`. `ObjectArray` is `final` and `getClass` is final,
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

  /** True when the platform erases the element type of reference arrays (see
    * [[NoTypedReferenceArrays]]): a `String[]` does not report `String` as its component type. A
    * capability check rather than [[isScalaNative]], so that tests switch to pgjdbc's expectations by
    * themselves if Scala Native ever gains typed reference arrays (docs/ARRAYS.md section 9). Same
    * test as the driver's `ArrayEncoding.referenceArrayTypesErased`.
    */
  val referenceArrayTypesErased: Boolean = classOf[scala.Array[String]].getComponentType ne classOf[String]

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
    // pgjdbc's TestUtil.openDB(Properties) merges build.properties, which sets sslpassword=sslpwd
    // (the password of the client keys in vendor/pgjdbc/certdir)
    props.setProperty("sslpassword", getSslPassword())
    props.putAll(extraProps)
    DriverManager.getConnection(getURL(extraProps), props)

  /** The password for the default SSL callback handler (pgjdbc: the `sslpassword` build property). */
  def getSslPassword(): String =
    sys.env.getOrElse("PG_SSL_PASSWORD", "sslpwd")

  /** pgjdbc's TestUtil.getURL(Properties): host, port and database come from the
    * `test.url.PGHOST` / `test.url.PGPORT` / `test.url.PGDBNAME` properties (setTestUrlProperty),
    * defaulting to the configured server; the query string of PG_TEST_URL is kept.
    *
    * pgjdbc instead appends "?ApplicationName=Driver Tests" and then every other `test.url.*` property
    * as a URL parameter. Here the URL parameters come from PG_TEST_URL (this project's stand-in for
    * build.properties), and no ported test sets a `test.url.*` property other than host/port/database,
    * so the extra-parameter loop is not ported.
    */
  def getURL(props: java.util.Properties): String =
    def prop(p: org.postgresql.PGProperty, default: String): String =
      props.getProperty(TEST_URL_PROPERTY_PREFIX + p.getName(), default)
    val server = prop(org.postgresql.PGProperty.PG_HOST, getServer())
    val port = prop(org.postgresql.PGProperty.PG_PORT, getPort())
    val database = prop(org.postgresql.PGProperty.PG_DBNAME, getDatabase())
    val query = getURL().dropWhile(_ != '?')
    s"jdbc:postgresql://$server:$port/$database$query"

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
    try stmt.executeUpdate(s"DROP SEQUENCE IF EXISTS $name CASCADE")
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

  /** Skips the test when the connection uses preferQueryMode=simple. */
  def assumeNotSimpleQueryMode(con: Connection, message: String): Unit =
    val preferQueryMode = con.unwrap(classOf[org.postgresql.PGConnection]).getPreferQueryMode()
    munit.Assertions.assume(preferQueryMode != org.postgresql.jdbc.PreferQueryMode.SIMPLE, message)

  /** Throws AssumptionViolatedException if callable statements are not supported (simple mode). */
  def assumeCallableStatementsSupported(con: Connection): Unit =
    assumeNotSimpleQueryMode(con, "callable statements are not fully supported in simple protocol execution mode")

  /** JUnit's `assertEquals(Object, Object)`, which compares with `equals`. munit's `assertEquals` compares with
    * Scala's `==`, for which `Long.valueOf(127)` and `Integer.valueOf(127)` are equal, so it does not notice a
    * boxed number of the wrong type.
    */
  def assertObjectEquals(obtained: Any, expected: Any, clue: String = "objects are not equal")(using
      munit.Location
  ): Unit =
    def show(x: Any): String =
      if x == null then "null" else s"$x (${x.asInstanceOf[AnyRef].getClass().getName()})"
    if !java.util.Objects.equals(obtained, expected) then
      munit.Assertions.fail(s"$clue: expected ${show(expected)} but got ${show(obtained)}")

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

  /** pgjdbc's TestUtil.openPrivilegedDB(Consumer<Properties>). */
  def openPrivilegedDB(props: java.util.Properties => Unit): Connection =
    val properties = new java.util.Properties()
    org.postgresql.PGProperty.USER.set(properties, getPrivilegedUser())
    org.postgresql.PGProperty.PASSWORD.set(properties, getPrivilegedPassword())
    org.postgresql.PGProperty.OPTIONS.set(properties, "-c synchronous_commit=on")
    props(properties)
    openDB(properties)

  /** pgjdbc's TestUtil.openReplicationConnection. */
  def openReplicationConnection(): Connection =
    val properties = new java.util.Properties()
    org.postgresql.PGProperty.ASSUME_MIN_SERVER_VERSION.set(properties, "9.4")
    org.postgresql.PGProperty.PROTOCOL_VERSION.set(properties, "3")
    org.postgresql.PGProperty.REPLICATION.set(properties, "database")
    // Only simple query protocol available for replication connection
    org.postgresql.PGProperty.PREFER_QUERY_MODE.set(properties, "simple")
    org.postgresql.PGProperty.USER.set(properties, getPrivilegedUser())
    org.postgresql.PGProperty.PASSWORD.set(properties, getPrivilegedPassword())
    org.postgresql.PGProperty.OPTIONS.set(properties, "-c synchronous_commit=on")
    openDB(properties)

  private def executeWithParams(con: Connection, sql: String, params: String*): Unit =
    val stm = con.prepareStatement(sql)
    try
      for (param, i) <- params.zipWithIndex do stm.setString(i + 1, param)
      stm.execute()
    finally closeQuietly(stm)

  def recreateLogicalReplicationSlot(con: Connection, slotName: String, outputPlugin: String): Unit =
    // drop previous slot
    dropReplicationSlot(con, slotName)
    executeWithParams(con, "SELECT * FROM pg_create_logical_replication_slot(?, ?)", slotName, outputPlugin)

  def recreatePhysicalReplicationSlot(con: Connection, slotName: String): Unit =
    // drop previous slot
    dropReplicationSlot(con, slotName)
    executeWithParams(con, "SELECT * FROM pg_create_physical_replication_slot(?)", slotName)

  def dropReplicationSlot(con: Connection, slotName: String): Unit =
    if haveMinimumServerVersion(con, org.postgresql.core.ServerVersion.v9_5) then
      executeWithParams(con,
        "select pg_terminate_backend(active_pid) from pg_replication_slots where active = true and slot_name = ?",
        slotName)
    waitStopReplicationSlot(con, slotName)
    executeWithParams(con,
      "select pg_drop_replication_slot(slot_name) from pg_replication_slots where slot_name = ?", slotName)

  private def isReplicationSlotActive(con: Connection, slotName: String): Boolean =
    val stm = con.prepareStatement("select active from pg_replication_slots where slot_name = ?")
    try
      stm.setString(1, slotName)
      val rs = stm.executeQuery()
      rs.next() && rs.getBoolean(1)
    finally closeQuietly(stm)

  private def waitStopReplicationSlot(con: Connection, slotName: String): Unit =
    val startWaitTime = System.currentTimeMillis()
    var timeInWait = 0L
    var stillActive = isReplicationSlotActive(con, slotName)
    while stillActive && timeInWait <= 30000 do
      Thread.sleep(100L)
      timeInWait = System.currentTimeMillis() - startWaitTime
      stillActive = isReplicationSlotActive(con, slotName)
    if stillActive then
      throw new java.util.concurrent.TimeoutException(s"Wait stop replication slot $timeInWait timeout occurs")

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

  /** Same as queryForString(...) above but with a single string param. */
  def queryForString(conn: Connection, sql: String, param: String): String =
    val stmt = conn.prepareStatement(sql)
    stmt.setString(1, param)
    val rs = stmt.executeQuery()
    assert(rs.next(), s"Query should have returned exactly one row but none was found: $sql")
    val value = rs.getString(1)
    assert(!rs.next(), s"Query should have returned exactly one row but more than one found: $sql")
    rs.close()
    stmt.close()
    value

  /** pgjdbc's TestUtil.initDriver() loads build.properties into the system properties once. This
    * TestUtil has no build.properties: it reads its configuration from environment variables on each
    * call (PG_TEST_URL, PG_TEST_USER, ...), so there is nothing to load.
    */
  def initDriver(): Unit = ()

  def terminateBackend(conn: Connection): Boolean =
    val pgConn = conn.unwrap(classOf[org.postgresql.PGConnection])
    val pid = pgConn.getBackendPID()
    // Open a separate connection to terminate the backend
    val privConn = openPrivilegedDB()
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
