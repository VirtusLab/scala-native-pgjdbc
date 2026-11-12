package tests

import java.io.{ByteArrayOutputStream, PrintStream}
import java.nio.file.Files
import java.sql.*
import java.util.Properties

/** Ported from pgjdbc's DriverTest.java.
  *
  * Adaptations:
  *   - verifyUrl: replaced reflection-based parsing check with acceptsURL-only
  *     checks (internal URL parsing is driver-specific, not JDBC API)
  *   - connectService/connectPassword: use system properties instead of
  *     systemstubs library
  *   - registration: adapted to not depend on pgjdbc-specific static methods
  */
class DriverTests extends munit.FunSuite:

  /** Find the PostgreSQL driver from DriverManager */
  private def findPgDriver(): Driver =
    val drivers = DriverManager.getDrivers()
    while drivers.hasMoreElements do
      val d = drivers.nextElement()
      if d.acceptsURL("jdbc:postgresql://localhost/test") then return d
    fail("PostgreSQL driver not found in DriverManager")

  // --- urlIsNotForPostgreSQL ---
  test("connect returns null for non-PostgreSQL URL".ignore) {
    val pgDriver = findPgDriver()
    val result = pgDriver.connect("jdbc:otherdb:database", new Properties())
    assertEquals(result, null)
  }

  // --- urlIsNull ---
  test("connect with null URL throws SQLException".ignore) {
    val pgDriver = findPgDriver()
    intercept[SQLException] {
      pgDriver.connect(null, new Properties())
    }
  }

  // --- acceptsURL ---
  test("acceptsURL accepts valid PostgreSQL URLs".ignore) {
    val drv = findPgDriver()

    // simple form
    assert(drv.acceptsURL("jdbc:postgresql:test"))
    // host/db
    assert(drv.acceptsURL("jdbc:postgresql://localhost/test"))
    // multi-host
    assert(drv.acceptsURL("jdbc:postgresql://localhost,locahost2/test"))
    assert(
      drv.acceptsURL("jdbc:postgresql://localhost:5433,locahost2:5434/test")
    )
    // IPv6
    assert(drv.acceptsURL("jdbc:postgresql://[::1]:5433,:5434,[::1]/test"))
    // port in query param
    assert(drv.acceptsURL("jdbc:postgresql://localhost/test?port=8888"))
    // host:port/db
    assert(drv.acceptsURL("jdbc:postgresql://localhost:5432/test"))
    // dbname override in query
    assert(drv.acceptsURL("jdbc:postgresql://localhost:5432/test?dbname=test2"))
    // IP address
    assert(drv.acceptsURL("jdbc:postgresql://127.0.0.1/anydbname"))
    assert(drv.acceptsURL("jdbc:postgresql://127.0.0.1:5433/hidden"))
    // IPv6 with port
    assert(drv.acceptsURL("jdbc:postgresql://[::1]:5740/db"))
    // percent-encoded db name
    assert(
      drv.acceptsURL(
        "jdbc:postgresql://[::1]:5740/my%20data%23base%251?loggerFile=C%3A%5Cdir%5Cfile.log"
      )
    )
    // failover URLs
    assert(drv.acceptsURL("jdbc:postgresql://localhost,127.0.0.1:5432/test"))
    assert(
      drv.acceptsURL("jdbc:postgresql://localhost:5433,127.0.0.1:5432/test")
    )
    assert(drv.acceptsURL("jdbc:postgresql://[::1],[::1]:5432/db"))
    assert(drv.acceptsURL("jdbc:postgresql://[::1]:5740,127.0.0.1:5432/db"))
  }

  test("acceptsURL rejects invalid URLs".ignore) {
    val drv = findPgDriver()

    assert(!drv.acceptsURL("jdbc:postgres:test"))
    assert(!drv.acceptsURL("jdbc:postgresql:/test"))
    assert(!drv.acceptsURL("jdbc:postgresql:////"))
    assert(!drv.acceptsURL("jdbc:postgresql://[::1]:5740/my data#base%1"))
    assert(
      !drv.acceptsURL(
        "jdbc:postgresql://localhost/dbname?loggerFile=C%3A%5Cdir%5Cfile.%log"
      )
    )
    assert(!drv.acceptsURL("postgresql:test"))
    assert(!drv.acceptsURL("db"))
    assert(!drv.acceptsURL("jdbc:postgresql://localhost:5432a/test"))
    assert(!drv.acceptsURL("jdbc:postgresql://localhost:500000/test"))
    assert(!drv.acceptsURL("jdbc:postgresql://localhost:0/test"))
    assert(!drv.acceptsURL("jdbc:postgresql://localhost:-2/test"))
  }

  // --- connect ---
  test("connect with URL, username and password".ignore) {
    val con = DriverManager.getConnection(
      TestUtil.getURL(),
      TestUtil.getUser(),
      TestUtil.getPassword()
    )
    try
      assertNotEquals(
        con,
        null,
        "DriverManager.getConnection(url, user, password) should succeed"
      )
    finally con.close()
  }

  test("connect with credentials in URL".ignore) {
    val url = TestUtil.getURL()
    val user = java.net.URLEncoder.encode(TestUtil.getUser(), "UTF-8")
    val password = java.net.URLEncoder.encode(TestUtil.getPassword(), "UTF-8")
    val separator = if url.contains("?") then "&" else "?"
    val fullUrl = s"$url${separator}user=$user&password=$password"
    val con = DriverManager.getConnection(fullUrl)
    try
      assertNotEquals(
        con,
        null,
        "DriverManager.getConnection(url with user&password) should succeed"
      )
    finally con.close()
  }

  // --- connectService ---
  test("connect via pg_service.conf with correct service".ignore) {
    val tempDir = Files.createTempDirectory("munit")
    val tempFile = Files.createTempFile(tempDir, "pg_service", ".conf")
    val savedProp = System.getProperty("org.postgresql.pgservicefile")
    try {
      val serviceName = "testService1"
      val content =
        s"""[$serviceName]
           |host=${TestUtil.getServer()}
           |port=${TestUtil.getPort()}
           |dbname=${TestUtil.getDatabase()}
           |user=${TestUtil.getUser()}
           |password=${TestUtil.getPassword()}
           |""".stripMargin
      Files.writeString(tempFile, content)
      System.setProperty("org.postgresql.pgservicefile", tempFile.toString)

      val con =
        DriverManager.getConnection(s"jdbc:postgresql://?service=$serviceName")
      try assertNotEquals(con, null)
      finally con.close()
    } finally {
      if savedProp != null then
        System.setProperty("org.postgresql.pgservicefile", savedProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test("connect via pg_service.conf - URL properties override service".ignore) {
    val tempDir = Files.createTempDirectory("munit")
    val tempFile = Files.createTempFile(tempDir, "pg_service", ".conf")
    val savedProp = System.getProperty("org.postgresql.pgservicefile")
    try {
      val serviceName = "testService1"
      // Service has correct host/user/password but wrong port
      val content =
        s"""[$serviceName]
           |host=${TestUtil.getServer()}
           |port=65536
           |dbname=${TestUtil.getDatabase()}
           |user=${TestUtil.getUser()}
           |password=${TestUtil.getPassword()}
           |""".stripMargin
      Files.writeString(tempFile, content)
      System.setProperty("org.postgresql.pgservicefile", tempFile.toString)

      // Properties override: correct port via Properties object
      val info = new Properties()
      info.setProperty("PGPORT", TestUtil.getPort())
      val con = DriverManager.getConnection(
        s"jdbc:postgresql://?service=$serviceName",
        info
      )
      try assertNotEquals(con, null)
      finally con.close()
    } finally {
      if savedProp != null then
        System.setProperty("org.postgresql.pgservicefile", savedProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test(
    "connect via pg_service.conf - URL port overrides service and properties".ignore
  ) {
    val tempDir = Files.createTempDirectory("munit")
    val tempFile = Files.createTempFile(tempDir, "pg_service", ".conf")
    val savedProp = System.getProperty("org.postgresql.pgservicefile")
    try {
      val serviceName = "testService1"
      // Service has wrong port
      val content =
        s"""[$serviceName]
           |host=${TestUtil.getServer()}
           |port=65536
           |dbname=${TestUtil.getDatabase()}
           |user=${TestUtil.getUser()}
           |password=${TestUtil.getPassword()}
           |""".stripMargin
      Files.writeString(tempFile, content)
      System.setProperty("org.postgresql.pgservicefile", tempFile.toString)

      // Properties also have wrong port, but URL port is correct
      val info = new Properties()
      info.setProperty("PGPORT", "65536")
      val con = DriverManager.getConnection(
        s"jdbc:postgresql://:${TestUtil.getPort()}/?service=$serviceName",
        info
      )
      try assertNotEquals(con, null)
      finally con.close()
    } finally {
      if savedProp != null then
        System.setProperty("org.postgresql.pgservicefile", savedProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test(
    "connect via pg_service.conf - URL query param overrides everything".ignore
  ) {
    val tempDir = Files.createTempDirectory("munit")
    val tempFile = Files.createTempFile(tempDir, "pg_service", ".conf")
    val savedProp = System.getProperty("org.postgresql.pgservicefile")
    try {
      val serviceName = "testService1"
      // Service has wrong port
      val content =
        s"""[$serviceName]
           |host=${TestUtil.getServer()}
           |port=65536
           |dbname=${TestUtil.getDatabase()}
           |user=${TestUtil.getUser()}
           |password=${TestUtil.getPassword()}
           |""".stripMargin
      Files.writeString(tempFile, content)
      System.setProperty("org.postgresql.pgservicefile", tempFile.toString)

      // URL port is wrong, Properties port is wrong, but URL query param port is correct
      val info = new Properties()
      info.setProperty("PGPORT", "65536")
      val con = DriverManager.getConnection(
        s"jdbc:postgresql://:65536/?service=$serviceName&port=${TestUtil.getPort()}",
        info
      )
      try assertNotEquals(con, null)
      finally con.close()
    } finally {
      if savedProp != null then
        System.setProperty("org.postgresql.pgservicefile", savedProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test("connect via pg_service.conf - wrong port in service fails".ignore) {
    val tempDir = Files.createTempDirectory("munit")
    val tempFile = Files.createTempFile(tempDir, "pg_service", ".conf")
    val savedProp = System.getProperty("org.postgresql.pgservicefile")
    try {
      val serviceName = "testService1"
      val content =
        s"""[$serviceName]
           |host=${TestUtil.getServer()}
           |port=65536
           |dbname=${TestUtil.getDatabase()}
           |user=${TestUtil.getUser()}
           |password=${TestUtil.getPassword()}
           |""".stripMargin
      Files.writeString(tempFile, content)
      System.setProperty("org.postgresql.pgservicefile", tempFile.toString)

      intercept[SQLException] {
        DriverManager.getConnection(s"jdbc:postgresql://?service=$serviceName")
      }
    } finally {
      if savedProp != null then
        System.setProperty("org.postgresql.pgservicefile", savedProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test(
    "connect via pg_service.conf - Properties wrong port overrides service correct port fails".ignore
  ) {
    val tempDir = Files.createTempDirectory("munit")
    val tempFile = Files.createTempFile(tempDir, "pg_service", ".conf")
    val savedProp = System.getProperty("org.postgresql.pgservicefile")
    try {
      val serviceName = "testService1"
      // Service has correct port
      val content =
        s"""[$serviceName]
           |host=${TestUtil.getServer()}
           |port=${TestUtil.getPort()}
           |dbname=${TestUtil.getDatabase()}
           |user=${TestUtil.getUser()}
           |password=${TestUtil.getPassword()}
           |""".stripMargin
      Files.writeString(tempFile, content)
      System.setProperty("org.postgresql.pgservicefile", tempFile.toString)

      // Properties override with wrong port
      val info = new Properties()
      info.setProperty("PGPORT", "65536")
      intercept[SQLException] {
        DriverManager.getConnection(
          s"jdbc:postgresql://?service=$serviceName",
          info
        )
      }
    } finally {
      if savedProp != null then
        System.setProperty("org.postgresql.pgservicefile", savedProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test(
    "connect via pg_service.conf - URL wrong port overrides Properties and service correct port fails".ignore
  ) {
    val tempDir = Files.createTempDirectory("munit")
    val tempFile = Files.createTempFile(tempDir, "pg_service", ".conf")
    val savedProp = System.getProperty("org.postgresql.pgservicefile")
    try {
      val serviceName = "testService1"
      // Service has correct port
      val content =
        s"""[$serviceName]
           |host=${TestUtil.getServer()}
           |port=${TestUtil.getPort()}
           |dbname=${TestUtil.getDatabase()}
           |user=${TestUtil.getUser()}
           |password=${TestUtil.getPassword()}
           |""".stripMargin
      Files.writeString(tempFile, content)
      System.setProperty("org.postgresql.pgservicefile", tempFile.toString)

      // Properties have correct port, but URL port is wrong
      val info = new Properties()
      info.setProperty("PGPORT", TestUtil.getPort())
      intercept[SQLException] {
        DriverManager.getConnection(
          s"jdbc:postgresql://:65536/?service=$serviceName",
          info
        )
      }
    } finally {
      if savedProp != null then
        System.setProperty("org.postgresql.pgservicefile", savedProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test(
    "connect via pg_service.conf - URL query param wrong port overrides everything fails".ignore
  ) {
    val tempDir = Files.createTempDirectory("munit")
    val tempFile = Files.createTempFile(tempDir, "pg_service", ".conf")
    val savedProp = System.getProperty("org.postgresql.pgservicefile")
    try {
      val serviceName = "testService1"
      // Service has correct port
      val content =
        s"""[$serviceName]
           |host=${TestUtil.getServer()}
           |port=${TestUtil.getPort()}
           |dbname=${TestUtil.getDatabase()}
           |user=${TestUtil.getUser()}
           |password=${TestUtil.getPassword()}
           |""".stripMargin
      Files.writeString(tempFile, content)
      System.setProperty("org.postgresql.pgservicefile", tempFile.toString)

      // Properties have correct port, URL port is correct, but URL query param port is wrong
      val info = new Properties()
      info.setProperty("PGPORT", TestUtil.getPort())
      intercept[SQLException] {
        DriverManager.getConnection(
          s"jdbc:postgresql://:${TestUtil.getPort()}/?service=$serviceName&port=65536",
          info
        )
      }
    } finally {
      if savedProp != null then
        System.setProperty("org.postgresql.pgservicefile", savedProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempFile)
      Files.deleteIfExists(tempDir)
    }
  }

  // --- connectPassword: password precedence ---
  test("password from .pgpass file".ignore) {
    val tempDir = Files.createTempDirectory("munit")
    val tempPgPassFile = Files.createTempFile(tempDir, "pgpass", ".conf")
    val savedPassProp = System.getProperty("org.postgresql.pgpassfile")
    val savedServiceProp = System.getProperty("org.postgresql.pgservicefile")
    try {
      // Write .pgpass entry: host:port:database:user:password
      Files.writeString(
        tempPgPassFile,
        s"${TestUtil.getServer()}:${TestUtil.getPort()}:${TestUtil.getDatabase()}:${TestUtil.getUser()}:${TestUtil.getPassword()}\n"
      )
      System.setProperty("org.postgresql.pgpassfile", tempPgPassFile.toString)
      // Ensure no service file interferes
      System.setProperty("org.postgresql.pgservicefile", "")

      // Connect without explicit password — should use .pgpass
      val url =
        s"jdbc:postgresql://${TestUtil.getServer()}:${TestUtil.getPort()}/${TestUtil.getDatabase()}?user=${TestUtil.getUser()}"
      val con = DriverManager.getConnection(url)
      try assertNotEquals(con, null)
      finally con.close()
    } finally {
      if savedPassProp != null then
        System.setProperty("org.postgresql.pgpassfile", savedPassProp)
      else System.clearProperty("org.postgresql.pgpassfile")
      if savedServiceProp != null then
        System.setProperty("org.postgresql.pgservicefile", savedServiceProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempPgPassFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test("password from service overrides .pgpass".ignore) {
    val tempDir = Files.createTempDirectory("munit")
    val tempServiceFile = Files.createTempFile(tempDir, "pg_service", ".conf")
    val tempPgPassFile = Files.createTempFile(tempDir, "pgpass", ".conf")
    val savedPassProp = System.getProperty("org.postgresql.pgpassfile")
    val savedServiceProp = System.getProperty("org.postgresql.pgservicefile")
    try {
      val serviceName = "testService1"
      // Service has correct password
      Files.writeString(
        tempServiceFile,
        s"""[$serviceName]
           |host=${TestUtil.getServer()}
           |port=${TestUtil.getPort()}
           |dbname=${TestUtil.getDatabase()}
           |user=${TestUtil.getUser()}
           |password=${TestUtil.getPassword()}
           |""".stripMargin
      )
      // .pgpass has wrong password
      Files.writeString(
        tempPgPassFile,
        s"${TestUtil.getServer()}:${TestUtil.getPort()}:${TestUtil.getDatabase()}:${TestUtil.getUser()}:wrong_password\n"
      )
      System.setProperty(
        "org.postgresql.pgservicefile",
        tempServiceFile.toString
      )
      System.setProperty("org.postgresql.pgpassfile", tempPgPassFile.toString)

      val con =
        DriverManager.getConnection(s"jdbc:postgresql://?service=$serviceName")
      try assertNotEquals(con, null)
      finally con.close()
    } finally {
      if savedPassProp != null then
        System.setProperty("org.postgresql.pgpassfile", savedPassProp)
      else System.clearProperty("org.postgresql.pgpassfile")
      if savedServiceProp != null then
        System.setProperty("org.postgresql.pgservicefile", savedServiceProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempPgPassFile)
      Files.deleteIfExists(tempServiceFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test("password from Properties overrides service and .pgpass".ignore) {
    val tempDir = Files.createTempDirectory("munit")
    val tempServiceFile = Files.createTempFile(tempDir, "pg_service", ".conf")
    val tempPgPassFile = Files.createTempFile(tempDir, "pgpass", ".conf")
    val savedPassProp = System.getProperty("org.postgresql.pgpassfile")
    val savedServiceProp = System.getProperty("org.postgresql.pgservicefile")
    try {
      val serviceName = "testService1"
      // Service has wrong password
      Files.writeString(
        tempServiceFile,
        s"""[$serviceName]
           |host=${TestUtil.getServer()}
           |port=${TestUtil.getPort()}
           |dbname=${TestUtil.getDatabase()}
           |user=${TestUtil.getUser()}
           |password=wrong_password
           |""".stripMargin
      )
      // .pgpass also has wrong password
      Files.writeString(
        tempPgPassFile,
        s"${TestUtil.getServer()}:${TestUtil.getPort()}:${TestUtil.getDatabase()}:${TestUtil.getUser()}:wrong_password\n"
      )
      System.setProperty(
        "org.postgresql.pgservicefile",
        tempServiceFile.toString
      )
      System.setProperty("org.postgresql.pgpassfile", tempPgPassFile.toString)

      // Correct password via Properties
      val info = new Properties()
      info.setProperty("password", TestUtil.getPassword())
      val con = DriverManager.getConnection(
        s"jdbc:postgresql://?service=$serviceName",
        info
      )
      try assertNotEquals(con, null)
      finally con.close()
    } finally {
      if savedPassProp != null then
        System.setProperty("org.postgresql.pgpassfile", savedPassProp)
      else System.clearProperty("org.postgresql.pgpassfile")
      if savedServiceProp != null then
        System.setProperty("org.postgresql.pgservicefile", savedServiceProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempPgPassFile)
      Files.deleteIfExists(tempServiceFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test("password from URL overrides Properties, service, and .pgpass".ignore) {
    val tempDir = Files.createTempDirectory("munit")
    val tempServiceFile = Files.createTempFile(tempDir, "pg_service", ".conf")
    val tempPgPassFile = Files.createTempFile(tempDir, "pgpass", ".conf")
    val savedPassProp = System.getProperty("org.postgresql.pgpassfile")
    val savedServiceProp = System.getProperty("org.postgresql.pgservicefile")
    try {
      val serviceName = "testService1"
      // Service has wrong password
      Files.writeString(
        tempServiceFile,
        s"""[$serviceName]
           |host=${TestUtil.getServer()}
           |port=${TestUtil.getPort()}
           |dbname=${TestUtil.getDatabase()}
           |user=${TestUtil.getUser()}
           |password=wrong_password
           |""".stripMargin
      )
      // .pgpass also has wrong password
      Files.writeString(
        tempPgPassFile,
        s"${TestUtil.getServer()}:${TestUtil.getPort()}:${TestUtil.getDatabase()}:${TestUtil.getUser()}:wrong_password\n"
      )
      System.setProperty(
        "org.postgresql.pgservicefile",
        tempServiceFile.toString
      )
      System.setProperty("org.postgresql.pgpassfile", tempPgPassFile.toString)

      // Properties also have wrong password
      val info = new Properties()
      info.setProperty("password", "wrong_password")
      // Correct password in URL query param
      val con = DriverManager.getConnection(
        s"jdbc:postgresql://?service=$serviceName&password=${TestUtil.getPassword()}",
        info
      )
      try assertNotEquals(con, null)
      finally con.close()
    } finally {
      if savedPassProp != null then
        System.setProperty("org.postgresql.pgpassfile", savedPassProp)
      else System.clearProperty("org.postgresql.pgpassfile")
      if savedServiceProp != null then
        System.setProperty("org.postgresql.pgservicefile", savedServiceProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempPgPassFile)
      Files.deleteIfExists(tempServiceFile)
      Files.deleteIfExists(tempDir)
    }
  }

  // --- connectFailover ---
  test("connect with failover to second host".ignore) {
    val url =
      s"jdbc:postgresql://invalidhost.not.here,${TestUtil.getServer()}:${TestUtil.getPort()}/${TestUtil.getDatabase()}?connectTimeout=5"
    val con = DriverManager.getConnection(
      url,
      TestUtil.getUser(),
      TestUtil.getPassword()
    )
    try assertNotEquals(con, null)
    finally con.close()
  }

  // --- readOnly ---
  test("readOnly=true connection property".ignore) {
    val url = TestUtil.getURL()
    val separator = if url.contains("?") then "&" else "?"
    val con = DriverManager.getConnection(
      s"$url${separator}readOnly=true",
      TestUtil.getUser(),
      TestUtil.getPassword()
    )
    try {
      assertNotEquals(con, null)
      assert(con.isReadOnly(), "Connection should be read-only")
    } finally con.close()
  }

  test("readOnly=false connection property".ignore) {
    val url = TestUtil.getURL()
    val separator = if url.contains("?") then "&" else "?"
    val con = DriverManager.getConnection(
      s"$url${separator}readOnly=false",
      TestUtil.getUser(),
      TestUtil.getPassword()
    )
    try {
      assertNotEquals(con, null)
      assert(!con.isReadOnly(), "Connection should not be read-only")
    } finally con.close()
  }

  test("default connection is not read-only".ignore) {
    val con = DriverManager.getConnection(
      TestUtil.getURL(),
      TestUtil.getUser(),
      TestUtil.getPassword()
    )
    try {
      assertNotEquals(con, null)
      assert(!con.isReadOnly(), "Default connection should not be read-only")
    } finally con.close()
  }

  // --- registration ---
  test("PostgreSQL driver is registered with DriverManager".ignore) {
    val drivers = DriverManager.getDrivers()
    var found = false
    while drivers.hasMoreElements do
      val d = drivers.nextElement()
      if d.acceptsURL("jdbc:postgresql://localhost/test") then found = true
    assert(found, "PostgreSQL driver should be registered in DriverManager")
  }

  test("PostgreSQL driver can be deregistered and re-registered".ignore) {
    val pgDriver = findPgDriver()

    // Deregister
    DriverManager.deregisterDriver(pgDriver)
    var drivers = DriverManager.getDrivers()
    var found = false
    while drivers.hasMoreElements do
      val d = drivers.nextElement()
      if d.acceptsURL("jdbc:postgresql://localhost/test") then found = true
    assert(!found, "Driver should not be found after deregistration")

    // Re-register
    DriverManager.registerDriver(pgDriver)
    drivers = DriverManager.getDrivers()
    found = false
    while drivers.hasMoreElements do
      val d = drivers.nextElement()
      if d.acceptsURL("jdbc:postgresql://localhost/test") then found = true
    assert(found, "Driver should be found after re-registration")
  }

  // --- systemErrIsNotClosedWhenCreatedMultipleConnections ---
  test("System.err is not closed when creating multiple connections".ignore) {
    val err = System.err
    val buffer = new PrintStream(new ByteArrayOutputStream())
    System.setErr(buffer)
    try {
      var con = DriverManager.getConnection(
        TestUtil.getURL(),
        TestUtil.getUser(),
        TestUtil.getPassword()
      )
      try assertNotEquals(con, null)
      finally con.close()

      con = DriverManager.getConnection(
        TestUtil.getURL(),
        TestUtil.getUser(),
        TestUtil.getPassword()
      )
      try {
        assertNotEquals(con, null)
        System.err.println()
        assert(!System.err.checkError(), "System.err should not be closed")
      } finally con.close()
    } finally System.setErr(err)
  }
