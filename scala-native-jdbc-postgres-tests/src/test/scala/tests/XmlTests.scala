/*
 * Copyright (c) 2008, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.{InputStream, OutputStream, Reader, StringReader, StringWriter, Writer}
import java.sql.*

import javax.xml.transform.{ErrorListener, Result, Source, Transformer, TransformerException, TransformerFactory}
import javax.xml.transform.dom.{DOMResult, DOMSource}
import javax.xml.transform.sax.{SAXResult, SAXSource}
import javax.xml.transform.stax.{StAXResult, StAXSource}
import javax.xml.transform.stream.{StreamResult, StreamSource}

import org.postgresql.core.ServerVersion
import org.postgresql.jdbc.PgSQLXML
import org.w3c.dom.Node

/**
 * Ported from pgjdbc's jdbc4/XmlTest.java.
 */
class XmlTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val _xsl =
    "<xsl:stylesheet version=\"1.0\" xmlns:xsl=\"http://www.w3.org/1999/XSL/Transform\"><xsl:output method=\"text\" indent=\"no\" /><xsl:template match=\"/a\"><xsl:for-each select=\"/a/b\">B<xsl:value-of select=\".\" /></xsl:for-each></xsl:template></xsl:stylesheet>"
  private val _xmlDocument = "<a><b>1</b><b>2</b></a>"
  private val _xmlFragment = "<a>f</a><b>g</b>"

  // Scala Native: lazy, because TransformerFactory.newInstance() throws there (no XML parser or transformer);
  // only the ignored tests use these.
  private lazy val factory = TransformerFactory.newInstance()
  private lazy val xslTransformer: Transformer =
    val transformer = factory.newTransformer(new StreamSource(new StringReader(_xsl)))
    transformer.setErrorListener(new Ignorer())
    transformer
  private lazy val identityTransformer: Transformer = factory.newTransformer()

  private def isXmlEnabled(conn: Connection): Boolean =
    try
      val stmt = conn.createStatement()
      val rs = stmt.executeQuery("SELECT '<a>b</a>'::xml")
      rs.close()
      stmt.close()
      true
    catch
      case _: SQLException => false

  val fixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val con = TestUtil.openDB()
      assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_3))
      assume(isXmlEnabled(con), "Server has been compiled --with-libxml")
      val stmt = con.createStatement()
      stmt.execute("CREATE TEMP TABLE xmltest(id int primary key, val xml)")
      stmt.execute("INSERT INTO xmltest VALUES (1, '" + _xmlDocument + "')")
      stmt.execute("INSERT INTO xmltest VALUES (2, '" + _xmlFragment + "')")
      stmt.close()
      con
    ,
    teardown = con =>
      val stmt = con.createStatement()
      stmt.execute("DROP TABLE IF EXISTS xmltest")
      stmt.close()
      TestUtil.closeDB(con)
  )

  private def getRS(con: Connection): ResultSet =
    val stmt = con.createStatement()
    stmt.executeQuery("SELECT val FROM xmltest")

  private def transform(source: Source): Unit =
    val writer = new StringWriter()
    val result = new StreamResult(writer)
    xslTransformer.transform(source, result)
    assertEquals(writer.toString(), "B1B2")

  private def testRead[T <: Source](con: Connection, sourceClass: Class[T]): Unit =
    val rs = getRS(con)

    assert(rs.next())
    val xml = rs.getSQLXML(1)
    val source = xml.getSource(sourceClass)
    transform(source)

    assert(rs.next())
    val xml2 = rs.getSQLXML(1)
    try
      val source2 = xml2.getSource(sourceClass)
      transform(source2)
      fail("Can't transform a fragment.")
    catch
      case _: Exception => // expected

  private def testWrite[T <: Result](con: Connection, resultClass: Class[T]): Unit =
    val stmt = con.createStatement()
    stmt.execute("DELETE FROM xmltest")
    stmt.close()

    val ps = con.prepareStatement("INSERT INTO xmltest VALUES (?,?)")
    val xml = con.createSQLXML()
    val result = xml.setResult(resultClass)

    val source = new StreamSource(new StringReader(_xmlDocument))
    identityTransformer.transform(source, result)

    ps.setInt(1, 1)
    ps.setSQLXML(2, xml)
    ps.executeUpdate()
    ps.close()

    val rs = getRS(con)
    assert(rs.next())

    // DOMResults tack on the additional <?xml ...?> header.
    val header =
      if classOf[DOMResult] == resultClass then "<?xml version=\"1.0\" standalone=\"no\"?>"
      else ""

    assertEquals(rs.getString(1), header + _xmlDocument)
    val xml2 = rs.getSQLXML(1)
    assertEquals(xml2.getString(), header + _xmlDocument)

    assert(!rs.next())

  // Scala Native: pgjdbc uses a java.lang.reflect.Proxy, which Native does not have; this class delegates instead.
  private class ConsumableSQLXML(inner: SQLXML) extends SQLXML:
    private var consumed: Boolean = false

    private def consume(): Unit =
      if consumed then fail("SQLXML-object already consumed")
      else consumed = true

    override def getBinaryStream(): InputStream =
      consume()
      inner.getBinaryStream()

    override def getCharacterStream(): Reader =
      consume()
      inner.getCharacterStream()

    override def getString(): String =
      consume()
      inner.getString()

    override def free(): Unit = inner.free()
    override def setBinaryStream(): OutputStream = inner.setBinaryStream()
    override def setCharacterStream(): Writer = inner.setCharacterStream()
    override def setString(value: String): Unit = inner.setString(value)
    override def getSource[T <: Source](sourceClass: Class[T]): T = inner.getSource(sourceClass)
    override def setResult[T <: Result](resultClass: Class[T]): T = inner.setResult(resultClass)

  private def newConsumableSQLXML(con: Connection, content: String): SQLXML =
    val xml = new ConsumableSQLXML(con.createSQLXML())
    xml.setString(content)
    xml

  fixture.test("testUpdateRS") { con =>
    val stmt = con.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_UPDATABLE)
    val rs = stmt.executeQuery("SELECT id, val FROM xmltest")
    assert(rs.next())
    val xml = rs.getSQLXML(2)
    rs.updateSQLXML(2, xml)
    rs.updateRow()
  }

  // The tests ignored from here to testSAXWrite need an XML parser or transformer (javax.xml.parsers,
  // javax.xml.stream, TransformerFactory), which Scala Native does not have. streamSource and streamResult below
  // cover the parser-free part of testStreamRead and testStreamWrite.
  fixture.test("testDOMParse".ignore) { con =>
    val rs = getRS(con)

    assert(rs.next())
    val xml = rs.getSQLXML(1)
    val source = xml.getSource(classOf[DOMSource])
    val doc = source.getNode()
    val root = doc.getFirstChild()
    assertEquals(root.getNodeName(), "a")
    val first = root.getFirstChild()
    assertEquals(first.getNodeName(), "b")
    assertEquals(first.getTextContent(), "1")
    val last = root.getLastChild()
    assertEquals(last.getNodeName(), "b")
    assertEquals(last.getTextContent(), "2")

    assert(rs.next())
    try
      val xml2 = rs.getSQLXML(1)
      val source2 = xml2.getSource(classOf[DOMSource])
      fail("Can't retrieve a fragment.")
    catch
      case _: SQLException => // expected
  }

  fixture.test("testDOMRead".ignore) { con =>
    testRead(con, classOf[DOMSource])
  }

  fixture.test("testSAXRead".ignore) { con =>
    testRead(con, classOf[SAXSource])
  }

  fixture.test("testStAXRead".ignore) { con =>
    testRead(con, classOf[StAXSource])
  }

  fixture.test("testStreamRead".ignore) { con =>
    testRead(con, classOf[StreamSource])
  }

  fixture.test("testDomWrite".ignore) { con =>
    testWrite(con, classOf[DOMResult])
  }

  fixture.test("testStAXWrite".ignore) { con =>
    testWrite(con, classOf[StAXResult])
  }

  fixture.test("testStreamWrite".ignore) { con =>
    testWrite(con, classOf[StreamResult])
  }

  fixture.test("testSAXWrite".ignore) { con =>
    testWrite(con, classOf[SAXResult])
  }

  // Scala Native: not in pgjdbc, see the comment on testDOMParse
  fixture.test("streamSource") { con =>
    val rs = getRS(con)
    assert(rs.next())
    val reader = rs.getSQLXML(1).getSource(classOf[StreamSource]).getReader()
    val writer = new StringWriter()
    var c = reader.read()
    while c != -1 do
      writer.write(c)
      c = reader.read()
    assertEquals(writer.toString(), _xmlDocument)
  }

  // Scala Native: not in pgjdbc, see the comment on testDOMParse
  fixture.test("streamResult") { con =>
    val xml = con.createSQLXML()
    xml.setResult(classOf[StreamResult]).getWriter().write(_xmlDocument)
    insertAndCheck(con, xml)
  }

  // Scala Native: not in pgjdbc
  fixture.test("binaryStreams") { con =>
    val xml = con.createSQLXML()
    xml.setBinaryStream().write("<a>\u017c</a>".getBytes("UTF-8"))
    insertAndCheck(con, xml, "<a>\u017c</a>")
    assertEquals(new String(xml.getBinaryStream().readAllBytes(), "UTF-8"), "<a>\u017c</a>")
  }

  // Scala Native: not in pgjdbc, which supports these
  test("parser sources and results are not supported") {
    assume(TestUtil.isScalaNative)
    def xml = new PgSQLXML(null, _xmlDocument)
    def empty = new PgSQLXML(null)
    intercept[SQLFeatureNotSupportedException](xml.getSource(null))
    intercept[SQLFeatureNotSupportedException](xml.getSource(classOf[DOMSource]))
    intercept[SQLFeatureNotSupportedException](xml.getSource(classOf[SAXSource]))
    intercept[SQLFeatureNotSupportedException](xml.getSource(classOf[StAXSource]))
    intercept[SQLFeatureNotSupportedException](empty.setResult(null))
    intercept[SQLFeatureNotSupportedException](empty.setResult(classOf[DOMResult]))
    intercept[SQLFeatureNotSupportedException](empty.setResult(classOf[SAXResult]))
    intercept[SQLFeatureNotSupportedException](empty.setResult(classOf[StAXResult]))
  }

  private def insertAndCheck(con: Connection, xml: SQLXML, expected: String = _xmlDocument): Unit =
    val stmt = con.createStatement()
    stmt.execute("DELETE FROM xmltest")
    stmt.close()
    val ps = con.prepareStatement("INSERT INTO xmltest VALUES (?,?)")
    ps.setInt(1, 1)
    ps.setSQLXML(2, xml)
    ps.executeUpdate()
    ps.close()
    val rs = getRS(con)
    assert(rs.next())
    assertEquals(rs.getSQLXML(1).getString(), expected)

  fixture.test("testFree") { con =>
    val rs = getRS(con)
    assert(rs.next())
    val xml = rs.getSQLXML(1)
    xml.free()
    xml.free()
    intercept[SQLException] {
      xml.getString()
    }
  }

  fixture.test("testGetObject") { con =>
    val rs = getRS(con)
    assert(rs.next())
    val xml = rs.getObject(1).asInstanceOf[SQLXML]
  }

  fixture.test("testSet") { con =>
    val stmt = con.createStatement()
    stmt.execute("DELETE FROM xmltest")
    stmt.close()

    val ps = con.prepareStatement("INSERT INTO xmltest VALUES (?,?)")
    ps.setInt(1, 1)
    ps.setSQLXML(2, newConsumableSQLXML(con, _xmlDocument))
    assertEquals(ps.executeUpdate(), 1)
    ps.setInt(1, 2)
    ps.setObject(2, newConsumableSQLXML(con, _xmlDocument))
    assertEquals(ps.executeUpdate(), 1)
    val rs = getRS(con)
    assert(rs.next())
    val o = rs.getObject(1)
    assert(o.isInstanceOf[SQLXML], s"Expected SQLXML instance but got ${o.getClass.getName}")
    assertEquals(o.asInstanceOf[SQLXML].getString(), _xmlDocument)
    assert(rs.next())
    assertEquals(rs.getSQLXML(1).getString(), _xmlDocument)
    assert(!rs.next())
  }

  fixture.test("testSetNull") { con =>
    val stmt = con.createStatement()
    stmt.execute("DELETE FROM xmltest")
    stmt.close()

    val ps = con.prepareStatement("INSERT INTO xmltest VALUES (?,?)")
    ps.setInt(1, 1)
    ps.setNull(2, Types.SQLXML)
    ps.executeUpdate()
    ps.setInt(1, 2)
    ps.setObject(2, null, Types.SQLXML)
    ps.executeUpdate()
    val xml = con.createSQLXML()
    xml.setString(null)
    ps.setInt(1, 3)
    ps.setObject(2, xml)
    ps.executeUpdate()
    ps.close()

    val rs = getRS(con)
    assert(rs.next())
    assertEquals(rs.getObject(1), null)
    assert(rs.next())
    assertEquals(rs.getSQLXML(1), null)
    assert(rs.next())
    assertEquals(rs.getSQLXML("val"), null)
    assert(!rs.next())
  }

  fixture.test("testEmpty") { con =>
    val xml = con.createSQLXML()

    intercept[SQLException] {
      xml.getString()
    }

    intercept[SQLException] {
      xml.getSource(null)
    }
  }

  fixture.test("testDoubleSet") { con =>
    val xml = con.createSQLXML()

    xml.setString("")

    intercept[SQLException] {
      xml.setString("")
    }

    val rs = getRS(con)
    assert(rs.next())
    val xml2 = rs.getSQLXML(1)
    intercept[SQLException] {
      xml2.setString("")
    }
  }

  // Don't print warnings and errors to System.err, it just clutters the display.
  private class Ignorer extends ErrorListener:
    override def error(t: TransformerException): Unit = ()
    override def fatalError(t: TransformerException): Unit = ()
    override def warning(t: TransformerException): Unit = ()
