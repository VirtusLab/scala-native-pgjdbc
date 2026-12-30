/*
 * Copyright (c) 2007, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.math.{BigDecimal, BigInteger}
import java.net.{InetAddress, UnknownHostException}
import java.sql.{Array => SqlArray, Blob, Clob, Connection, Date, PreparedStatement, ResultSet, SQLXML, Statement, Time, Timestamp, Types}
import java.util.{Calendar, GregorianCalendar, TimeZone, UUID}

import javax.sql.rowset.serial.{SerialBlob, SerialClob}

import org.postgresql.core.{BaseConnection, ServerVersion}
import org.postgresql.geometric.{PGbox, PGcircle, PGline, PGlseg, PGpath, PGpoint, PGpolygon}
import org.postgresql.util.{PGInterval, PGmoney, PGobject}

/**
 * Ported from pgjdbc's jdbc4/jdbc41/GetObjectTest.java.
 *
 * Tests getObject(..., Class) for all major column types.
 */
class GetObjectTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val UTC   = TimeZone.getTimeZone("UTC")      // +0000 always
  private val GMT03 = TimeZone.getTimeZone("GMT+03")   // +0300 always
  private val GMT05 = TimeZone.getTimeZone("GMT-05")   // -0500 always
  private val GMT13 = TimeZone.getTimeZone("GMT+13")   // +1300 always

  private val table1Fixture = FunFixture[Connection](
    setup = _ =>
      val conn = TestUtil.openDB()
      val haveSmallSerial = conn.asInstanceOf[BaseConnection].haveMinimumServerVersion(ServerVersion.v9_2)
      val haveUuidAndXml  = TestUtil.haveMinimumServerVersion(conn, ServerVersion.v8_3)
      val columns =
        "varchar_column varchar(16), " +
        "char_column char(10), " +
        "boolean_column boolean," +
        "smallint_column smallint," +
        "integer_column integer," +
        "bigint_column bigint," +
        "decimal_column decimal," +
        "numeric_column numeric," +
        (if haveSmallSerial then "smallserial_column smallserial," else "") +
        "serial_column serial," +
        "bigserial_column bigserial," +
        "real_column real," +
        "double_column double precision," +
        "timestamp_without_time_zone_column timestamp without time zone," +
        "timestamp_with_time_zone_column timestamp with time zone," +
        "date_column date," +
        "time_without_time_zone_column time without time zone," +
        "time_with_time_zone_column time with time zone," +
        "bytea_column bytea," +
        "lob_column oid," +
        "array_column text[]," +
        "point_column point," +
        "line_column line," +
        "lseg_column lseg," +
        "box_column box," +
        "path_column path," +
        "polygon_column polygon," +
        "circle_column circle," +
        "money_column money," +
        "interval_column interval," +
        (if haveUuidAndXml then "uuid_column uuid," else "") +
        "inet_column inet," +
        "cidr_column cidr," +
        "macaddr_column macaddr" +
        (if haveUuidAndXml then ",xml_column xml" else "")
      TestUtil.createTable(conn, "table1", columns)
      conn
    ,
    teardown = conn =>
      TestUtil.dropTable(conn, "table1")
      TestUtil.closeDB(conn)
  )

  // -------------------------------------------------------------------------
  // getString
  // -------------------------------------------------------------------------

  table1Fixture.test("getString") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "varchar_column,char_column", "'varchar_value','char_value'"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "varchar_column, char_column"))
    try
      assert(rs.next())
      assertEquals(rs.getObject("varchar_column", classOf[String]), "varchar_value")
      assertEquals(rs.getObject(1, classOf[String]), "varchar_value")
      assertEquals(rs.getObject("char_column", classOf[String]), "char_value")
      assertEquals(rs.getObject(2, classOf[String]), "char_value")
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getClob
  // -------------------------------------------------------------------------

  table1Fixture.test("getClob") { conn =>
    val stmt = conn.createStatement()
    conn.setAutoCommit(false)
    try
      val data = Array('d', 'e', 'a', 'd', 'b', 'e', 'e', 'f')
      val insertPS = conn.prepareStatement(TestUtil.insertSQL("table1", "lob_column", "?"))
      try
        insertPS.setObject(1, new SerialClob(data), Types.CLOB)
        insertPS.executeUpdate()
      finally
        insertPS.close()

      val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "lob_column"))
      try
        assert(rs.next())
        var blob: Clob = rs.getObject("lob_column", classOf[Clob])
        assertEquals(blob.length(), data.length.toLong)
        assertEquals(blob.getSubString(1, data.length), new String(data))
        blob.free()

        blob = rs.getObject(1, classOf[Clob])
        assertEquals(blob.length(), data.length.toLong)
        assertEquals(blob.getSubString(1, data.length), new String(data))
        blob.free()
      finally
        rs.close()
    finally
      conn.setAutoCommit(true)
  }

  // -------------------------------------------------------------------------
  // getBigDecimal
  // -------------------------------------------------------------------------

  table1Fixture.test("getBigDecimal") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "decimal_column,numeric_column", "0.1,0.1"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "decimal_column, numeric_column"))
    try
      assert(rs.next())
      assertEquals(rs.getObject("decimal_column", classOf[BigDecimal]), new BigDecimal("0.1"))
      assertEquals(rs.getObject(1, classOf[BigDecimal]), new BigDecimal("0.1"))
      assertEquals(rs.getObject("numeric_column", classOf[BigDecimal]), new BigDecimal("0.1"))
      assertEquals(rs.getObject(2, classOf[BigDecimal]), new BigDecimal("0.1"))
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getTimestamp
  // -------------------------------------------------------------------------

  table1Fixture.test("getTimestamp") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "timestamp_without_time_zone_column", "TIMESTAMP '2004-10-19 10:23:54'"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "timestamp_without_time_zone_column"))
    try
      assert(rs.next())
      val calendar = Calendar.getInstance()
      calendar.clear()
      calendar.set(Calendar.YEAR, 2004)
      calendar.set(Calendar.MONTH, Calendar.OCTOBER)
      calendar.set(Calendar.DAY_OF_MONTH, 19)
      calendar.set(Calendar.HOUR_OF_DAY, 10)
      calendar.set(Calendar.MINUTE, 23)
      calendar.set(Calendar.SECOND, 54)
      val expectedNoZone = new Timestamp(calendar.getTimeInMillis)
      assertEquals(rs.getObject("timestamp_without_time_zone_column", classOf[Timestamp]), expectedNoZone)
      assertEquals(rs.getObject(1, classOf[Timestamp]), expectedNoZone)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getJavaUtilDate
  // -------------------------------------------------------------------------

  table1Fixture.test("getJavaUtilDate") { conn =>
    val stmt = conn.createStatement()
    val rs = stmt.executeQuery(
      "select TIMESTAMP '2004-10-19 10:23:54'::timestamp as timestamp_without_time_zone_column" +
      ", null::timestamp as null_timestamp"
    )
    try
      assert(rs.next())
      val calendar = Calendar.getInstance()
      calendar.clear()
      calendar.set(Calendar.YEAR, 2004)
      calendar.set(Calendar.MONTH, Calendar.OCTOBER)
      calendar.set(Calendar.DAY_OF_MONTH, 19)
      calendar.set(Calendar.HOUR_OF_DAY, 10)
      calendar.set(Calendar.MINUTE, 23)
      calendar.set(Calendar.SECOND, 54)
      val expected = new java.util.Date(calendar.getTimeInMillis)
      assertEquals(rs.getObject("timestamp_without_time_zone_column", classOf[java.util.Date]), expected)
      assertEquals(rs.getObject(1, classOf[java.util.Date]), expected)
      assert(rs.getObject(2, classOf[java.util.Date]) == null)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getTimestampWithTimeZone
  // -------------------------------------------------------------------------

  table1Fixture.test("getTimestampWithTimeZone") { conn =>
    runGetTimestampWithTimeZone(conn, UTC,   "Z")
    runGetTimestampWithTimeZone(conn, GMT03, "+03:00")
    runGetTimestampWithTimeZone(conn, GMT05, "-05:00")
    runGetTimestampWithTimeZone(conn, GMT13, "+13:00")
  }

  private def runGetTimestampWithTimeZone(conn: Connection, timeZone: TimeZone, zoneString: String): Unit =
    val stmt = conn.createStatement()
    try
      stmt.executeUpdate(TestUtil.insertSQL("table1", "timestamp_with_time_zone_column",
        s"TIMESTAMP WITH TIME ZONE '2004-10-19 10:23:54$zoneString'"))

      val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "timestamp_with_time_zone_column"))
      try
        assert(rs.next())
        val calendar = new GregorianCalendar(timeZone)
        calendar.clear()
        calendar.set(Calendar.YEAR, 2004)
        calendar.set(Calendar.MONTH, Calendar.OCTOBER)
        calendar.set(Calendar.DAY_OF_MONTH, 19)
        calendar.set(Calendar.HOUR_OF_DAY, 10)
        calendar.set(Calendar.MINUTE, 23)
        calendar.set(Calendar.SECOND, 54)
        val expectedWithZone = new Timestamp(calendar.getTimeInMillis)
        assertEquals(rs.getObject("timestamp_with_time_zone_column", classOf[Timestamp]), expectedWithZone)
        assertEquals(rs.getObject(1, classOf[Timestamp]), expectedWithZone)
      finally
        rs.close()
      stmt.executeUpdate("DELETE FROM table1")
    finally
      stmt.close()

  // -------------------------------------------------------------------------
  // getCalendar
  // -------------------------------------------------------------------------

  table1Fixture.test("getCalendar") { conn =>
    val stmt = conn.createStatement()
    val rs = stmt.executeQuery(
      "select TIMESTAMP '2004-10-19 10:23:54'::timestamp as timestamp_without_time_zone_column" +
      ", TIMESTAMP '2004-10-19 10:23:54+02'::timestamp as timestamp_with_time_zone_column" +
      ", null::timestamp as null_timestamp"
    )
    try
      assert(rs.next())
      val calendar = Calendar.getInstance()
      calendar.clear()
      calendar.set(Calendar.YEAR, 2004)
      calendar.set(Calendar.MONTH, Calendar.OCTOBER)
      calendar.set(Calendar.DAY_OF_MONTH, 19)
      calendar.set(Calendar.HOUR_OF_DAY, 10)
      calendar.set(Calendar.MINUTE, 23)
      calendar.set(Calendar.SECOND, 54)
      var expected = calendar.getTimeInMillis
      assertEquals(rs.getObject("timestamp_without_time_zone_column", classOf[Calendar]).getTimeInMillis, expected)
      assertEquals(rs.getObject(1, classOf[Calendar]).getTimeInMillis, expected)
      assert(rs.getObject(3, classOf[Calendar]) == null)
      calendar.setTimeZone(TimeZone.getTimeZone("GMT+2:00"))
      expected = calendar.getTimeInMillis
      assertEquals(rs.getObject("timestamp_with_time_zone_column", classOf[Calendar]).getTimeInMillis, expected)
      assertEquals(rs.getObject(2, classOf[Calendar]).getTimeInMillis, expected)
      assert(rs.getObject(3, classOf[Calendar]) == null)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getDate
  // -------------------------------------------------------------------------

  table1Fixture.test("getDate") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "date_column", "DATE '1999-01-08'"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "date_column"))
    try
      assert(rs.next())
      val calendar = Calendar.getInstance()
      calendar.clear()
      calendar.set(Calendar.YEAR, 1999)
      calendar.set(Calendar.MONTH, Calendar.JANUARY)
      calendar.set(Calendar.DAY_OF_MONTH, 8)
      val expectedNoZone = new Date(calendar.getTimeInMillis)
      assertEquals(rs.getObject("date_column", classOf[Date]), expectedNoZone)
      assertEquals(rs.getObject(1, classOf[Date]), expectedNoZone)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getNullDate
  // -------------------------------------------------------------------------

  table1Fixture.test("getNullDate") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "date_column", "NULL"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "date_column"))
    try
      assert(rs.next())
      val date: Date = rs.getObject(1, classOf[Date])
      assert(rs.wasNull())
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getNullTimestamp
  // -------------------------------------------------------------------------

  table1Fixture.test("getNullTimestamp") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "timestamp_without_time_zone_column", "NULL"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "timestamp_without_time_zone_column"))
    try
      assert(rs.next())
      val ts: java.util.Date = rs.getObject(1, classOf[java.util.Date])
      assert(rs.wasNull())
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getTime
  // -------------------------------------------------------------------------

  table1Fixture.test("getTime") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "time_without_time_zone_column", "TIME '04:05:06'"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "time_without_time_zone_column"))
    try
      assert(rs.next())
      val calendar = Calendar.getInstance()
      calendar.clear()
      calendar.set(Calendar.YEAR, 1970)
      calendar.set(Calendar.MONTH, Calendar.JANUARY)
      calendar.set(Calendar.DAY_OF_MONTH, 1)
      calendar.set(Calendar.HOUR, 4)
      calendar.set(Calendar.MINUTE, 5)
      calendar.set(Calendar.SECOND, 6)
      val expectedNoZone = new Time(calendar.getTimeInMillis)
      assertEquals(rs.getObject("time_without_time_zone_column", classOf[Time]), expectedNoZone)
      assertEquals(rs.getObject(1, classOf[Time]), expectedNoZone)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getShort
  // -------------------------------------------------------------------------

  table1Fixture.test("getShort") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "smallint_column", "1"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "smallint_column"))
    try
      assert(rs.next())
      TestUtil.assertObjectEquals(rs.getObject("smallint_column", classOf[java.lang.Short]), java.lang.Short.valueOf(1.toShort))
      TestUtil.assertObjectEquals(rs.getObject(1, classOf[java.lang.Short]), java.lang.Short.valueOf(1.toShort))
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getShortNull
  // -------------------------------------------------------------------------

  table1Fixture.test("getShortNull") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "smallint_column", "NULL"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "smallint_column"))
    try
      assert(rs.next())
      assert(rs.getObject("smallint_column", classOf[java.lang.Short]) == null)
      assert(rs.getObject(1, classOf[java.lang.Short]) == null)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getInteger
  // -------------------------------------------------------------------------

  table1Fixture.test("getInteger") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "smallint_column, integer_column", "1, 2"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "smallint_column, integer_column"))
    try
      assert(rs.next())
      TestUtil.assertObjectEquals(rs.getObject("smallint_column", classOf[java.lang.Integer]), java.lang.Integer.valueOf(1))
      TestUtil.assertObjectEquals(rs.getObject(1, classOf[java.lang.Integer]), java.lang.Integer.valueOf(1))
      TestUtil.assertObjectEquals(rs.getObject("integer_column", classOf[java.lang.Integer]), java.lang.Integer.valueOf(2))
      TestUtil.assertObjectEquals(rs.getObject(2, classOf[java.lang.Integer]), java.lang.Integer.valueOf(2))
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getIntegerNull
  // -------------------------------------------------------------------------

  table1Fixture.test("getIntegerNull") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "smallint_column, integer_column", "NULL, NULL"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "smallint_column, integer_column"))
    try
      assert(rs.next())
      assert(rs.getObject("smallint_column", classOf[java.lang.Integer]) == null)
      assert(rs.getObject(1, classOf[java.lang.Integer]) == null)
      assert(rs.getObject("integer_column", classOf[java.lang.Integer]) == null)
      assert(rs.getObject(2, classOf[java.lang.Integer]) == null)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getBigInteger
  // -------------------------------------------------------------------------

  table1Fixture.test("getBigInteger") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "bigint_column", "2147483648"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "bigint_column"))
    try
      assert(rs.next())
      assertEquals(rs.getObject("bigint_column", classOf[BigInteger]), BigInteger.valueOf(2147483648L))
      assertEquals(rs.getObject(1, classOf[BigInteger]), BigInteger.valueOf(2147483648L))
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getLong
  // -------------------------------------------------------------------------

  table1Fixture.test("getLong") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "bigint_column", "2147483648"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "bigint_column"))
    try
      assert(rs.next())
      TestUtil.assertObjectEquals(rs.getObject("bigint_column", classOf[java.lang.Long]), java.lang.Long.valueOf(2147483648L))
      TestUtil.assertObjectEquals(rs.getObject(1, classOf[java.lang.Long]), java.lang.Long.valueOf(2147483648L))
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getLongNull
  // -------------------------------------------------------------------------

  table1Fixture.test("getLongNull") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "bigint_column", "NULL"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "bigint_column"))
    try
      assert(rs.next())
      assert(rs.getObject("bigint_column", classOf[java.lang.Long]) == null)
      assert(rs.getObject(1, classOf[java.lang.Long]) == null)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getDouble
  // -------------------------------------------------------------------------

  table1Fixture.test("getDouble") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "double_column", "1.0"))
    stmt.executeUpdate("insert into table1 (double_column) values ('-infinity'), ('+infinity')")
    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "double_column", "true", "order by double_column asc"))
    try
      assert(rs.next())
      assert(rs.getObject(1, classOf[java.lang.Double]) == java.lang.Double.NEGATIVE_INFINITY)
      assert(rs.next())
      TestUtil.assertObjectEquals(rs.getObject("double_column", classOf[java.lang.Double]), java.lang.Double.valueOf(1.0d))
      TestUtil.assertObjectEquals(rs.getObject(1, classOf[java.lang.Double]), java.lang.Double.valueOf(1.0d))
      assert(rs.next())
      assert(rs.getObject(1, classOf[java.lang.Double]) == java.lang.Double.POSITIVE_INFINITY)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getDoubleNull
  // -------------------------------------------------------------------------

  table1Fixture.test("getDoubleNull") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "double_column", "NULL"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "double_column"))
    try
      assert(rs.next())
      assert(rs.getObject("double_column", classOf[java.lang.Double]) == null)
      assert(rs.getObject(1, classOf[java.lang.Double]) == null)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getFloat
  // -------------------------------------------------------------------------

  table1Fixture.test("getFloat") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "real_column", "1.0"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "real_column"))
    try
      assert(rs.next())
      TestUtil.assertObjectEquals(rs.getObject("real_column", classOf[java.lang.Float]), java.lang.Float.valueOf(1.0f))
      TestUtil.assertObjectEquals(rs.getObject(1, classOf[java.lang.Float]), java.lang.Float.valueOf(1.0f))
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getFloatNull
  // -------------------------------------------------------------------------

  table1Fixture.test("getFloatNull") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "real_column", "NULL"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "real_column"))
    try
      assert(rs.next())
      assert(rs.getObject("real_column", classOf[java.lang.Float]) == null)
      assert(rs.getObject(1, classOf[java.lang.Float]) == null)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getSerial
  // -------------------------------------------------------------------------

  table1Fixture.test("getSerial") { conn =>
    assume(
      conn.asInstanceOf[BaseConnection].haveMinimumServerVersion(ServerVersion.v9_2),
      "smallserial requires PostgreSQL 9.2 or later"
    )

    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "smallserial_column, serial_column", "1, 2"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "smallserial_column, serial_column"))
    try
      assert(rs.next())
      TestUtil.assertObjectEquals(rs.getObject("smallserial_column", classOf[java.lang.Integer]), java.lang.Integer.valueOf(1))
      TestUtil.assertObjectEquals(rs.getObject(1, classOf[java.lang.Integer]), java.lang.Integer.valueOf(1))
      TestUtil.assertObjectEquals(rs.getObject("serial_column", classOf[java.lang.Integer]), java.lang.Integer.valueOf(2))
      TestUtil.assertObjectEquals(rs.getObject(2, classOf[java.lang.Integer]), java.lang.Integer.valueOf(2))
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getBoolean
  // -------------------------------------------------------------------------

  table1Fixture.test("getBoolean") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "boolean_column", "TRUE"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "boolean_column"))
    try
      assert(rs.next())
      assert(rs.getObject("boolean_column", classOf[java.lang.Boolean]).booleanValue())
      assert(rs.getObject(1, classOf[java.lang.Boolean]).booleanValue())
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getBooleanNull
  // -------------------------------------------------------------------------

  table1Fixture.test("getBooleanNull") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "boolean_column", "NULL"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "boolean_column"))
    try
      assert(rs.next())
      assert(rs.getObject("boolean_column", classOf[java.lang.Boolean]) == null)
      assert(rs.getObject(1, classOf[java.lang.Boolean]) == null)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getBlob
  // -------------------------------------------------------------------------

  table1Fixture.test("getBlob") { conn =>
    val stmt = conn.createStatement()
    conn.setAutoCommit(false)
    try
      val data = Array[Byte](0xDE.toByte, 0xAD.toByte, 0xBE.toByte, 0xEF.toByte)
      val insertPS = conn.prepareStatement(TestUtil.insertSQL("table1", "lob_column", "?"))
      try
        insertPS.setObject(1, new SerialBlob(data), Types.BLOB)
        insertPS.executeUpdate()
      finally
        insertPS.close()

      val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "lob_column"))
      try
        assert(rs.next())
        var blob: Blob = rs.getObject("lob_column", classOf[Blob])
        assertEquals(blob.length(), data.length.toLong)
        assert(java.util.Arrays.equals(data, blob.getBytes(1, data.length)))
        blob.free()

        blob = rs.getObject(1, classOf[Blob])
        assertEquals(blob.length(), data.length.toLong)
        assert(java.util.Arrays.equals(data, blob.getBytes(1, data.length)))
        blob.free()
      finally
        rs.close()
    finally
      conn.setAutoCommit(true)
  }

  // -------------------------------------------------------------------------
  // getBytea
  // -------------------------------------------------------------------------

  table1Fixture.test("getBytea") { conn =>
    val data = Array[Byte](0xDE.toByte, 0xAD.toByte, 0xBE.toByte, 0xEF.toByte)
    val insertPS = conn.prepareStatement(TestUtil.insertSQL("table1", "bytea_column", "?"))
    try
      insertPS.setBytes(1, data)
      insertPS.executeUpdate()
    finally
      insertPS.close()

    val stmt = conn.createStatement()
    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "bytea_column"))
    try
      assert(rs.next())
      var bytea: Array[Byte] = rs.getObject("bytea_column", classOf[Array[Byte]])
      assert(java.util.Arrays.equals(data, bytea), "bytea by label")

      bytea = rs.getObject(1, classOf[Array[Byte]])
      assert(java.util.Arrays.equals(data, bytea), "bytea by index")
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getArray
  // -------------------------------------------------------------------------

  table1Fixture.test("getArray") { conn =>
    val stmt = conn.createStatement()
    val data = Array("java", "jdbc")
    stmt.executeUpdate(TestUtil.insertSQL("table1", "array_column", "'{\"java\", \"jdbc\"}'"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "array_column"))
    try
      assert(rs.next())
      var array: SqlArray = rs.getObject("array_column", classOf[SqlArray])
      assert(java.util.Arrays.deepEquals(
        data.asInstanceOf[Array[Object]],
        array.getArray().asInstanceOf[Array[Object]]
      ))
      array.free()

      array = rs.getObject(1, classOf[SqlArray])
      assert(java.util.Arrays.deepEquals(
        data.asInstanceOf[Array[Object]],
        array.getArray().asInstanceOf[Array[Object]]
      ))
      array.free()
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getXml
  // -------------------------------------------------------------------------

  table1Fixture.test("getXml") { conn =>
    assume(
      TestUtil.haveMinimumServerVersion(conn, ServerVersion.v8_3),
      "XML column requires PostgreSQL 8.3+"
    )

    val stmt = conn.createStatement()
    val content = "<book><title>Manual</title></book>"
    stmt.executeUpdate(TestUtil.insertSQL("table1", "xml_column",
      "XMLPARSE (DOCUMENT '<?xml version=\"1.0\"?><book><title>Manual</title></book>')"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "xml_column"))
    try
      assert(rs.next())
      var sqlXml: SQLXML = rs.getObject("xml_column", classOf[SQLXML])
      assertEquals(sqlXml.getString(), content)
      sqlXml.free()

      sqlXml = rs.getObject(1, classOf[SQLXML])
      assertEquals(sqlXml.getString(), content)
      sqlXml.free()
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getMoney (pgjdbc disables it because the result depends on the server's lc_monetary; it runs here because our
  // test server uses the image's default locale)
  // -------------------------------------------------------------------------

  table1Fixture.test("getMoney") { conn =>
    val stmt = conn.createStatement()
    val expected = "12.34"
    stmt.executeUpdate(TestUtil.insertSQL("table1", "money_column", "'12.34'::float8::numeric::money"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "money_column"))
    try
      assert(rs.next())
      var money: PGmoney = rs.getObject("money_column", classOf[PGmoney])
      assert(money.getValue().endsWith(expected))

      money = rs.getObject(1, classOf[PGmoney])
      assert(money.getValue().endsWith(expected))
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getPoint
  // -------------------------------------------------------------------------

  table1Fixture.test("getPoint") { conn =>
    val stmt = conn.createStatement()
    val expected = new PGpoint(1.0d, 2.0d)
    stmt.executeUpdate(TestUtil.insertSQL("table1", "point_column", "point '(1, 2)'"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "point_column"))
    try
      assert(rs.next())
      assertEquals(rs.getObject("point_column", classOf[PGpoint]), expected)
      assertEquals(rs.getObject(1, classOf[PGpoint]), expected)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getLine
  // -------------------------------------------------------------------------

  table1Fixture.test("getLine") { conn =>
    assume(
      conn.asInstanceOf[BaseConnection].haveMinimumServerVersion(ServerVersion.v9_4),
      "only PostgreSQL 9.4 and later ship with full line support by default"
    )

    val stmt = conn.createStatement()
    val expected = new PGline(1.0d, 2.0d, 3.0d)
    stmt.executeUpdate(TestUtil.insertSQL("table1", "line_column", "line '{1, 2, 3}'"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "line_column"))
    try
      assert(rs.next())
      assertEquals(rs.getObject("line_column", classOf[PGline]), expected)
      assertEquals(rs.getObject(1, classOf[PGline]), expected)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getLineseg
  // -------------------------------------------------------------------------

  table1Fixture.test("getLineseg") { conn =>
    val stmt = conn.createStatement()
    val expected = new PGlseg(1.0d, 2.0d, 3.0d, 4.0d)
    stmt.executeUpdate(TestUtil.insertSQL("table1", "lseg_column", "lseg '[(1, 2), (3, 4)]'"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "lseg_column"))
    try
      assert(rs.next())
      assertEquals(rs.getObject("lseg_column", classOf[PGlseg]), expected)
      assertEquals(rs.getObject(1, classOf[PGlseg]), expected)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getBox
  // -------------------------------------------------------------------------

  table1Fixture.test("getBox") { conn =>
    val stmt = conn.createStatement()
    val expected = new PGbox(1.0d, 2.0d, 3.0d, 4.0d)
    stmt.executeUpdate(TestUtil.insertSQL("table1", "box_column", "box '((1, 2), (3, 4))'"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "box_column"))
    try
      assert(rs.next())
      assertEquals(rs.getObject("box_column", classOf[PGbox]), expected)
      assertEquals(rs.getObject(1, classOf[PGbox]), expected)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getPath
  // -------------------------------------------------------------------------

  table1Fixture.test("getPath") { conn =>
    val stmt = conn.createStatement()
    val expected = new PGpath(Array(new PGpoint(1.0d, 2.0d), new PGpoint(3.0d, 4.0d)), true)
    stmt.executeUpdate(TestUtil.insertSQL("table1", "path_column", "path '[(1, 2), (3, 4)]'"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "path_column"))
    try
      assert(rs.next())
      assertEquals(rs.getObject("path_column", classOf[PGpath]), expected)
      assertEquals(rs.getObject(1, classOf[PGpath]), expected)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getPolygon
  // -------------------------------------------------------------------------

  table1Fixture.test("getPolygon") { conn =>
    val stmt = conn.createStatement()
    val expected = new PGpolygon(Array(new PGpoint(1.0d, 2.0d), new PGpoint(3.0d, 4.0d)))
    stmt.executeUpdate(TestUtil.insertSQL("table1", "polygon_column", "polygon '((1, 2), (3, 4))'"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "polygon_column"))
    try
      assert(rs.next())
      assertEquals(rs.getObject("polygon_column", classOf[PGpolygon]), expected)
      assertEquals(rs.getObject(1, classOf[PGpolygon]), expected)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getCircle
  // -------------------------------------------------------------------------

  table1Fixture.test("getCircle") { conn =>
    val stmt = conn.createStatement()
    val expected = new PGcircle(1.0d, 2.0d, 3.0d)
    stmt.executeUpdate(TestUtil.insertSQL("table1", "circle_column", "circle '<(1, 2), 3>'"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "circle_column"))
    try
      assert(rs.next())
      assertEquals(rs.getObject("circle_column", classOf[PGcircle]), expected)
      assertEquals(rs.getObject(1, classOf[PGcircle]), expected)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getInterval
  // -------------------------------------------------------------------------

  table1Fixture.test("getInterval") { conn =>
    val stmt = conn.createStatement()
    val expected = new PGInterval(0, 0, 3, 4, 5, 6.0d)
    stmt.executeUpdate(TestUtil.insertSQL("table1", "interval_column", "interval '3 4:05:06'"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "interval_column"))
    try
      assert(rs.next())
      assertEquals(rs.getObject("interval_column", classOf[PGInterval]), expected)
      assertEquals(rs.getObject(1, classOf[PGInterval]), expected)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getUuid
  // -------------------------------------------------------------------------

  table1Fixture.test("getUuid") { conn =>
    assume(
      TestUtil.haveMinimumServerVersion(conn, ServerVersion.v8_3),
      "UUID requires PostgreSQL 8.3+"
    )

    val stmt = conn.createStatement()
    val expected = "a0eebc99-9c0b-4ef8-bb6d-6bb9bd380a11"
    stmt.executeUpdate(TestUtil.insertSQL("table1", "uuid_column", s"'$expected'"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "uuid_column"))
    try
      assert(rs.next())
      assertEquals(rs.getObject("uuid_column", classOf[UUID]), UUID.fromString(expected))
      assertEquals(rs.getObject(1, classOf[UUID]), UUID.fromString(expected))
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // getInetAddressNull
  // -------------------------------------------------------------------------

  table1Fixture.test("getInetAddressNull") { conn =>
    val stmt = conn.createStatement()
    stmt.executeUpdate(TestUtil.insertSQL("table1", "inet_column", "NULL"))

    val rs = stmt.executeQuery(TestUtil.selectSQL("table1", "inet_column"))
    try
      assert(rs.next())
      assert(rs.getObject("inet_column", classOf[InetAddress]) == null)
      assert(rs.getObject(1, classOf[InetAddress]) == null)
    finally
      rs.close()
  }

  // -------------------------------------------------------------------------
  // testInet helper
  // -------------------------------------------------------------------------

  private def testInet(conn: Connection, inet: String, expectedAddr: InetAddress, expectedText: String): Unit =
    val expectedObj = new PGobject()
    expectedObj.setType("inet")
    expectedObj.setValue(expectedText)
    val stmt = conn.createStatement()
    val rs = stmt.executeQuery(s"SELECT '$inet'::inet AS inet_column")
    try
      assert(rs.next())
      assertEquals(rs.getString(1), expectedText,
        "The string value of the inet should match when fetched via getString(...)")
      assertEquals(rs.getString("inet_column"), expectedText,
        "The string value of the inet should match when fetched via getString(...)")
      TestUtil.assertObjectEquals(rs.getObject(1), expectedObj,
        "The object value of the inet should match when fetched via getObject(...)")
      TestUtil.assertObjectEquals(rs.getObject("inet_column"), expectedObj,
        "The object value of the inet should match when fetched via getObject(...)")
      assertEquals(rs.getObject("inet_column", classOf[InetAddress]), expectedAddr,
        "The InetAddress value should match when fetched via getObject(..., InetAddress.class)")
      assertEquals(rs.getObject(1, classOf[InetAddress]), expectedAddr,
        "The InetAddress value should match when fetched via getObject(..., InetAddress.class)")
    finally
      rs.close()
      stmt.close()

  // -------------------------------------------------------------------------
  // getInet4Address
  // -------------------------------------------------------------------------

  table1Fixture.test("getInet4Address") { conn =>
    val inet = "192.168.100.128"
    val addr = InetAddress.getByName(inet)
    testInet(conn, inet,          addr, inet)
    testInet(conn, inet + "/16",  addr, inet + "/16")
    testInet(conn, inet + "/32",  addr, inet)
  }

  // -------------------------------------------------------------------------
  // getInet6Address
  // -------------------------------------------------------------------------

  table1Fixture.test("getInet6Address") { conn =>
    val inet = "2001:4f8:3:ba:2e0:81ff:fe22:d1f1"
    val addr = InetAddress.getByName(inet)
    testInet(conn, inet,           addr, inet)
    testInet(conn, inet + "/16",   addr, inet + "/16")
    testInet(conn, inet + "/128",  addr, inet)
  }
