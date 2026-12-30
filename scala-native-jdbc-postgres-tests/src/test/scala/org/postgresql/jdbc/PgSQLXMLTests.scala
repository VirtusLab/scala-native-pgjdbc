/*
 * Copyright (c) 2019, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import java.io.StringWriter
import java.sql.{Connection, SQLException}
import java.util.Properties

import javax.xml.transform.{Source, TransformerException, TransformerFactory}
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.sax.SAXSource
import javax.xml.transform.stream.StreamResult

import org.postgresql.PGProperty
import org.postgresql.core.BaseConnection

import tests.TestUtil

/** Ported from pgjdbc's org/postgresql/jdbc/PgSQLXMLTest.java. */
class PgSQLXMLTests extends munit.FunSuite:

  private val fixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val con = TestUtil.openDB()
      TestUtil.createTempTable(con, "xmltab", "x xml")
      con
    ,
    teardown = con => TestUtil.closeDB(con)
  )

  fixture.test("setCharacterStream") { con =>
    val example = "<x>value</x>"
    val pgSQLXML = con.createSQLXML()
    val writer = pgSQLXML.setCharacterStream()
    writer.write(example)
    val preparedStatement = con.prepareStatement("insert into xmltab values (?)")
    preparedStatement.setSQLXML(1, pgSQLXML)
    preparedStatement.execute()

    val statement = con.createStatement()
    val rs = statement.executeQuery("select * from xmltab")
    assert(rs.next())
    val result = rs.getSQLXML(1)
    assert(result != null)
    assertEquals(result.getString(), example)
  }

  // Scala Native: the XXE tests below are ignored because they need an XML parser (javax.xml.parsers,
  // javax.xml.stream, org.xml.sax), which Scala Native does not have. pgjdbc reads the URL of META-INF/LICENSE from
  // the class path; any URL does.
  private val LICENSE_URL = "file:/META-INF/LICENSE"
  private val XXE_EXAMPLE =
    "<!DOCTYPE foo [<!ELEMENT foo ANY >\n" +
      "<!ENTITY xxe SYSTEM \"" + LICENSE_URL + "\">]>" +
      "<foo>&xxe;</foo>"

  private def getSourceWithFactory(factory: String): Unit =
    val props = new Properties()
    props.setProperty(PGProperty.XML_FACTORY_FACTORY.getName(), factory)
    val conn = TestUtil.openDB(props)
    try
      val baseConn = conn.unwrap(classOf[BaseConnection])
      val xml = new PgSQLXML(baseConn, XXE_EXAMPLE)
      xml.getSource(null)
    finally conn.close()

  test("testLegacyXxe".ignore) {
    getSourceWithFactory("LEGACY_INSECURE")
  }

  // Scala Native: pgjdbc's CustomXmlFactoryFactory calls DocumentBuilderFactory, XMLInputFactory, XMLOutputFactory and
  // XMLReaderFactory, which do not link on Native. Port it (PgSQLXMLTest.java:113) when they exist.
  test("testCustomXxe".ignore) {
    getSourceWithFactory("org.postgresql.jdbc.PgSQLXMLTests$CustomXmlFactoryFactory")
  }

  private def sourceToString(source: Source): String =
    val sw = new StringWriter()
    val transformer = TransformerFactory.newInstance().newTransformer()
    transformer.transform(source, new StreamResult(sw))
    sw.toString()

  private def testGetSourceXxe[T <: Source](clazz: Class[T]): Unit =
    val ex = intercept[SQLException] {
      val xml = new PgSQLXML(null, XXE_EXAMPLE)
      xml.getSource(clazz)
    }
    val message = ex.getCause().getMessage()
    assert(
      message.contains("DOCTYPE"),
      "Expected to get a <<DOCTYPE disallowed>> SAXParseException. Actual message is " + message
    )

  test("testGetSourceXxeNull".ignore) {
    testGetSourceXxe(null)
  }

  test("testGetSourceXxeDOMSource".ignore) {
    testGetSourceXxe(classOf[DOMSource])
  }

  test("testGetSourceXxeSAXSource".ignore) {
    val xml = new PgSQLXML(null, XXE_EXAMPLE)
    val source = xml.getSource(classOf[SAXSource])
    val ex = intercept[TransformerException] {
      sourceToString(source)
    }
    val message = ex.getCause().getMessage()
    assert(
      message.contains("DOCTYPE"),
      "Expected to get a <<DOCTYPE disallowed>> TransformerException. Actual message is " + message
    )
  }

  // The body reads the StAXSource with an XMLStreamReader (PgSQLXMLTest.java:219), which does not link on Native.
  test("testGetSourceXxeStAXSource".ignore) {}
