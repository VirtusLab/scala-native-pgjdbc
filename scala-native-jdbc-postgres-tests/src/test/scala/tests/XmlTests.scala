/*
 * Copyright (c) 2008, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.{IOException, StringReader, StringWriter}
import java.lang.reflect.{InvocationHandler, Method, Proxy}
import java.sql.*
import java.util.{Arrays, HashSet}

import javax.xml.transform.{ErrorListener, Result, Source, Transformer, TransformerException, TransformerFactory}
import javax.xml.transform.dom.{DOMResult, DOMSource}
import javax.xml.transform.sax.{SAXResult, SAXSource}
import javax.xml.transform.stax.{StAXResult, StAXSource}
import javax.xml.transform.stream.{StreamResult, StreamSource}

import org.postgresql.core.ServerVersion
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

  private val factory = TransformerFactory.newInstance()
  private val xslTransformer: Transformer = factory.newTransformer(new StreamSource(new StringReader(_xsl)))
  xslTransformer.setErrorListener(new Ignorer())
  private val identityTransformer: Transformer = factory.newTransformer()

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

  private def newConsumableSQLXML(con: Connection, content: String): SQLXML =
    val xml = Proxy.newProxyInstance(
      getClass().getClassLoader(),
      scala.Array(classOf[SQLXML]),
      new InvocationHandler:
        val inner: SQLXML = con.createSQLXML()
        var consumed: Boolean = false
        val consumingMethods: java.util.Set[Method] = new HashSet(Arrays.asList(
          classOf[SQLXML].getMethod("getBinaryStream"),
          classOf[SQLXML].getMethod("getCharacterStream"),
          classOf[SQLXML].getMethod("getString")
        ))

        override def invoke(proxy: AnyRef, method: Method, args: scala.Array[AnyRef]): AnyRef =
          if consumingMethods.contains(method) then
            if consumed then
              fail("SQLXML-object already consumed")
            else
              consumed = true
          if args != null then method.invoke(inner, args*) else method.invoke(inner)
    ).asInstanceOf[SQLXML]
    xml.setString(content)
    xml

  fixture.test("testUpdateRS".ignore) { con =>
    val stmt = con.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_UPDATABLE)
    val rs = stmt.executeQuery("SELECT id, val FROM xmltest")
    assert(rs.next())
    val xml = rs.getSQLXML(2)
    rs.updateSQLXML(2, xml)
    rs.updateRow()
  }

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

  fixture.test("testFree".ignore) { con =>
    val rs = getRS(con)
    assert(rs.next())
    val xml = rs.getSQLXML(1)
    xml.free()
    xml.free()
    intercept[SQLException] {
      xml.getString()
    }
  }

  fixture.test("testGetObject".ignore) { con =>
    val rs = getRS(con)
    assert(rs.next())
    val xml = rs.getObject(1).asInstanceOf[SQLXML]
  }

  fixture.test("testSet".ignore) { con =>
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

  fixture.test("testSetNull".ignore) { con =>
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

  fixture.test("testEmpty".ignore) { con =>
    val xml = con.createSQLXML()

    intercept[SQLException] {
      xml.getString()
    }

    intercept[SQLException] {
      xml.getSource(null)
    }
  }

  fixture.test("testDoubleSet".ignore) { con =>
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
