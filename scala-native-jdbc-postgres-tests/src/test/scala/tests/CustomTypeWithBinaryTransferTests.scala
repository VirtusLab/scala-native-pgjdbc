/*
 * Copyright (c) 2023, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, PreparedStatement, ResultSet, SQLException, Statement}
import java.util.Properties

import org.postgresql.PGConnection
import org.postgresql.core.{BaseConnection, Oid}
import org.postgresql.core.QueryExecutor
import org.postgresql.jdbc.PreferQueryMode
import org.postgresql.util.{PGBinaryObject, PGobject}

/**
 * Ported from pgjdbc's CustomTypeWithBinaryTransferTest.java.
 * Tests handling of binary types for custom objects.
 * Parameterized across BinaryMode.
 */
class CustomTypeWithBinaryTransferTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val CUSTOM_TYPE_OID = Oid.POINT

  case class Params(binaryMode: BinaryMode):
    override def toString: String = s"binary=$binaryMode"

  private val allParams: List[Params] =
    for binaryMode <- BinaryMode.values.toList
    yield Params(binaryMode)

  override def beforeAll(): Unit =
    val con = TestUtil.openDB()
    try TestUtil.createTable(con, "test_binary_pgobject", "id integer,name text,geom point")
    finally TestUtil.closeDB(con)

  override def afterAll(): Unit =
    val con = TestUtil.openDB()
    try TestUtil.dropTable(con, "test_binary_pgobject")
    finally TestUtil.closeDB(con)

  private def fixture(params: Params) = FunFixture[Connection](
    setup = _ =>
      val props = params.binaryMode.connProps
      val c = TestUtil.openDB(props)
      val queryExecutor = c.unwrap(classOf[BaseConnection]).getQueryExecutor()
      queryExecutor.removeBinarySendOid(CUSTOM_TYPE_OID)
      queryExecutor.removeBinaryReceiveOid(CUSTOM_TYPE_OID)
      assert(!queryExecutor.useBinaryForReceive(CUSTOM_TYPE_OID),
        "Binary transfer for point type should be disabled since we've deactivated it")
      assert(!queryExecutor.useBinaryForSend(CUSTOM_TYPE_OID),
        "Binary transfer for point type should be disabled since we've deactivated it")
      val st = c.createStatement()
      try
        st.execute("DELETE FROM test_binary_pgobject")
        st.execute("INSERT INTO test_binary_pgobject(id,name,geom) values(1,'Test',Point(1,2))")
      finally st.close()
      c,
    teardown = c => TestUtil.closeDB(c)
  )

  private def getPreferQueryMode(con: Connection): PreferQueryMode =
    val pg = con.unwrap(classOf[org.postgresql.PGConnection])
    if pg != null then pg.getPreferQueryMode() else PreferQueryMode.EXTENDED

  for params <- allParams do
    fixture(params).test(s"testCustomBinaryTypes ($params)") { con =>
      val pgconn = con.unwrap(classOf[PGConnection])
      val preferQueryMode = getPreferQueryMode(con)

      assert(classOf[PGBinaryObject].isAssignableFrom(classOf[TestCustomType]),
        "test type should implement PGBinaryObject")

      pgconn.addDataType("point", classOf[TestCustomType])

      if preferQueryMode != PreferQueryMode.SIMPLE then
        val queryExecutor = con.unwrap(classOf[BaseConnection]).getQueryExecutor()
        assert(queryExecutor.useBinaryForReceive(CUSTOM_TYPE_OID),
          "Binary transfer for point type should be activated by addDataType")
        assert(queryExecutor.useBinaryForSend(CUSTOM_TYPE_OID),
          "Binary transfer for point type should be activated by addDataType")

      var co: TestCustomType = null

      // Try with PreparedStatement
      val pst = con.prepareStatement("SELECT geom FROM test_binary_pgobject WHERE id=?")
      try
        pst.setInt(1, 1)
        val rs = pst.executeQuery()
        try
          assert(rs.next(), "rs.next()")
          val o = rs.getObject(1)
          co = o.asInstanceOf[TestCustomType]
          if preferQueryMode == PreferQueryMode.SIMPLE then
            assertEquals(if co.wasReadBinary() then "binary" else "text", "text",
              "reading via prepared statement: should use text encoding since preferQueryMode=SIMPLE")
          else
            val expected = if params.binaryMode == BinaryMode.Force then "binary" else "text"
            assertEquals(if co.wasReadBinary() then "binary" else "text", expected,
              "reading via prepared statement: should match binary mode requested by the test")
        finally rs.close()
      finally pst.close()

      assert(!co.wasWrittenBinary(),
        "wasWrittenBinary should be false since we have not written the object yet")

      // Now try to write it
      val pst2 = con.prepareStatement("INSERT INTO test_binary_pgobject(id,geom) VALUES(?,?)")
      try
        pst2.setInt(1, 2)
        pst2.setObject(2, co)
        pst2.executeUpdate()
        if preferQueryMode == PreferQueryMode.SIMPLE then
          assertEquals(if co.wasWrittenBinary() then "binary" else "text", "text",
            "writing: should use text encoding since preferQueryMode=SIMPLE")
        else
          val expected = if params.binaryMode == BinaryMode.Force then "binary" else "text"
          assertEquals(if co.wasWrittenBinary() then "binary" else "text", expected,
            "writing: should match binary mode requested by the test")
      finally pst2.close()
    }

end CustomTypeWithBinaryTransferTests

/**
 * Custom type that supports binary format, ported from the Java inner class.
 */
class TestCustomType extends PGobject with PGBinaryObject:
  private var byteValue: Array[Byte] = _
  private var readBinary: Boolean = false
  private var writtenBinary: Boolean = false

  override def getValue(): String =
    this.writtenBinary = false
    super.getValue()

  def lengthInBytes(): Int =
    if byteValue != null then byteValue.length else 0

  def setByteValue(value: Array[Byte], offset: Int): Unit =
    this.readBinary = true
    byteValue = new Array[Byte](value.length - offset)
    System.arraycopy(value, offset, byteValue, 0, byteValue.length)

  override def setValue(value: String): Unit =
    super.setValue(value)
    this.readBinary = false

  def toBytes(bytes: Array[Byte], offset: Int): Unit =
    if byteValue != null then
      if (bytes.length - offset) <= byteValue.length then
        System.arraycopy(byteValue, 0, bytes, offset, byteValue.length)
      else
        throw new IllegalArgumentException(
          s"byte array is too small, expected: ${byteValue.length} got: ${bytes.length - offset}")
    else
      throw new IllegalStateException("no geometry has been set")
    this.writtenBinary = true

  def wasReadBinary(): Boolean = this.readBinary
  def wasWrittenBinary(): Boolean = this.writtenBinary
