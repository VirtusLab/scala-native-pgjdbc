/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.FileNotFoundException
import java.nio.file.{Files, Paths}
import java.security.GeneralSecurityException
import java.sql.{Connection, ResultSet, SQLException, Statement}
import java.util.Properties
import javax.net.ssl.SSLHandshakeException

import org.postgresql.PGProperty

/** Ported from pgjdbc's SingleCertValidatingFactoryTest.java. */
class SingleCertValidatingFactoryTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")
  override val munitIgnore: Boolean =
    sys.env.getOrElse("PG_SSL_TESTS_ENABLED", "false") != "true"

  // pgjdbc reads "../certdir/goodroot.crt" relative to its pgjdbc/ module directory; the certificates
  // are resolved through TestUtil.getSslTestCertPath instead (same files, PG_SSL_TEST_CERT_PATH),
  // because the relative path does not resolve from the sbt test process (approved 2026-11-18).
  private val goodServerCertPath = TestUtil.getSslTestCertPath("goodroot.crt")
  private val badServerCertPath = TestUtil.getSslTestCertPath("badroot.crt")

  private def getGoodServerCert(): String = loadFile(goodServerCertPath)
  private def getBadServerCert(): String = loadFile(badServerCertPath)

  /** Tests whether a given throwable or one of its root causes matches a given class. */
  private def matchesExpected(t: Throwable, expectedThrowable: Class[_ <: Throwable]): Boolean =
    if t == null || expectedThrowable == null then false
    else if expectedThrowable.isAssignableFrom(t.getClass) then true
    else if t.getCause != null then matchesExpected(t.getCause, expectedThrowable)
    else false

  private def testConnect(info: Properties, sslExpected: Boolean): Unit =
    testConnect(info, sslExpected, null)

  private def testConnect(
      info: Properties,
      sslExpected: Boolean,
      expectedThrowable: Class[_ <: Throwable]
  ): Unit =
    TestUtil.setTestUrlProperty(info, PGProperty.PG_DBNAME, "hostdb")
    var suppressed = false
    try
      val conn = TestUtil.openDB(info)
      try
        val stmt = conn.createStatement()
        val rs = stmt.executeQuery("SELECT 1")
        rs.next()
        assertEquals(rs.getInt(1), 1)
        rs.close()
        val rs2 = stmt.executeQuery("SELECT ssl_is_used()")
        rs2.next()
        val sslActual = rs2.getBoolean(1)
        assertEquals(sslActual, sslExpected)
        rs2.close()
        stmt.close()
      finally
        conn.close()
    catch
      case e: Exception =>
        if expectedThrowable != null && matchesExpected(e, expectedThrowable) then
          // do nothing and just suppress the exception
          suppressed = true
        else
          e match
            case re: RuntimeException => throw re
            case se: SQLException     => throw se
            case _                    => throw new RuntimeException(e)
    if expectedThrowable != null && !suppressed then
      fail(s"Expected exception ${expectedThrowable.getName} but it did not occur.")

  test("connectSSLWithValidationNoCert") {
    val info = new Properties()
    info.setProperty("ssl", "true")
    info.setProperty("sslfactory", "org.postgresql.ssl.DefaultJavaSSLFactory")
    testConnect(info, true, classOf[SSLHandshakeException])
  }

  test("connectSSLWithValidationWrongCert") {
    val info = new Properties()
    info.setProperty("ssl", "true")
    info.setProperty("sslfactory", "org.postgresql.ssl.SingleCertValidatingFactory")
    info.setProperty("sslfactoryarg", "file:" + badServerCertPath)
    testConnect(info, true, classOf[SSLHandshakeException])
  }

  test("fileCertInvalid") {
    val info = new Properties()
    info.setProperty("ssl", "true")
    info.setProperty("sslfactory", "org.postgresql.ssl.SingleCertValidatingFactory")
    info.setProperty("sslfactoryarg", "file:foo/bar/baz")
    testConnect(info, true, classOf[FileNotFoundException])
  }

  test("stringCertInvalid") {
    val info = new Properties()
    info.setProperty("ssl", "true")
    info.setProperty("sslfactory", "org.postgresql.ssl.SingleCertValidatingFactory")
    info.setProperty("sslfactoryarg", "foobar!")
    testConnect(info, true, classOf[GeneralSecurityException])
  }

  test("connectSSLWithValidationProperCertFile") {
    val info = new Properties()
    info.setProperty("ssl", "true")
    info.setProperty("sslfactory", "org.postgresql.ssl.SingleCertValidatingFactory")
    info.setProperty("sslfactoryarg", "file:" + goodServerCertPath)
    testConnect(info, true)
  }

  test("connectSSLWithValidationProperCertString") {
    val info = new Properties()
    info.setProperty("ssl", "true")
    info.setProperty("sslfactory", "org.postgresql.ssl.SingleCertValidatingFactory")
    info.setProperty("sslfactoryarg", getGoodServerCert())
    testConnect(info, true)
  }

  test("connectSSLWithValidationProperCertSysProp") {
    val sysPropName = "org.postgresql.jdbc.test.sslcert"
    try
      System.setProperty(sysPropName, getGoodServerCert())
      val info = new Properties()
      info.setProperty("ssl", "true")
      info.setProperty("sslfactory", "org.postgresql.ssl.SingleCertValidatingFactory")
      info.setProperty("sslfactoryarg", "sys:" + sysPropName)
      testConnect(info, true)
    finally
      System.setProperty(sysPropName, "")
  }

  test("connectSSLWithValidationProperCertEnvVar") {
    val envVarName = "DATASOURCE_SSL_CERT"
    assume(
      System.getenv(envVarName) != null,
      s"Skipping test (env variable $envVarName is not defined)"
    )
    val info = new Properties()
    info.setProperty("ssl", "true")
    info.setProperty("sslfactory", "org.postgresql.ssl.SingleCertValidatingFactory")
    info.setProperty("sslfactoryarg", "env:" + envVarName)
    testConnect(info, true)
  }

  test("connectSSLWithValidationMissingSysProp") {
    val sysPropName = "org.postgresql.jdbc.test.sslcert"
    try
      System.setProperty(sysPropName, "")
      val info = new Properties()
      info.setProperty("ssl", "true")
      info.setProperty("sslfactory", "org.postgresql.ssl.SingleCertValidatingFactory")
      info.setProperty("sslfactoryarg", "sys:" + sysPropName)
      testConnect(info, true, classOf[GeneralSecurityException])
    finally
      System.setProperty(sysPropName, "")
  }

  test("connectSSLWithValidationMissingEnvVar") {
    val envVarName = "MISSING_DATASOURCE_SSL_CERT"
    assume(
      System.getenv(envVarName) == null,
      s"Skipping test (env variable $envVarName is defined)"
    )
    val info = new Properties()
    info.setProperty("ssl", "true")
    info.setProperty("sslfactory", "org.postgresql.ssl.SingleCertValidatingFactory")
    info.setProperty("sslfactoryarg", "env:" + envVarName)
    testConnect(info, true, classOf[GeneralSecurityException])
  }

  private def loadFile(path: String): String =
    try
      val reader = Files.newBufferedReader(Paths.get(path))
      try
        val sb = new StringBuilder
        var line = reader.readLine()
        while line != null do
          sb.append(line)
          sb.append("\n")
          line = reader.readLine()
        sb.toString()
      finally
        reader.close()
    catch
      case e: java.io.IOException => throw new RuntimeException(e)
