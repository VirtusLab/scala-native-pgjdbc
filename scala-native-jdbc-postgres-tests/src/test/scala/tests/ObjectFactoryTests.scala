/*
 * Copyright (c) 2022, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import org.postgresql.PGProperty
import org.postgresql.jdbc.SslMode
import org.postgresql.util.{ObjectFactory, PSQLState}

import java.sql.SQLException
import java.util.Properties
import javax.net.SocketFactory

/** Ported from pgjdbc's org.postgresql.test.util.ObjectFactoryTest. */
class ObjectFactoryTests extends munit.FunSuite:
  import ObjectFactoryTests.BadObject

  // JUnit creates a new test-class instance per test, so `props` starts empty in every test.
  private val propsFixture = FunFixture[Properties](setup = _ => new Properties(), teardown = _ => ())

  // pgjdbc: JUnit's assertAll (runs every check, reports all failures together, as MultipleFailuresError).
  // munit has no equivalent, so this local stand-in rethrows the first failure with the others suppressed;
  // the catch below therefore takes any Throwable instead of MultipleFailuresError.
  private def assertAll(checks: (() => Unit)*): Unit =
    val failures = checks.flatMap { c =>
      try
        c()
        None
      catch case t: Throwable => Some(t)
    }
    if failures.nonEmpty then
      val first = failures.head
      failures.tail.foreach(first.addSuppressed)
      throw first

  private def testInvalidInstantiation(props: Properties, prop: PGProperty, expectedSqlState: PSQLState): Unit =
    prop.set(props, classOf[BadObject].getName())

    BadObject.wasInstantiated = false
    val ex = intercept[SQLException] {
      TestUtil.openDB(props)
    }

    try
      assertAll(
        () => assert(!BadObject.wasInstantiated, "ObjectFactory should not have "
          + "instantiated bad object for " + prop),
        () => assertEquals(ex.getSQLState(), expectedSqlState.getState(), "#getSQLState()"),
        // pgjdbc passes the clue "Wrong class specified for <prop> => ClassCastException is expected in
        // SQLException#getCause()"; munit's intercept takes no clue, so the check itself is unchanged.
        () =>
          intercept[ClassCastException] {
            throw ex.getCause()
          }
          ()
      )
    catch
      case e: Throwable =>
        // Add the original exception so it is easier to understand the reason for the test to fail
        e.addSuppressed(ex)
        throw e

  propsFixture.test("invalidSocketFactory") { props =>
    testInvalidInstantiation(props, PGProperty.SOCKET_FACTORY, PSQLState.CONNECTION_FAILURE)
  }

  propsFixture.test("invalidSSLFactory") { props =>
    TestUtil.assumeSslTestsEnabled()
    // We need at least "require" to trigger SslSockerFactory instantiation
    PGProperty.SSL_MODE.set(props, SslMode.REQUIRE.value)
    testInvalidInstantiation(props, PGProperty.SSL_FACTORY, PSQLState.CONNECTION_FAILURE)
  }

  propsFixture.test("invalidAuthenticationPlugin") { props =>
    testInvalidInstantiation(props, PGProperty.AUTHENTICATION_PLUGIN_CLASS_NAME,
      PSQLState.INVALID_PARAMETER_VALUE)
  }

  propsFixture.test("invalidSslHostnameVerifier") { props =>
    TestUtil.assumeSslTestsEnabled()
    // Hostname verification is done at verify-full level only
    PGProperty.SSL_MODE.set(props, SslMode.VERIFY_FULL.value)
    PGProperty.SSL_ROOT_CERT.set(props, TestUtil.getSslTestCertPath("goodroot.crt"))
    testInvalidInstantiation(props, PGProperty.SSL_HOSTNAME_VERIFIER, PSQLState.CONNECTION_FAILURE)
  }

  test("instantiateInvalidSocketFactory") {
    val props = new Properties()
    intercept[ClassCastException] {
      ObjectFactory.instantiate(classOf[SocketFactory], classOf[BadObject].getName(), props,
        false, null)
    }
  }

object ObjectFactoryTests:

  /** pgjdbc's BadObject: a class of the wrong type that must never be instantiated.
    *
    * Scala Native: ObjectFactory finds classes by name only in Scala Native's reflective-
    * instantiation registry (classes annotated with @EnableReflectiveInstantiation and their
    * subclasses), so a plain class is "not found" there (ClassNotFoundException) instead of
    * "found, wrong type" (ClassCastException). Extending PGobject, which the driver annotates and
    * which is none of the types under test (SocketFactory, SSLSocketFactory, AuthenticationPlugin,
    * HostnameVerifier), registers it on Native without changing what the test checks on the JVM.
    */
  class BadObject extends org.postgresql.util.PGobject:
    BadObject.wasInstantiated = true
    throw new RuntimeException("I should not be instantiated")

  object BadObject:
    // pgjdbc: a plain static field; @volatile is defensive only (the driver instantiates on the test thread).
    @volatile var wasInstantiated: Boolean = false
