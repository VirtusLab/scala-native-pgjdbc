/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import org.postgresql.Driver
import org.postgresql.core.BaseConnection
import org.postgresql.core.Oid
import org.postgresql.core.Parser
import org.postgresql.jdbc2.ArrayAssistant
import org.postgresql.jdbc2.ArrayAssistantRegistry
import org.postgresql.util.GT
import org.postgresql.util.PGbytea
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState

import java.io.IOException
import java.lang.reflect.Array as JArray
import java.math.{BigDecimal => JBigDecimal}
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.sql.Date
import java.sql.SQLException
import java.sql.SQLFeatureNotSupportedException
import java.sql.Time
import java.sql.Timestamp
import java.sql.Types
import java.util.ArrayList
import java.util.HashMap
import java.util.{List as JList}
import java.util.{Map as JMap}

/** Utility for decoding arrays.
  *
  * <p>See ArrayEncoding for description of the binary format of arrays.</p>
  */
object ArrayDecoding {

  /** Array list implementation specific for storing PG array elements. If
    * `dimensionsCount` is 1, the contents will be String. For all larger
    * dimensionsCount, the values will be [[PgArrayList]] instances.
    */
  final class PgArrayList extends ArrayList[AnyRef | Null] {
    var dimensionsCount: Int = 1
  }

  private trait ArrayDecoder[A <: AnyRef] {
    def createArray(size: Int): A
    def createMultiDimensionalArray(sizes: Array[Int]): Array[AnyRef | Null]
    def supportBinary(): Boolean
    @throws[SQLException]
    def populateFromBinary(
        array: A,
        index: Int,
        count: Int,
        bytes: ByteBuffer,
        connection: BaseConnection
    ): Unit
    @throws[SQLException]
    def populateFromString(
        array: A,
        strings: JList[String | Null],
        connection: BaseConnection
    ): Unit
  }

  private abstract class AbstractObjectStringArrayDecoder[A <: AnyRef](
      val baseClazz: Class[?]
  ) extends ArrayDecoder[A] {

    override def supportBinary(): Boolean = false

    override def createArray(size: Int): A =
      JArray.newInstance(baseClazz, size).asInstanceOf[A]

    override def createMultiDimensionalArray(
        sizes: Array[Int]
    ): Array[AnyRef | Null] =
      JArray.newInstance(baseClazz, sizes*).asInstanceOf[Array[AnyRef | Null]]

    @throws[SQLException]
    override def populateFromBinary(
        arr: A,
        index: Int,
        count: Int,
        bytes: ByteBuffer,
        connection: BaseConnection
    ): Unit =
      throw new SQLFeatureNotSupportedException()

    @throws[SQLException]
    override def populateFromString(
        arr: A,
        strings: JList[String | Null],
        connection: BaseConnection
    ): Unit = {
      val array = arr.asInstanceOf[Array[AnyRef | Null]]
      var i = 0
      val j = strings.size()
      while (i < j) {
        val stringVal = strings.get(i)
        array(i) =
          if (stringVal != null) parseValue(stringVal.nn, connection) else null
        i += 1
      }
    }

    @throws[SQLException]
    def parseValue(stringVal: String, connection: BaseConnection): AnyRef
  }

  private abstract class AbstractObjectArrayDecoder[A <: AnyRef](
      baseClazz: Class[?]
  ) extends AbstractObjectStringArrayDecoder[A](baseClazz) {

    override def supportBinary(): Boolean = true

    @throws[SQLException]
    override def populateFromBinary(
        arr: A,
        index: Int,
        count: Int,
        bytes: ByteBuffer,
        connection: BaseConnection
    ): Unit = {
      val array = arr.asInstanceOf[Array[AnyRef | Null]]

      // skip through to the requested index
      var i = 0
      while (i < index) {
        val length = bytes.getInt()
        if (length > 0) {
          bytes.position(bytes.position() + length)
        }
        i += 1
      }

      i = 0
      while (i < count) {
        val length = bytes.getInt()
        if (length != -1) {
          array(i) = parseValue(length, bytes, connection)
        } else {
          array(i) = null
        }
        i += 1
      }
    }

    @throws[SQLException]
    def parseValue(
        length: Int,
        bytes: ByteBuffer,
        connection: BaseConnection
    ): AnyRef
  }

  private val LONG_OBJ_ARRAY: ArrayDecoder[Array[java.lang.Long]] =
    new AbstractObjectArrayDecoder[Array[java.lang.Long]](
      classOf[java.lang.Long]
    ) {
      override def parseValue(
          length: Int,
          bytes: ByteBuffer,
          connection: BaseConnection
      ): AnyRef =
        java.lang.Long.valueOf(bytes.getLong())
      @throws[SQLException]
      override def parseValue(
          stringVal: String,
          connection: BaseConnection
      ): AnyRef =
        java.lang.Long.valueOf(PgResultSet.toLong(stringVal))
    }

  private val INT4_UNSIGNED_OBJ_ARRAY: ArrayDecoder[Array[java.lang.Long]] =
    new AbstractObjectArrayDecoder[Array[java.lang.Long]](
      classOf[java.lang.Long]
    ) {
      override def parseValue(
          length: Int,
          bytes: ByteBuffer,
          connection: BaseConnection
      ): AnyRef =
        java.lang.Long.valueOf(bytes.getInt().toLong & 0xffffffffL)
      @throws[SQLException]
      override def parseValue(
          stringVal: String,
          connection: BaseConnection
      ): AnyRef =
        java.lang.Long.valueOf(PgResultSet.toLong(stringVal))
    }

  private val INTEGER_OBJ_ARRAY: ArrayDecoder[Array[java.lang.Integer]] =
    new AbstractObjectArrayDecoder[Array[java.lang.Integer]](
      classOf[java.lang.Integer]
    ) {
      override def parseValue(
          length: Int,
          bytes: ByteBuffer,
          connection: BaseConnection
      ): AnyRef =
        java.lang.Integer.valueOf(bytes.getInt())
      @throws[SQLException]
      override def parseValue(
          stringVal: String,
          connection: BaseConnection
      ): AnyRef =
        java.lang.Integer.valueOf(PgResultSet.toInt(stringVal))
    }

  private val SHORT_OBJ_ARRAY: ArrayDecoder[Array[java.lang.Short]] =
    new AbstractObjectArrayDecoder[Array[java.lang.Short]](
      classOf[java.lang.Short]
    ) {
      override def parseValue(
          length: Int,
          bytes: ByteBuffer,
          connection: BaseConnection
      ): AnyRef =
        java.lang.Short.valueOf(bytes.getShort())
      @throws[SQLException]
      override def parseValue(
          stringVal: String,
          connection: BaseConnection
      ): AnyRef =
        java.lang.Short.valueOf(PgResultSet.toShort(stringVal))
    }

  private val DOUBLE_OBJ_ARRAY: ArrayDecoder[Array[java.lang.Double]] =
    new AbstractObjectArrayDecoder[Array[java.lang.Double]](
      classOf[java.lang.Double]
    ) {
      override def parseValue(
          length: Int,
          bytes: ByteBuffer,
          connection: BaseConnection
      ): AnyRef =
        java.lang.Double.valueOf(bytes.getDouble())
      @throws[SQLException]
      override def parseValue(
          stringVal: String,
          connection: BaseConnection
      ): AnyRef =
        java.lang.Double.valueOf(PgResultSet.toDouble(stringVal))
    }

  private val FLOAT_OBJ_ARRAY: ArrayDecoder[Array[java.lang.Float]] =
    new AbstractObjectArrayDecoder[Array[java.lang.Float]](
      classOf[java.lang.Float]
    ) {
      override def parseValue(
          length: Int,
          bytes: ByteBuffer,
          connection: BaseConnection
      ): AnyRef =
        java.lang.Float.valueOf(bytes.getFloat())
      @throws[SQLException]
      override def parseValue(
          stringVal: String,
          connection: BaseConnection
      ): AnyRef =
        java.lang.Float.valueOf(PgResultSet.toFloat(stringVal))
    }

  private val BOOLEAN_OBJ_ARRAY: ArrayDecoder[Array[java.lang.Boolean]] =
    new AbstractObjectArrayDecoder[Array[java.lang.Boolean]](
      classOf[java.lang.Boolean]
    ) {
      override def parseValue(
          length: Int,
          bytes: ByteBuffer,
          connection: BaseConnection
      ): AnyRef =
        java.lang.Boolean.valueOf(bytes.get() == 1)
      @throws[SQLException]
      override def parseValue(
          stringVal: String,
          connection: BaseConnection
      ): AnyRef =
        java.lang.Boolean.valueOf(BooleanTypeUtil.fromString(stringVal))
    }

  private val STRING_ARRAY: ArrayDecoder[Array[String]] =
    new AbstractObjectArrayDecoder[Array[String]](classOf[String]) {
      @throws[SQLException]
      override def parseValue(
          length: Int,
          bytes: ByteBuffer,
          connection: BaseConnection
      ): AnyRef = {
        // Java assert (disabled by default, no -ea), not executed:
        // assert(bytes.hasArray())
        val byteArray = bytes.array().nn
        val offset = bytes.arrayOffset() + bytes.position()
        val v: String =
          try {
            connection.getEncoding().decode(byteArray, offset, length)
          } catch {
            case e: IOException =>
              throw new PSQLException(
                GT.tr(
                  "Invalid character data was found.  This is most likely caused by stored data containing characters that are invalid for the character set the database was created in.  The most common example of this is storing 8bit data in a SQL_ASCII database."
                ),
                PSQLState.DATA_ERROR,
                e
              )
          }
        bytes.position(bytes.position() + length)
        v
      }

      @throws[SQLException]
      override def parseValue(
          stringVal: String,
          connection: BaseConnection
      ): AnyRef = stringVal
    }

  private val BYTE_ARRAY_ARRAY: ArrayDecoder[Array[Array[Byte]]] =
    new AbstractObjectArrayDecoder[Array[Array[Byte]]](classOf[Array[Byte]]) {
      @throws[SQLException]
      override def parseValue(
          length: Int,
          bytes: ByteBuffer,
          connection: BaseConnection
      ): AnyRef = {
        val array = new Array[Byte](length)
        bytes.get(array)
        array
      }

      @throws[SQLException]
      override def parseValue(
          stringVal: String,
          connection: BaseConnection
      ): AnyRef =
        PGbytea.toBytes(stringVal.getBytes(StandardCharsets.US_ASCII).nn).nn
    }

  private val BIG_DECIMAL_STRING_DECODER: ArrayDecoder[Array[JBigDecimal]] =
    new AbstractObjectStringArrayDecoder[Array[JBigDecimal]](
      classOf[JBigDecimal]
    ) {
      @throws[SQLException]
      override def parseValue(
          stringVal: String,
          connection: BaseConnection
      ): AnyRef =
        PgResultSet.toBigDecimal(stringVal).nn
    }

  private val STRING_ONLY_DECODER: ArrayDecoder[Array[String]] =
    new AbstractObjectStringArrayDecoder[Array[String]](classOf[String]) {
      @throws[SQLException]
      override def parseValue(
          stringVal: String,
          connection: BaseConnection
      ): AnyRef = stringVal
    }

  private val DATE_DECODER: ArrayDecoder[Array[Date]] =
    new AbstractObjectStringArrayDecoder[Array[Date]](classOf[Date]) {
      @throws[SQLException]
      override def parseValue(
          stringVal: String,
          connection: BaseConnection
      ): AnyRef =
        connection.getTimestampUtils().toDate(null, stringVal).nn
    }

  private val TIME_DECODER: ArrayDecoder[Array[Time]] =
    new AbstractObjectStringArrayDecoder[Array[Time]](classOf[Time]) {
      @throws[SQLException]
      override def parseValue(
          stringVal: String,
          connection: BaseConnection
      ): AnyRef =
        connection.getTimestampUtils().toTime(null, stringVal).nn
    }

  private val TIMESTAMP_DECODER: ArrayDecoder[Array[Timestamp]] =
    new AbstractObjectStringArrayDecoder[Array[Timestamp]](classOf[Timestamp]) {
      @throws[SQLException]
      override def parseValue(
          stringVal: String,
          connection: BaseConnection
      ): AnyRef =
        connection.getTimestampUtils().toTimestamp(null, stringVal).nn
    }

  /** Maps from base type oid to [[ArrayDecoder]] capable of processing entries.
    */
  private val OID_TO_DECODER: JMap[Integer, ArrayDecoder[? <: AnyRef]] =
    new HashMap[Integer, ArrayDecoder[? <: AnyRef]]((21 / 0.75).toInt + 1)

  locally {
    OID_TO_DECODER.put(Integer.valueOf(Oid.OID), INT4_UNSIGNED_OBJ_ARRAY)
    OID_TO_DECODER.put(Integer.valueOf(Oid.INT8), LONG_OBJ_ARRAY)
    OID_TO_DECODER.put(Integer.valueOf(Oid.INT4), INTEGER_OBJ_ARRAY)
    OID_TO_DECODER.put(Integer.valueOf(Oid.INT2), SHORT_OBJ_ARRAY)
    OID_TO_DECODER.put(Integer.valueOf(Oid.MONEY), DOUBLE_OBJ_ARRAY)
    OID_TO_DECODER.put(Integer.valueOf(Oid.FLOAT8), DOUBLE_OBJ_ARRAY)
    OID_TO_DECODER.put(Integer.valueOf(Oid.FLOAT4), FLOAT_OBJ_ARRAY)
    OID_TO_DECODER.put(Integer.valueOf(Oid.TEXT), STRING_ARRAY)
    OID_TO_DECODER.put(Integer.valueOf(Oid.VARCHAR), STRING_ARRAY)
    // 42.2.x decodes jsonb array as String rather than PGobject
    OID_TO_DECODER.put(Integer.valueOf(Oid.JSONB), STRING_ONLY_DECODER)
    OID_TO_DECODER.put(Integer.valueOf(Oid.BIT), BOOLEAN_OBJ_ARRAY)
    OID_TO_DECODER.put(Integer.valueOf(Oid.BOOL), BOOLEAN_OBJ_ARRAY)
    OID_TO_DECODER.put(Integer.valueOf(Oid.BYTEA), BYTE_ARRAY_ARRAY)
    OID_TO_DECODER.put(Integer.valueOf(Oid.NUMERIC), BIG_DECIMAL_STRING_DECODER)
    OID_TO_DECODER.put(Integer.valueOf(Oid.BPCHAR), STRING_ONLY_DECODER)
    OID_TO_DECODER.put(Integer.valueOf(Oid.CHAR), STRING_ONLY_DECODER)
    OID_TO_DECODER.put(Integer.valueOf(Oid.JSON), STRING_ONLY_DECODER)
    OID_TO_DECODER.put(Integer.valueOf(Oid.DATE), DATE_DECODER)
    OID_TO_DECODER.put(Integer.valueOf(Oid.TIME), TIME_DECODER)
    OID_TO_DECODER.put(Integer.valueOf(Oid.TIMETZ), TIME_DECODER)
    OID_TO_DECODER.put(Integer.valueOf(Oid.TIMESTAMP), TIMESTAMP_DECODER)
    OID_TO_DECODER.put(Integer.valueOf(Oid.TIMESTAMPTZ), TIMESTAMP_DECODER)
  }

  private final class ArrayAssistantObjectArrayDecoder(
      arrayAssistant: ArrayAssistant
  ) extends AbstractObjectArrayDecoder[Array[AnyRef]](
        arrayAssistant.baseType()
      ) {

    @throws[SQLException]
    override def parseValue(
        length: Int,
        bytes: ByteBuffer,
        connection: BaseConnection
    ): AnyRef = {
      // Java assert (disabled by default, no -ea), not executed:
      // assert(bytes.hasArray())
      val byteArray = bytes.array().nn
      val offset = bytes.arrayOffset() + bytes.position()
      val v = arrayAssistant.buildElement(byteArray, offset, length)
      bytes.position(bytes.position() + length)
      v
    }

    @throws[SQLException]
    override def parseValue(
        stringVal: String,
        connection: BaseConnection
    ): AnyRef =
      arrayAssistant.buildElement(stringVal)
  }

  private final class MappedTypeObjectArrayDecoder(typeName: String)
      extends AbstractObjectArrayDecoder[Array[AnyRef]](classOf[AnyRef]) {

    @throws[SQLException]
    override def parseValue(
        length: Int,
        bytes: ByteBuffer,
        connection: BaseConnection
    ): AnyRef = {
      val copy = new Array[Byte](length)
      bytes.get(copy)
      connection.getObject(typeName, null, copy)
    }

    @throws[SQLException]
    override def parseValue(
        stringVal: String,
        connection: BaseConnection
    ): AnyRef =
      connection.getObject(typeName, stringVal, null)
  }

  @throws[SQLException]
  private def getDecoder(
      oid: Int,
      connection: BaseConnection
  ): ArrayDecoder[AnyRef] = {
    val key = Integer.valueOf(oid)
    val decoder = OID_TO_DECODER.get(key)
    if (decoder != null) {
      return decoder.asInstanceOf[ArrayDecoder[AnyRef]]
    }

    val assistant = ArrayAssistantRegistry.getAssistant(oid)

    if (assistant != null) {
      return new ArrayAssistantObjectArrayDecoder(assistant.nn)
        .asInstanceOf[ArrayDecoder[AnyRef]]
    }

    val typeName = connection.getTypeInfo().getPGType(oid)
    if (typeName == null) {
      throw Driver.notImplemented(classOf[PgArray], "readArray(data,oid)")
    }

    // 42.2.x should return enums as strings
    val `type` = connection.getTypeInfo().getSQLType(typeName.nn)
    if (`type` == Types.CHAR || `type` == Types.VARCHAR) {
      return STRING_ONLY_DECODER.asInstanceOf[ArrayDecoder[AnyRef]]
    }
    new MappedTypeObjectArrayDecoder(typeName.nn)
      .asInstanceOf[ArrayDecoder[AnyRef]]
  }

  /** Reads binary representation of array into object model.
    *
    * @param index
    *   1 based index of where to start on outermost array.
    * @param count
    *   The number of items to return from outermost array (beginning at
    *   `index`).
    * @param bytes
    *   The binary representation of the array.
    * @param connection
    *   The connection the `bytes` were retrieved from.
    * @return
    *   The parsed array.
    */
  @throws[SQLException]
  def readBinaryArray(
      index: Int,
      count: Int,
      bytes: Array[Byte],
      connection: BaseConnection
  ): AnyRef = {
    val buffer = ByteBuffer.wrap(bytes).nn
    buffer.order(ByteOrder.BIG_ENDIAN)
    val dimensions = buffer.getInt()
    val _hasNulls = buffer.getInt() != 0
    val elementOid = buffer.getInt()

    val decoder = getDecoder(elementOid, connection)

    if (!decoder.supportBinary()) {
      throw Driver.notImplemented(classOf[PgArray], "readBinaryArray(data,oid)")
    }

    if (dimensions == 0) {
      return decoder.createArray(0)
    }

    val adjustedSkipIndex = if (index > 0) index - 1 else 0

    // optimize for single dimension array
    if (dimensions == 1) {
      var length = buffer.getInt()
      buffer.position(buffer.position() + 4)
      if (count > 0) {
        length = Math.min(length, count)
      }
      val array = decoder.createArray(length)
      decoder.populateFromBinary(
        array,
        adjustedSkipIndex,
        length,
        buffer,
        connection
      )
      return array
    }

    val dimensionLengths = new Array[Int](dimensions)
    var i = 0
    while (i < dimensions) {
      dimensionLengths(i) = buffer.getInt()
      buffer.position(buffer.position() + 4)
      i += 1
    }

    if (count > 0) {
      dimensionLengths(0) = Math.min(count, dimensionLengths(0))
    }

    val array = decoder.createMultiDimensionalArray(dimensionLengths)

    // TODO: in certain circumstances (no nulls, fixed size data types) if
    // adjustedSkipIndex is > 0, we could advance through the buffer rather
    // than parse our way through throwing away the results
    storeValues(
      array,
      decoder,
      buffer,
      adjustedSkipIndex,
      dimensionLengths,
      0,
      connection
    )

    array
  }

  @throws[SQLException]
  private def storeValues(
      array: Array[AnyRef | Null],
      decoder: ArrayDecoder[AnyRef],
      bytes: ByteBuffer,
      skip: Int,
      dimensionLengths: Array[Int],
      dim: Int,
      connection: BaseConnection
  ): Unit = {
    // Java assert (disabled by default, no -ea), not executed:
    // assert(dim <= dimensionLengths.length - 2)

    var i = 0
    while (i < skip) {
      if (dim == dimensionLengths.length - 2) {
        decoder.populateFromBinary(
          array(0).nn,
          0,
          dimensionLengths(dim + 1),
          bytes,
          connection
        )
      } else {
        storeValues(
          array(0).asInstanceOf[Array[AnyRef | Null]],
          decoder,
          bytes,
          0,
          dimensionLengths,
          dim + 1,
          connection
        )
      }
      i += 1
    }

    i = 0
    while (i < dimensionLengths(dim)) {
      if (dim == dimensionLengths.length - 2) {
        decoder.populateFromBinary(
          array(i).nn,
          0,
          dimensionLengths(dim + 1),
          bytes,
          connection
        )
      } else {
        storeValues(
          array(i).asInstanceOf[Array[AnyRef | Null]],
          decoder,
          bytes,
          0,
          dimensionLengths,
          dim + 1,
          connection
        )
      }
      i += 1
    }
  }

  /** Parses the string representation of an array into a [[PgArrayList]].
    *
    * @param fieldString
    *   The array value to parse.
    * @param delim
    *   The delimiter character appropriate for the data type.
    * @return
    *   A [[PgArrayList]] representing the parsed `fieldString`.
    */
  def buildArrayList(fieldString: String | Null, delim: Char): PgArrayList = {
    val arrayList = new PgArrayList()

    if (fieldString == null) {
      return arrayList
    }

    val chars = fieldString.nn.toCharArray().nn
    var buffer: StringBuilder | Null = null
    var insideString = false

    // needed for checking if NULL value occurred
    var wasInsideString = false

    // array dimension arrays
    val dims = new ArrayList[PgArrayList]()

    // currently processed array
    var curArray: PgArrayList = arrayList

    // Starting with 8.0 non-standard (beginning index isn't 1) bounds the
    // dimensions are returned in the data formatted like so "[0:3]={0,1,2,3,4}".
    // Older versions simply do not return the bounds.
    var startOffset = 0
    if (chars(0) == '[') {
      while (chars(startOffset) != '=') {
        startOffset += 1
      }
      startOffset += 1 // skip =
    }

    var i = startOffset
    while (i < chars.length) {
      val c = chars(i)
      // escape character that we need to skip
      if (c == '\\') {
        i += 1
      } else if (!insideString && c == '{') {
        // subarray start
        if (dims.isEmpty()) {
          dims.add(arrayList)
        } else {
          val a = new PgArrayList()
          val p = dims.get(dims.size() - 1).nn
          p.add(a)
          dims.add(a)
        }
        curArray = dims.get(dims.size() - 1).nn

        // number of dimensions
        var t = i + 1
        var done = false
        while (t < chars.length && !done) {
          val c2 = chars(t)
          if (c2 == '{') {
            curArray.dimensionsCount += 1
            t += 1
          } else if (!Character.isWhitespace(c2)) {
            done = true
          } else {
            t += 1
          }
        }

        buffer = new StringBuilder()
      } else if (c == '"') {
        // quoted element
        insideString = !insideString
        wasInsideString = true
      } else if (!insideString && Parser.isArrayWhiteSpace(c)) {
        // white space - skip
      } else if (
        (!insideString && (c == delim || c == '}')) || i == chars.length - 1
      ) {
        // array end or element end
        // when character that is a part of array element
        if (c != '"' && c != '}' && c != delim && buffer != null) {
          buffer.nn.append(c)
        }

        val b: String | Null =
          if (buffer == null) null else buffer.nn.toString()

        // add element to current array
        if (b != null && (!b.nn.isEmpty || wasInsideString)) {
          curArray.add(
            if (!wasInsideString && "NULL".equals(b)) null else b
          )
        }

        wasInsideString = false
        buffer = new StringBuilder()

        // when end of an array
        if (c == '}') {
          dims.remove(dims.size() - 1)

          // when multi-dimension
          if (!dims.isEmpty()) {
            curArray = dims.get(dims.size() - 1).nn
          }

          buffer = null
        }
      } else if (buffer != null) {
        buffer.nn.append(c)
      }

      i += 1
    }

    arrayList
  }

  /** Reads String representation of array into object model.
    *
    * @param index
    *   1 based index of where to start on outermost array.
    * @param count
    *   The number of items to return from outermost array (beginning at
    *   `index`).
    * @param oid
    *   The oid of the base type of the array.
    * @param list
    *   The processed string representation of an array.
    * @param connection
    *   The connection the `bytes` were retrieved from.
    * @return
    *   The parsed array.
    */
  @throws[SQLException]
  def readStringArray(
      index: Int,
      count: Int,
      oid: Int,
      list: PgArrayList,
      connection: BaseConnection
  ): AnyRef = {

    val decoder = getDecoder(oid, connection)

    val dims = list.dimensionsCount

    if (dims == 0) {
      return decoder.createArray(0)
    }

    var sublist = false

    var adjustedSkipIndex = 0
    if (index > 1) {
      sublist = true
      adjustedSkipIndex = index - 1
    }

    var adjustedCount = list.size()
    if (count > 0 && count != adjustedCount) {
      sublist = true
      adjustedCount = Math.min(adjustedCount, count)
    }

    val adjustedList: JList[AnyRef | Null] =
      if (sublist)
        list.subList(adjustedSkipIndex, adjustedSkipIndex + adjustedCount).nn
      else list

    if (dims == 1) {
      var length = adjustedList.size()
      if (count > 0) {
        length = Math.min(length, count)
      }
      val array = decoder.createArray(length)
      decoder.populateFromString(
        array,
        adjustedList.asInstanceOf[JList[String | Null]],
        connection
      )
      return array
    }

    // dimensions length array (to be used with
    // java.lang.reflect.Array.newInstance(Class<?>, int[]))
    val dimensionLengths = new Array[Int](dims)
    dimensionLengths(0) = adjustedCount
    var tmpList = adjustedList.get(0).asInstanceOf[JList[AnyRef | Null]]
    var i = 1
    while (i < dims) {
      dimensionLengths(i) = tmpList.size()
      if (i != dims - 1) {
        tmpList = tmpList.get(0).asInstanceOf[JList[AnyRef | Null]]
      }
      i += 1
    }

    val array = decoder.createMultiDimensionalArray(dimensionLengths)
    storeStringValues(
      array,
      decoder,
      adjustedList,
      dimensionLengths,
      0,
      connection
    )

    array
  }

  @throws[SQLException]
  private def storeStringValues(
      array: Array[AnyRef | Null],
      decoder: ArrayDecoder[AnyRef],
      list: JList[AnyRef | Null],
      dimensionLengths: Array[Int],
      dim: Int,
      connection: BaseConnection
  ): Unit = {
    // Java assert (disabled by default, no -ea), not executed:
    // assert(dim <= dimensionLengths.length - 2)

    var i = 0
    while (i < dimensionLengths(dim)) {
      val element = list.get(i).nn
      if (dim == dimensionLengths.length - 2) {
        decoder.populateFromString(
          array(i).nn,
          element.asInstanceOf[JList[String | Null]],
          connection
        )
      } else {
        storeStringValues(
          array(i).asInstanceOf[Array[AnyRef | Null]],
          decoder,
          element.asInstanceOf[JList[AnyRef | Null]],
          dimensionLengths,
          dim + 1,
          connection
        )
      }
      i += 1
    }
  }
}
