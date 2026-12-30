/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.{ByteArrayOutputStream, PrintStream}
import java.nio.file.Files
import java.sql.*
import java.util.Properties

import org.postgresql.{PGEnvironment, PGProperty}

/**
 * Ported from pgjdbc's DriverTest.java.
 *
 * Adaptations:
 *   - verifyUrl: calls the public Driver.parseURL directly (pgjdbc calls it by reflection)
 *   - connectService/connectPassword: use system properties instead of systemstubs library
 *   - registration: adapted to not depend on pgjdbc-specific static methods
 */
class DriverTests extends munit.FunSuite:

  /** Find the PostgreSQL driver from DriverManager */
  private def findPgDriver(): Driver =
    val drivers = DriverManager.getDrivers()
    while drivers.hasMoreElements do
      val d = drivers.nextElement()
      if d.acceptsURL("jdbc:postgresql://localhost/test") then
        return d
    fail("PostgreSQL driver not found in DriverManager")

  // --- urlIsNotForPostgreSQL ---
  test("connect returns null for non-PostgreSQL URL") {
    val pgDriver = findPgDriver()
    val result = pgDriver.connect("jdbc:otherdb:database", new Properties())
    assertEquals(result, null)
  }

  // --- urlIsNull ---
  test("connect with null URL throws SQLException") {
    val pgDriver = findPgDriver()
    intercept[SQLException] {
      pgDriver.connect(null, new Properties())
    }
  }

  // --- acceptsURL ---
  test("acceptsURL") {
    val drv = new org.postgresql.Driver()

    // These are always correct
    verifyUrl(drv, "jdbc:postgresql:test", "localhost", "5432", "test")
    verifyUrl(drv, "jdbc:postgresql://localhost/test", "localhost", "5432", "test")
    verifyUrl(drv, "jdbc:postgresql://localhost,locahost2/test", "localhost,locahost2", "5432,5432", "test")
    verifyUrl(drv, "jdbc:postgresql://localhost:5433,locahost2:5434/test", "localhost,locahost2", "5433,5434", "test")
    verifyUrl(drv, "jdbc:postgresql://[::1]:5433,:5434,[::1]/test", "[::1],localhost,[::1]", "5433,5434,5432", "test")
    verifyUrl(drv, "jdbc:postgresql://localhost/test?port=8888", "localhost", "8888", "test")
    verifyUrl(drv, "jdbc:postgresql://localhost:5432/test", "localhost", "5432", "test")
    verifyUrl(drv, "jdbc:postgresql://localhost:5432/test?dbname=test2", "localhost", "5432", "test2")
    verifyUrl(drv, "jdbc:postgresql://127.0.0.1/anydbname", "127.0.0.1", "5432", "anydbname")
    verifyUrl(drv, "jdbc:postgresql://127.0.0.1:5433/hidden", "127.0.0.1", "5433", "hidden")
    verifyUrl(drv, "jdbc:postgresql://127.0.0.1:5433/hidden?port=7777", "127.0.0.1", "7777", "hidden")
    verifyUrl(drv, "jdbc:postgresql://[::1]:5740/db", "[::1]", "5740", "db")
    verifyUrl(drv, "jdbc:postgresql://[::1]:5740/my%20data%23base%251?loggerFile=C%3A%5Cdir%5Cfile.log", "[::1]", "5740", "my data#base%1")

    // tests for service syntax
    val urlFileProps = SystemStubs.pgjdbcTestResourcePath("/pg_service/pgservicefileProps.conf")
    assert(urlFileProps != null)
    SystemStubs.withEnvironmentAndProperties(
      Seq(),
      Seq(PGEnvironment.ORG_POSTGRESQL_PGSERVICEFILE.getName(), urlFileProps.asInstanceOf[String])
    ) { _ =>
      // correct cases
      verifyUrl(drv, "jdbc:postgresql://?service=driverTestService1", "test-host1", "5444", "testdb1")
      verifyUrl(drv, "jdbc:postgresql://?service=driverTestService1&host=other-host", "other-host", "5444", "testdb1")
      verifyUrl(drv, "jdbc:postgresql:///?service=driverTestService1", "test-host1", "5444", "testdb1")
      verifyUrl(drv, "jdbc:postgresql:///?service=driverTestService1&port=3333&dbname=other-db", "test-host1", "3333", "other-db")
      verifyUrl(drv, "jdbc:postgresql://localhost:5432/test?service=driverTestService1", "localhost", "5432", "test")
      verifyUrl(drv, "jdbc:postgresql://localhost:5432/test?port=7777&dbname=other-db&service=driverTestService1", "localhost", "7777", "other-db")
      verifyUrl(drv, "jdbc:postgresql://[::1]:5740/?service=driverTestService1", "[::1]", "5740", "testdb1")
      verifyUrl(drv, "jdbc:postgresql://:5740/?service=driverTestService1", "localhost", "5740", "testdb1")
      verifyUrl(drv, "jdbc:postgresql://[::1]/?service=driverTestService1", "[::1]", "5432", "testdb1")
      verifyUrl(drv, "jdbc:postgresql://localhost/?service=driverTestService2", "localhost", "5432", "testdb1")
      // fail cases
      assert(!drv.acceptsURL("jdbc:postgresql://?service=driverTestService2"))
    }

    // Badly formatted url's
    assert(!drv.acceptsURL("jdbc:postgres:test"))
    assert(!drv.acceptsURL("jdbc:postgresql:/test"))
    assert(!drv.acceptsURL("jdbc:postgresql:////"))
    assert(!drv.acceptsURL("jdbc:postgresql:///?service=my data#base%1"))
    assert(!drv.acceptsURL("jdbc:postgresql://[::1]:5740/my data#base%1"))
    assert(!drv.acceptsURL("jdbc:postgresql://localhost/dbname?loggerFile=C%3A%5Cdir%5Cfile.%log"))
    assert(!drv.acceptsURL("postgresql:test"))
    assert(!drv.acceptsURL("db"))
    assert(!drv.acceptsURL("jdbc:postgresql://localhost:5432a/test"))
    assert(!drv.acceptsURL("jdbc:postgresql://localhost:500000/test"))
    assert(!drv.acceptsURL("jdbc:postgresql://localhost:0/test"))
    assert(!drv.acceptsURL("jdbc:postgresql://localhost:-2/test"))

    // failover urls
    verifyUrl(drv, "jdbc:postgresql://localhost,127.0.0.1:5432/test", "localhost,127.0.0.1",
        "5432,5432", "test")
    verifyUrl(drv, "jdbc:postgresql://localhost:5433,127.0.0.1:5432/test", "localhost,127.0.0.1",
        "5433,5432", "test")
    verifyUrl(drv, "jdbc:postgresql://[::1],[::1]:5432/db", "[::1],[::1]", "5432,5432", "db")
    verifyUrl(drv, "jdbc:postgresql://[::1]:5740,127.0.0.1:5432/db", "[::1],127.0.0.1", "5740,5432",
        "db")
  }

  private def verifyUrl(drv: org.postgresql.Driver, url: String, hosts: String, ports: String, dbName: String): Unit =
    assert(drv.acceptsURL(url), url)
    val p = org.postgresql.Driver.parseURL(url, null)
    assertEquals(p.getProperty(PGProperty.PG_DBNAME.getName()), dbName, url)
    assertEquals(p.getProperty(PGProperty.PG_HOST.getName()), hosts, url)
    assertEquals(p.getProperty(PGProperty.PG_PORT.getName()), ports, url)

  // --- connect ---
  test("connect with URL, username and password") {
    val con = DriverManager.getConnection(TestUtil.getURL(), TestUtil.getUser(), TestUtil.getPassword())
    try assertNotEquals(con, null, "DriverManager.getConnection(url, user, password) should succeed")
    finally con.close()
  }

  test("connect with credentials in URL") {
    val url = TestUtil.getURL()
    val user = java.net.URLEncoder.encode(TestUtil.getUser(), "UTF-8")
    val password = java.net.URLEncoder.encode(TestUtil.getPassword(), "UTF-8")
    val separator = if url.contains("?") then "&" else "?"
    val fullUrl = s"$url${separator}user=$user&password=$password"
    val con = DriverManager.getConnection(fullUrl)
    try assertNotEquals(con, null, "DriverManager.getConnection(url with user&password) should succeed")
    finally con.close()
  }

  // Not in pgjdbc's DriverTest: src/test/resources/org/postgresql/driverconfig.properties sets ApplicationName
  test("driverconfig.properties provides the default properties") {
    val con = TestUtil.openDB()
    try assertEquals(con.getClientInfo("ApplicationName"), "driverconfig.properties")
    finally con.close()

    val info = new Properties()
    PGProperty.APPLICATION_NAME.set(info, "from the connection")
    val con2 = TestUtil.openDB(info)
    try assertEquals(con2.getClientInfo("ApplicationName"), "from the connection")
    finally con2.close()
  }

  // --- connectService ---
  test("connect via pg_service.conf with correct service") {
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

      val con = DriverManager.getConnection(s"jdbc:postgresql://?service=$serviceName")
      try assertNotEquals(con, null)
      finally con.close()
    } finally {
      if savedProp != null then System.setProperty("org.postgresql.pgservicefile", savedProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test("connect via pg_service.conf - URL properties override service") {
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
      val con = DriverManager.getConnection(s"jdbc:postgresql://?service=$serviceName", info)
      try assertNotEquals(con, null)
      finally con.close()
    } finally {
      if savedProp != null then System.setProperty("org.postgresql.pgservicefile", savedProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test("connect via pg_service.conf - URL port overrides service and properties") {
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
      if savedProp != null then System.setProperty("org.postgresql.pgservicefile", savedProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test("connect via pg_service.conf - URL query param overrides everything") {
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
      if savedProp != null then System.setProperty("org.postgresql.pgservicefile", savedProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test("connect via pg_service.conf - wrong port in service fails") {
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
      if savedProp != null then System.setProperty("org.postgresql.pgservicefile", savedProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test("connect via pg_service.conf - Properties wrong port overrides service correct port fails") {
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
        DriverManager.getConnection(s"jdbc:postgresql://?service=$serviceName", info)
      }
    } finally {
      if savedProp != null then System.setProperty("org.postgresql.pgservicefile", savedProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test("connect via pg_service.conf - URL wrong port overrides Properties and service correct port fails") {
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
        DriverManager.getConnection(s"jdbc:postgresql://:65536/?service=$serviceName", info)
      }
    } finally {
      if savedProp != null then System.setProperty("org.postgresql.pgservicefile", savedProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test("connect via pg_service.conf - URL query param wrong port overrides everything fails") {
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
      if savedProp != null then System.setProperty("org.postgresql.pgservicefile", savedProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempFile)
      Files.deleteIfExists(tempDir)
    }
  }

  // --- connectPassword: password precedence ---
  test("password from .pgpass file") {
    val tempDir = Files.createTempDirectory("munit")
    val tempPgPassFile = Files.createTempFile(tempDir, "pgpass", ".conf")
    val savedPassProp = System.getProperty("org.postgresql.pgpassfile")
    val savedServiceProp = System.getProperty("org.postgresql.pgservicefile")
    try {
      // Write .pgpass entry: host:port:database:user:password
      Files.writeString(tempPgPassFile,
        s"${TestUtil.getServer()}:${TestUtil.getPort()}:${TestUtil.getDatabase()}:${TestUtil.getUser()}:${TestUtil.getPassword()}\n"
      )
      System.setProperty("org.postgresql.pgpassfile", tempPgPassFile.toString)
      // Ensure no service file interferes
      System.setProperty("org.postgresql.pgservicefile", "")

      // Connect without explicit password — should use .pgpass
      val url = s"jdbc:postgresql://${TestUtil.getServer()}:${TestUtil.getPort()}/${TestUtil.getDatabase()}?user=${TestUtil.getUser()}"
      val con = DriverManager.getConnection(url)
      try assertNotEquals(con, null)
      finally con.close()
    } finally {
      if savedPassProp != null then System.setProperty("org.postgresql.pgpassfile", savedPassProp)
      else System.clearProperty("org.postgresql.pgpassfile")
      if savedServiceProp != null then System.setProperty("org.postgresql.pgservicefile", savedServiceProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempPgPassFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test("password from service overrides .pgpass") {
    val tempDir = Files.createTempDirectory("munit")
    val tempServiceFile = Files.createTempFile(tempDir, "pg_service", ".conf")
    val tempPgPassFile = Files.createTempFile(tempDir, "pgpass", ".conf")
    val savedPassProp = System.getProperty("org.postgresql.pgpassfile")
    val savedServiceProp = System.getProperty("org.postgresql.pgservicefile")
    try {
      val serviceName = "testService1"
      // Service has correct password
      Files.writeString(tempServiceFile,
        s"""[$serviceName]
           |host=${TestUtil.getServer()}
           |port=${TestUtil.getPort()}
           |dbname=${TestUtil.getDatabase()}
           |user=${TestUtil.getUser()}
           |password=${TestUtil.getPassword()}
           |""".stripMargin
      )
      // .pgpass has wrong password
      Files.writeString(tempPgPassFile,
        s"${TestUtil.getServer()}:${TestUtil.getPort()}:${TestUtil.getDatabase()}:${TestUtil.getUser()}:wrong_password\n"
      )
      System.setProperty("org.postgresql.pgservicefile", tempServiceFile.toString)
      System.setProperty("org.postgresql.pgpassfile", tempPgPassFile.toString)

      val con = DriverManager.getConnection(s"jdbc:postgresql://?service=$serviceName")
      try assertNotEquals(con, null)
      finally con.close()
    } finally {
      if savedPassProp != null then System.setProperty("org.postgresql.pgpassfile", savedPassProp)
      else System.clearProperty("org.postgresql.pgpassfile")
      if savedServiceProp != null then System.setProperty("org.postgresql.pgservicefile", savedServiceProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempPgPassFile)
      Files.deleteIfExists(tempServiceFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test("password from Properties overrides service and .pgpass") {
    val tempDir = Files.createTempDirectory("munit")
    val tempServiceFile = Files.createTempFile(tempDir, "pg_service", ".conf")
    val tempPgPassFile = Files.createTempFile(tempDir, "pgpass", ".conf")
    val savedPassProp = System.getProperty("org.postgresql.pgpassfile")
    val savedServiceProp = System.getProperty("org.postgresql.pgservicefile")
    try {
      val serviceName = "testService1"
      // Service has wrong password
      Files.writeString(tempServiceFile,
        s"""[$serviceName]
           |host=${TestUtil.getServer()}
           |port=${TestUtil.getPort()}
           |dbname=${TestUtil.getDatabase()}
           |user=${TestUtil.getUser()}
           |password=wrong_password
           |""".stripMargin
      )
      // .pgpass also has wrong password
      Files.writeString(tempPgPassFile,
        s"${TestUtil.getServer()}:${TestUtil.getPort()}:${TestUtil.getDatabase()}:${TestUtil.getUser()}:wrong_password\n"
      )
      System.setProperty("org.postgresql.pgservicefile", tempServiceFile.toString)
      System.setProperty("org.postgresql.pgpassfile", tempPgPassFile.toString)

      // Correct password via Properties
      val info = new Properties()
      info.setProperty("password", TestUtil.getPassword())
      val con = DriverManager.getConnection(s"jdbc:postgresql://?service=$serviceName", info)
      try assertNotEquals(con, null)
      finally con.close()
    } finally {
      if savedPassProp != null then System.setProperty("org.postgresql.pgpassfile", savedPassProp)
      else System.clearProperty("org.postgresql.pgpassfile")
      if savedServiceProp != null then System.setProperty("org.postgresql.pgservicefile", savedServiceProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempPgPassFile)
      Files.deleteIfExists(tempServiceFile)
      Files.deleteIfExists(tempDir)
    }
  }

  test("password from URL overrides Properties, service, and .pgpass") {
    val tempDir = Files.createTempDirectory("munit")
    val tempServiceFile = Files.createTempFile(tempDir, "pg_service", ".conf")
    val tempPgPassFile = Files.createTempFile(tempDir, "pgpass", ".conf")
    val savedPassProp = System.getProperty("org.postgresql.pgpassfile")
    val savedServiceProp = System.getProperty("org.postgresql.pgservicefile")
    try {
      val serviceName = "testService1"
      // Service has wrong password
      Files.writeString(tempServiceFile,
        s"""[$serviceName]
           |host=${TestUtil.getServer()}
           |port=${TestUtil.getPort()}
           |dbname=${TestUtil.getDatabase()}
           |user=${TestUtil.getUser()}
           |password=wrong_password
           |""".stripMargin
      )
      // .pgpass also has wrong password
      Files.writeString(tempPgPassFile,
        s"${TestUtil.getServer()}:${TestUtil.getPort()}:${TestUtil.getDatabase()}:${TestUtil.getUser()}:wrong_password\n"
      )
      System.setProperty("org.postgresql.pgservicefile", tempServiceFile.toString)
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
      if savedPassProp != null then System.setProperty("org.postgresql.pgpassfile", savedPassProp)
      else System.clearProperty("org.postgresql.pgpassfile")
      if savedServiceProp != null then System.setProperty("org.postgresql.pgservicefile", savedServiceProp)
      else System.clearProperty("org.postgresql.pgservicefile")
      Files.deleteIfExists(tempPgPassFile)
      Files.deleteIfExists(tempServiceFile)
      Files.deleteIfExists(tempDir)
    }
  }

  // --- connectFailover ---
  test("connect with failover to second host") {
    val url = s"jdbc:postgresql://invalidhost.not.here,${TestUtil.getServer()}:${TestUtil.getPort()}/${TestUtil.getDatabase()}?connectTimeout=5"
    val con = DriverManager.getConnection(url, TestUtil.getUser(), TestUtil.getPassword())
    try assertNotEquals(con, null)
    finally con.close()
  }

  // --- readOnly ---
  test("readOnly=true connection property") {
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

  test("readOnly=false connection property") {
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

  test("default connection is not read-only") {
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
  test("PostgreSQL driver is registered with DriverManager") {
    val drivers = DriverManager.getDrivers()
    var found = false
    while drivers.hasMoreElements do
      val d = drivers.nextElement()
      if d.acceptsURL("jdbc:postgresql://localhost/test") then
        found = true
    assert(found, "PostgreSQL driver should be registered in DriverManager")
  }

  test("PostgreSQL driver can be deregistered and re-registered") {
    val pgDriver = findPgDriver()

    // Deregister
    DriverManager.deregisterDriver(pgDriver)
    var drivers = DriverManager.getDrivers()
    var found = false
    while drivers.hasMoreElements do
      val d = drivers.nextElement()
      if d.acceptsURL("jdbc:postgresql://localhost/test") then
        found = true
    assert(!found, "Driver should not be found after deregistration")

    // Re-register
    DriverManager.registerDriver(pgDriver)
    drivers = DriverManager.getDrivers()
    found = false
    while drivers.hasMoreElements do
      val d = drivers.nextElement()
      if d.acceptsURL("jdbc:postgresql://localhost/test") then
        found = true
    assert(found, "Driver should be found after re-registration")
  }

  // --- systemErrIsNotClosedWhenCreatedMultipleConnections ---
  test("System.err is not closed when creating multiple connections") {
    val err = System.err
    val buffer = new PrintStream(new ByteArrayOutputStream())
    System.setErr(buffer)
    try {
      var con = DriverManager.getConnection(TestUtil.getURL(), TestUtil.getUser(), TestUtil.getPassword())
      try assertNotEquals(con, null)
      finally con.close()

      con = DriverManager.getConnection(TestUtil.getURL(), TestUtil.getUser(), TestUtil.getPassword())
      try {
        assertNotEquals(con, null)
        System.err.println()
        assert(!System.err.checkError(), "System.err should not be closed")
      } finally con.close()
    } finally System.setErr(err)
  }
