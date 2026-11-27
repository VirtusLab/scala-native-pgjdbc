/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

import java.io.{PrintWriter, StringWriter}
import java.sql.*
import java.util.Properties
import java.util.logging.Logger
import javax.sql.{CommonDataSource, ConnectionPoolDataSource, DataSource, XADataSource}

/** The `java.sql` / `javax.sql` shims of the core module against the JDK 21 API (ISS-293).
  *
  * Code compiles against the JDK's classes and links against the shims on Scala Native, so a missing type, member,
  * parent or default method only shows at link time or at run time. Every expectation is the JDK 21 behaviour,
  * observed with jshell; the suite only uses the public JDK API, so it runs unchanged on the JVM.
  */
@annotation.nowarn("cat=deprecation")
class JdbcApiShimTest extends munit.FunSuite {

  // Writes the DriverManager log produced by `body`, without the stack frame lines.
  private def logOf(body: => Any): String = {
    val out = new StringWriter()
    DriverManager.setLogWriter(new PrintWriter(out))
    try body
    finally DriverManager.setLogWriter(null)
    out.toString.linesIterator.filterNot(l => l.startsWith("\tat") || l.startsWith("\t...")).mkString(" / ")
  }

  private def lateCauseAllowed(e: Throwable): Boolean =
    try {
      e.initCause(new RuntimeException("late"))
      e.getCause().getMessage() == "late"
    } catch {
      case _: IllegalStateException => false
    }

  test("interfaces have the JDK parents") {
    assert(classOf[Wrapper].isAssignableFrom(classOf[Connection]))
    assert(classOf[Wrapper].isAssignableFrom(classOf[Statement]))
    assert(classOf[Wrapper].isAssignableFrom(classOf[ResultSet]))
    assert(classOf[Wrapper].isAssignableFrom(classOf[DataSource]))
    assert(classOf[CommonDataSource].isAssignableFrom(classOf[DataSource]))
    assert(classOf[CommonDataSource].isAssignableFrom(classOf[XADataSource]))
    assert(classOf[CommonDataSource].isAssignableFrom(classOf[ConnectionPoolDataSource]))
    assert(classOf[Clob].isAssignableFrom(classOf[NClob]))
    assert(classOf[ResultSet].isAssignableFrom(classOf[javax.sql.RowSet]))
    assert(classOf[ResultSetMetaData].isAssignableFrom(classOf[javax.sql.RowSetMetaData]))
    assert(classOf[SQLType].isAssignableFrom(classOf[JDBCType]))
    assert(classOf[java.lang.Iterable[?]].isAssignableFrom(classOf[SQLException]))
  }

  test("driver classes are Wrappers through the JDK parents") {
    assert(classOf[Wrapper].isAssignableFrom(classOf[org.postgresql.jdbc.PgConnection]))
    assert(classOf[Wrapper].isAssignableFrom(classOf[org.postgresql.jdbc.PgStatement]))
    assert(classOf[Wrapper].isAssignableFrom(classOf[org.postgresql.jdbc.PgResultSet]))
    val ds: Any = new org.postgresql.ds.PGSimpleDataSource()
    assert(ds.isInstanceOf[Wrapper])
  }

  test("data source builders: the JDK defaults throw SQLFeatureNotSupportedException") {
    intercept[SQLFeatureNotSupportedException](new org.postgresql.ds.PGSimpleDataSource().createConnectionBuilder())
    intercept[SQLFeatureNotSupportedException](new org.postgresql.ds.PGSimpleDataSource().createShardingKeyBuilder())
    intercept[SQLFeatureNotSupportedException](new org.postgresql.xa.PGXADataSource().createXAConnectionBuilder())
    intercept[SQLFeatureNotSupportedException](
      new org.postgresql.ds.PGConnectionPoolDataSource().createPooledConnectionBuilder()
    )
  }

  test("exception hierarchy") {
    val nonTransient: Seq[SQLException] = Seq(
      new SQLDataException(),
      new SQLFeatureNotSupportedException(),
      new SQLIntegrityConstraintViolationException(),
      new SQLInvalidAuthorizationSpecException(),
      new SQLNonTransientConnectionException(),
      new SQLSyntaxErrorException()
    )
    nonTransient.foreach(e => assert(e.isInstanceOf[SQLNonTransientException], e.getClass.getName))
    val transient: Seq[SQLException] =
      Seq(new SQLTimeoutException(), new SQLTransactionRollbackException(), new SQLTransientConnectionException())
    transient.foreach(e => assert(e.isInstanceOf[SQLTransientException], e.getClass.getName))
    assert((new SQLRecoverableException(): Any).isInstanceOf[SQLException])
    assert((new DataTruncation(1, true, false, 2, 3): Any).isInstanceOf[SQLWarning])
  }

  test("SQLException constructors: message, SQLState, vendor code, cause") {
    val t = new RuntimeException("T")
    assertEquals(new SQLException(t).getMessage(), "java.lang.RuntimeException: T")
    assertEquals(new SQLException(null: Throwable).getMessage(), null)
    val e = new SQLException("r", "S", 5, t)
    assertEquals((e.getMessage(), e.getSQLState(), e.getErrorCode(), e.getCause()), ("r", "S", 5, t))
    val f = new SQLFeatureNotSupportedException("r", "S", t)
    assertEquals((f.getMessage(), f.getSQLState(), f.getErrorCode(), f.getCause()), ("r", "S", 0, t))
  }

  test("only the constructors with a cause parameter fix the cause (initCause still works after the others)") {
    // Scala Native: the "fixed" cases use a non-null cause. On the JDK a constructor's null cause is fixed too (a later
    // initCause throws IllegalStateException), but Scala Native's java.lang.Throwable treats a null cause as unset, for
    // every exception class, so that case cannot be told apart from a constructor without a cause.
    val t = new RuntimeException("T")
    assert(lateCauseAllowed(new SQLException("r", "S")))
    assert(lateCauseAllowed(new SQLException("r", "S", 1)))
    assert(lateCauseAllowed(new SQLException()))
    assert(!lateCauseAllowed(new SQLException(t)))
    assert(!lateCauseAllowed(new SQLException("r", t)))
    assert(!lateCauseAllowed(new SQLException("r", "S", 1, t)))
    assert(lateCauseAllowed(new SQLWarning("r")))
    assert(!lateCauseAllowed(new SQLWarning("r", t)))
    assert(lateCauseAllowed(new DataTruncation(1, true, true, 2, 3)))
    assert(!lateCauseAllowed(new DataTruncation(1, true, true, 2, 3, t)))
    assert(lateCauseAllowed(new BatchUpdateException()))
    assert(lateCauseAllowed(new BatchUpdateException("r", new scala.Array[Int](0))))
    assert(!lateCauseAllowed(new BatchUpdateException(t)))
    assert(lateCauseAllowed(new SQLClientInfoException()))
    assert(!lateCauseAllowed(new SQLClientInfoException("r", "S", null, t)))
    assert(lateCauseAllowed(new SQLFeatureNotSupportedException("r")))
    assert(!lateCauseAllowed(new SQLTimeoutException("r", "S", t)))
  }

  test("iterator walks each chained exception and its causes") {
    val a = new SQLException("a", new RuntimeException("a1", new RuntimeException("a2")))
    a.setNextException(new SQLException("b"))
    a.setNextException(new SQLWarning("c", new RuntimeException("c1")))
    val it = a.iterator()
    val seen = Iterator.continually(it).takeWhile(_.hasNext()).map(_.next().getMessage()).toList
    assertEquals(seen, List("a", "a1", "a2", "b", "c", "c1"))
    intercept[java.util.NoSuchElementException](it.next())
    val single = new SQLException().iterator()
    assert(single.hasNext())
  }

  test("warnings chain through the exception chain") {
    val w = new SQLWarning("w1")
    w.setNextWarning(new SQLWarning("w2"))
    assertEquals(w.getNextException().getMessage(), "w2")
    assertEquals(w.getNextWarning().getMessage(), "w2")
    val mixed = new SQLWarning("w")
    mixed.setNextException(new SQLException("e"))
    val err = intercept[Error](mixed.getNextWarning())
    assertEquals(err.getMessage(), "SQLWarning chain holds value that is not a SQLWarning")
  }

  test("DriverManager log trace per SQLException constructor") {
    val t = new RuntimeException("T")
    assertEquals(logOf(new SQLException()), "java.sql.SQLException")
    assertEquals(logOf(new SQLException("r")), "java.sql.SQLException: r")
    assertEquals(logOf(new SQLException("r", "S")), "java.sql.SQLException: r / SQLException: SQLState(S)")
    assertEquals(logOf(new SQLException("r", "S", 5)), "SQLState(S) vendor code(5) / java.sql.SQLException: r")
    assertEquals(
      logOf(new SQLException(t)),
      "java.sql.SQLException: java.lang.RuntimeException: T / Caused by: java.lang.RuntimeException: T"
    )
    assertEquals(logOf(new SQLException("r", t)), "java.sql.SQLException: r / Caused by: java.lang.RuntimeException: T")
    assertEquals(
      logOf(new SQLException("r", "S", t)),
      "java.sql.SQLException: r / Caused by: java.lang.RuntimeException: T / SQLState(S)"
    )
    assertEquals(
      logOf(new SQLException("r", "S", 5, t)),
      "SQLState(S) vendor code(5) / java.sql.SQLException: r / Caused by: java.lang.RuntimeException: T"
    )
    assertEquals(
      logOf(new SQLFeatureNotSupportedException("r", "S", 5)),
      "SQLState(S) vendor code(5) / java.sql.SQLFeatureNotSupportedException: r"
    )
    assertEquals(logOf(()), "")
  }

  test("DriverManager log trace per SQLWarning constructor") {
    val t = new RuntimeException("T")
    assertEquals(logOf(new SQLWarning()), "SQLWarning: ")
    assertEquals(logOf(new SQLWarning("r")), "SQLWarning: reason(r)")
    assertEquals(logOf(new SQLWarning("r", "S")), "SQLWarning: reason(r) SQLState(S)")
    assertEquals(logOf(new SQLWarning("r", "S", 5)), "SQLWarning: reason(r) SQLState(S) vendor code(5)")
    assertEquals(logOf(new SQLWarning(t)), "SQLWarning")
    assertEquals(logOf(new SQLWarning("r", t)), "SQLWarning : reason(r)")
    assertEquals(logOf(new SQLWarning("r", "S", t)), "SQLWarning: reason(r) SQLState(S)")
    assertEquals(logOf(new SQLWarning("r", "S", 5, t)), "SQLWarning: reason(r) SQLState(S) vendor code(5)")
    assertEquals(logOf(new DataTruncation(1, true, false, 2, 3)), "SQLWarning: reason(Data truncation) SQLState(22001)")
  }

  test("DriverManager log trace of BatchUpdateException and SQLClientInfoException") {
    val t = new RuntimeException("T")
    val u = new scala.Array[Int](0)
    assertEquals(logOf(new BatchUpdateException()), "SQLState(null) vendor code(0) / java.sql.BatchUpdateException")
    assertEquals(
      logOf(new BatchUpdateException("r", "S", 5, u, t)),
      "SQLState(S) vendor code(5) / java.sql.BatchUpdateException: r / Caused by: java.lang.RuntimeException: T"
    )
    val noProps: java.util.Map[String, ClientInfoStatus] = null
    assertEquals(logOf(new SQLClientInfoException(noProps, t)), "java.sql.SQLClientInfoException: java.lang.RuntimeException: T")
    assertEquals(logOf(new SQLClientInfoException("r", "S", noProps)), "java.sql.SQLClientInfoException: r / SQLException: SQLState(S)")
    assertEquals(
      logOf(new SQLClientInfoException("r", "S", 5, noProps, t)),
      "SQLState(S) vendor code(5) / java.sql.SQLClientInfoException: r"
    )
    assertEquals(new SQLClientInfoException("r", noProps, t).getCause(), t)
  }

  // pgjdbc's PSQLWarning and PSQLException override getMessage with state of their own, which is still unset while
  // the SQLException/SQLWarning constructor runs: the trace must not make virtual calls.
  private class LateMessageWarning(detail: String) extends SQLWarning("w", "01000") {
    private val text = detail.toUpperCase()
    override def getMessage(): String = text
  }

  private class LateMessageException(detail: String) extends SQLException("e", "XX000", 0) {
    private val text = detail.toUpperCase()
    override def getMessage(): String = text
  }

  test("subclasses overriding getMessage construct with and without a log writer") {
    assertEquals(new LateMessageWarning("w").getMessage(), "W")
    assertEquals(new LateMessageException("e").getMessage(), "E")
    assertEquals(logOf(new LateMessageWarning("w")), "SQLWarning: reason(w) SQLState(01000)")
    assert(logOf(new LateMessageException("e")).startsWith("SQLState(XX000) vendor code(0) / "))
  }

  test("DataTruncation") {
    val write = new DataTruncation(3, true, false, 10, 5)
    assertEquals(
      (write.getSQLState(), write.getMessage(), write.getErrorCode(), write.getIndex(), write.getParameter()),
      ("22001", "Data truncation", 0, 3, true)
    )
    assertEquals((write.getRead(), write.getDataSize(), write.getTransferSize()), (false, 10, 5))
    assertEquals(new DataTruncation(3, false, true, 10, 5).getSQLState(), "01004")
  }

  test("JDBCType: JDK order, vendor, valueOf(int)") {
    val names = JDBCType.values().map(_.name()).toList
    assertEquals(
      names,
      ("BIT TINYINT SMALLINT INTEGER BIGINT FLOAT REAL DOUBLE NUMERIC DECIMAL CHAR VARCHAR LONGVARCHAR DATE TIME " +
        "TIMESTAMP BINARY VARBINARY LONGVARBINARY NULL OTHER JAVA_OBJECT DISTINCT STRUCT ARRAY BLOB CLOB REF DATALINK " +
        "BOOLEAN ROWID NCHAR NVARCHAR LONGNVARCHAR NCLOB SQLXML REF_CURSOR TIME_WITH_TIMEZONE TIMESTAMP_WITH_TIMEZONE")
        .split(" ")
        .toList
    )
    assertEquals(JDBCType.valueOf(Types.INTEGER), JDBCType.INTEGER)
    assertEquals(JDBCType.INTEGER.ordinal(), 3)
    assertEquals(JDBCType.INTEGER.getVendor(), "java.sql")
    assertEquals(JDBCType.INTEGER.getName(), "INTEGER")
    assertEquals(JDBCType.INTEGER.getVendorTypeNumber(), Integer.valueOf(Types.INTEGER))
    val sqlType: SQLType = JDBCType.VARCHAR
    assertEquals(sqlType.getVendorTypeNumber(), Integer.valueOf(Types.VARCHAR))
    val iae = intercept[IllegalArgumentException](JDBCType.valueOf(12345))
    assertEquals(iae.getMessage(), "Type:12345 is not a valid Types.java value.")
  }

  test("Types, PseudoColumnUsage, RowSetEvent") {
    assertEquals(classOf[Types].getName(), "java.sql.Types")
    assertEquals(
      PseudoColumnUsage.values().map(_.name()).toList,
      List("SELECT_LIST_ONLY", "WHERE_CLAUSE_ONLY", "NO_USAGE_RESTRICTIONS", "USAGE_UNKNOWN")
    )
    assert(classOf[java.util.EventObject].isAssignableFrom(classOf[javax.sql.RowSetEvent]))
  }

  private class StubDriver extends Driver {
    def connect(url: String, info: Properties): Connection = null
    def acceptsURL(url: String): Boolean = false
    def getPropertyInfo(url: String, info: Properties): scala.Array[DriverPropertyInfo] = new scala.Array(0)
    def getMajorVersion(): Int = 1
    def getMinorVersion(): Int = 0
    def jdbcCompliant(): Boolean = false
    def getParentLogger(): Logger = Logger.getLogger("stub")
  }

  test("DriverManager runs the DriverAction on deregisterDriver, once") {
    val driver = new StubDriver
    var calls = 0
    DriverManager.registerDriver(driver, () => calls += 1)
    assert(java.util.Collections.list(DriverManager.getDrivers()).contains(driver))
    DriverManager.deregisterDriver(driver)
    assertEquals(calls, 1)
    assert(!java.util.Collections.list(DriverManager.getDrivers()).contains(driver))
    DriverManager.deregisterDriver(driver)
    assertEquals(calls, 1)
  }

  test("DriverManager log stream") {
    val bytes = new java.io.ByteArrayOutputStream()
    val stream = new java.io.PrintStream(bytes)
    DriverManager.setLogStream(stream)
    try {
      assertEquals(DriverManager.getLogStream(), stream)
      DriverManager.println("hello")
    } finally DriverManager.setLogStream(null)
    assertEquals(DriverManager.getLogStream(), null)
    assertEquals(DriverManager.getLogWriter(), null)
    assertEquals(bytes.toString().trim, "hello")
  }
}
