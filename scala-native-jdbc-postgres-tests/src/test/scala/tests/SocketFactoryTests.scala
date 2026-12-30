/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.Connection
import java.util.Properties
import org.postgresql.PGProperty
import org.postgresql.util.PSQLException

/** Ported from pgjdbc's test/socketfactory/SocketFactoryTestSuite.java. */
class SocketFactoryTests extends munit.FunSuite {

  private val STRING_ARGUMENT = "name of a socket"

  private var conn: Connection = null

  override def beforeEach(context: BeforeEach): Unit = {
    val properties = new Properties()
    properties.put(PGProperty.SOCKET_FACTORY.getName(), classOf[CustomSocketFactory].getName())
    properties.put(PGProperty.SOCKET_FACTORY_ARG.getName(), STRING_ARGUMENT)
    conn = TestUtil.openDB(properties)
  }

  override def afterEach(context: AfterEach): Unit = {
    TestUtil.closeDB(conn)
  }

  /**
   * Test custom socket factory.
   */
  test("databaseMetaData") {
    assert(CustomSocketFactory.getInstance() != null, "Custom socket factory not null")
    assertEquals(CustomSocketFactory.getInstance().getArgument(), STRING_ARGUMENT)
    assertEquals(CustomSocketFactory.getInstance().getSocketCreated(), 1)
  }
}

/** Not in pgjdbc: Scala Native cannot instantiate a class by name without its annotation. */
class SocketFactoryWithoutAnnotationTests extends munit.FunSuite {

  test("socket factory without @EnableReflectiveInstantiation") {
    assume(TestUtil.isScalaNative, "Scala Native only")
    val properties = new Properties()
    properties.put(PGProperty.SOCKET_FACTORY.getName(), classOf[NotAnnotated].getName())
    val e = intercept[PSQLException](TestUtil.openDB(properties))
    assert(e.getCause().isInstanceOf[ClassNotFoundException], e.getCause())
    assert(e.getCause().getMessage().contains("EnableReflectiveInstantiation"), e.getCause().getMessage())
  }
}

/** Like CustomSocketFactory, but without the annotation. */
class NotAnnotated extends javax.net.SocketFactory {
  import java.net.{InetAddress, Socket}
  override def createSocket(host: String, port: Int): Socket = new Socket()
  override def createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket = new Socket()
  override def createSocket(host: InetAddress, port: Int): Socket = new Socket()
  override def createSocket(host: InetAddress, port: Int, localHost: InetAddress, localPort: Int): Socket = new Socket()
}
