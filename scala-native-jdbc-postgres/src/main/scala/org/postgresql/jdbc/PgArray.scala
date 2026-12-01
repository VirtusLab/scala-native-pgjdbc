/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.Driver
import org.postgresql.core.{BaseConnection, BaseStatement, Field, Oid, Tuple}
import org.postgresql.jdbc.ArrayDecoding.PgArrayList
import org.postgresql.jdbc2.ArrayAssistantRegistry
import org.postgresql.util.{ByteConverter, GT, PSQLException, PSQLState}

import java.sql.{Array => SQLArray, ResultSet, SQLException}
import java.util.{ArrayList, List => JList, Map => JMap}

/** Array is used collect one column of query result data.
  *
  * <p>Read a field of type Array into either a natively-typed Java array object
  * or a ResultSet. Accessor methods provide the ability to capture array
  * slices.</p>
  *
  * <p>Other than the constructor all methods are direct implementations of
  * those specified for java.sql.Array. Please refer to the javadoc for
  * java.sql.Array for detailed descriptions of the functionality and parameters
  * of the methods of this class.</p>
  *
  * @see
  *   ResultSet#getArray
  */
class PgArray private (
    /** A database connection. */
    protected[jdbc] var connection: BaseConnection | Null,
    /** The OID of this field. */
    private val oid: Int
) extends SQLArray {

  // Java: static { ArrayAssistantRegistry.register(...) } — forces the
  // companion's initializer, which performs the registration once.
  PgArray.ensureAssistantsRegistered()

  /** Field value as String. */
  protected[jdbc] var fieldString: String | Null = null

  /** Value of field as [[PgArrayList]]. Will be initialized only once within
    * [[buildArrayList]].
    */
  protected[jdbc] var arrayList: PgArrayList | Null = null

  protected[jdbc] var fieldBytes: Array[Byte] | Null = null

  private val lock = new ResourceLock()

  /** Create a new Array.
    *
    * @param connection
    *   a database connection
    * @param oid
    *   the oid of the array datatype
    * @param fieldString
    *   the array data in string form
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def this(connection: BaseConnection, oid: Int, fieldString: String | Null) = {
    this(connection: BaseConnection | Null, oid)
    this.fieldString = fieldString
  }

  /** Create a new Array.
    *
    * @param connection
    *   a database connection
    * @param oid
    *   the oid of the array datatype
    * @param fieldBytes
    *   the array data in byte form
    * @throws SQLException
    *   if something wrong happens
    */
  @throws[SQLException]
  def this(connection: BaseConnection, oid: Int, fieldBytes: Array[Byte] | Null) = {
    this(connection: BaseConnection | Null, oid)
    this.fieldBytes = fieldBytes
  }

  private def getConnection(): BaseConnection = connection.nn

  @throws[SQLException]
  override def getArray(): AnyRef = getArrayImpl(1, 0, null).asInstanceOf[AnyRef]

  @throws[SQLException]
  override def getArray(index: Long, count: Int): AnyRef =
    getArrayImpl(index, count, null).asInstanceOf[AnyRef]

  @throws[SQLException]
  def getArrayImpl(map: JMap[String, Class[?]] | Null): AnyRef =
    getArrayImpl(1, 0, map).asInstanceOf[AnyRef]

  @throws[SQLException]
  override def getArray(map: JMap[String, Class[?]] | Null): AnyRef =
    getArrayImpl(map)

  @throws[SQLException]
  override def getArray(
      index: Long,
      count: Int,
      map: JMap[String, Class[?]] | Null
  ): AnyRef =
    getArrayImpl(index, count, map).asInstanceOf[AnyRef]

  @throws[SQLException]
  def getArrayImpl(
      index: Long,
      count0: Int,
      map: JMap[String, Class[?]] | Null
  ): AnyRef | Null = {
    var count = count0

    // for now maps aren't supported.
    if (map != null && !map.isEmpty()) {
      throw Driver.notImplemented(this.getClass(), "getArrayImpl(long,int,Map)")
    }

    // array index is out of range
    if (index < 1) {
      throw new PSQLException(
        GT.tr("The array index is out of range: {0}", java.lang.Long.valueOf(index)),
        PSQLState.DATA_ERROR
      )
    }

    val fb = fieldBytes
    if (fb != null) {
      return readBinaryArray(fb, index.toInt, count)
    }

    val fs = fieldString
    if (fs == null) {
      return null
    }

    val arrayList = buildArrayList(fs)

    if (count == 0) {
      count = arrayList.size()
    }

    // array index out of range
    if ((index - 1) + count > arrayList.size()) {
      throw new PSQLException(
        GT.tr(
          "The array index is out of range: {0}, number of elements: {1}.",
          java.lang.Long.valueOf(index + count),
          java.lang.Long.valueOf(arrayList.size().toLong)
        ),
        PSQLState.DATA_ERROR
      )
    }

    buildArray(arrayList, index.toInt, count)
  }

  @throws[SQLException]
  private def readBinaryArray(
      fieldBytes: Array[Byte],
      index: Int,
      count: Int
  ): AnyRef =
    ArrayDecoding.readBinaryArray(index, count, fieldBytes, getConnection())

  @throws[SQLException]
  private def readBinaryResultSet(
      fieldBytes: Array[Byte],
      index: Int,
      count: Int
  ): ResultSet = {
    val dimensions = ByteConverter.int4(fieldBytes, 0)
    // int flags = ByteConverter.int4(fieldBytes, 4); // bit 0: 0=no-nulls, 1=has-nulls
    val elementOid = ByteConverter.int4(fieldBytes, 8)
    var pos = 12
    val dims = new Array[Int](dimensions)
    var d = 0
    while (d < dimensions) {
      dims(d) = ByteConverter.int4(fieldBytes, pos)
      pos += 4
      /* int lbound = ByteConverter.int4(fieldBytes, pos); */
      pos += 4
      d += 1
    }
    if (count > 0 && dimensions > 0) {
      dims(0) = Math.min(count, dims(0))
    }
    val rows: JList[Tuple] = new ArrayList[Tuple]()
    val fields = new Array[Field](2)

    storeValues(fieldBytes, rows, fields, elementOid, dims, pos, 0, index)

    val stat = getConnection()
      .createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY)
      .asInstanceOf[BaseStatement]
    stat.createDriverResultSet(fields, rows)
  }

  @throws[SQLException]
  private def storeValues(
      fieldBytes: Array[Byte],
      rows: JList[Tuple],
      fields: Array[Field],
      elementOid: Int,
      dims: Array[Int],
      pos0: Int,
      thisDimension: Int,
      index: Int
  ): Int = {
    var pos = pos0
    // handle an empty array
    if (dims.length == 0) {
      fields(0) = new Field("INDEX", Oid.INT4)
      fields(0).setFormat(Field.BINARY_FORMAT)
      fields(1) = new Field("VALUE", elementOid)
      fields(1).setFormat(Field.BINARY_FORMAT)
      var i = 1
      while (i < index) {
        val len = ByteConverter.int4(fieldBytes, pos)
        pos += 4
        if (len != -1) {
          pos += len
        }
        i += 1
      }
    } else if (thisDimension == dims.length - 1) {
      fields(0) = new Field("INDEX", Oid.INT4)
      fields(0).setFormat(Field.BINARY_FORMAT)
      fields(1) = new Field("VALUE", elementOid)
      fields(1).setFormat(Field.BINARY_FORMAT)
      var i = 1
      while (i < index) {
        val len = ByteConverter.int4(fieldBytes, pos)
        pos += 4
        if (len != -1) {
          pos += len
        }
        i += 1
      }
      i = 0
      while (i < dims(thisDimension)) {
        val rowData = new Array[Array[Byte] | Null](2)
        val idx = new Array[Byte](4)
        rowData(0) = idx
        ByteConverter.int4(idx, 0, i + index)
        rows.add(new Tuple(rowData))
        val len = ByteConverter.int4(fieldBytes, pos)
        pos += 4
        if (len != -1) {
          val value = new Array[Byte](len)
          rowData(1) = value
          System.arraycopy(fieldBytes, pos, value, 0, value.length)
          pos += len
        }
        i += 1
      }
    } else {
      fields(0) = new Field("INDEX", Oid.INT4)
      fields(0).setFormat(Field.BINARY_FORMAT)
      fields(1) = new Field("VALUE", oid)
      fields(1).setFormat(Field.BINARY_FORMAT)
      val nextDimension = thisDimension + 1
      val dimensionsLeft = dims.length - nextDimension
      var i = 1
      while (i < index) {
        pos = PgArray.calcRemainingDataLength(fieldBytes, dims, pos, elementOid, nextDimension)
        i += 1
      }
      i = 0
      while (i < dims(thisDimension)) {
        val rowData = new Array[Array[Byte] | Null](2)
        val idx = new Array[Byte](4)
        rowData(0) = idx
        ByteConverter.int4(idx, 0, i + index)
        rows.add(new Tuple(rowData))
        val dataEndPos =
          PgArray.calcRemainingDataLength(fieldBytes, dims, pos, elementOid, nextDimension)
        val dataLength = dataEndPos - pos
        val value = new Array[Byte](12 + 8 * dimensionsLeft + dataLength)
        rowData(1) = value
        ByteConverter.int4(value, 0, dimensionsLeft)
        System.arraycopy(fieldBytes, 4, value, 4, 8)
        System.arraycopy(fieldBytes, 12 + nextDimension * 8, value, 12, dimensionsLeft * 8)
        System.arraycopy(fieldBytes, pos, value, 12 + dimensionsLeft * 8, dataLength)
        pos = dataEndPos
        i += 1
      }
    }
    pos
  }

  /** Build [[ArrayList]] from field's string input. As a result of this method
    * [[arrayList]] is build. Method can be called many times in order to make
    * sure that array list is ready to use, however [[arrayList]] will be set
    * only once during first call.
    */
  @throws[SQLException]
  private def buildArrayList(fieldString: String): PgArrayList = {
    val ignore = lock.obtain()
    try {
      if (arrayList == null) {
        arrayList = ArrayDecoding.buildArrayList(
          fieldString,
          getConnection().getTypeInfo().getArrayDelimiter(oid)
        )
      }
      arrayList.nn
    } finally {
      ignore.close()
    }
  }

  /** Convert [[ArrayList]] to array.
    *
    * @param input
    *   list to be converted into array
    */
  @throws[SQLException]
  private def buildArray(input: PgArrayList, index: Int, count: Int): AnyRef = {
    val connection = getConnection()
    ArrayDecoding.readStringArray(
      index,
      count,
      connection.getTypeInfo().getPGArrayElement(oid),
      input,
      connection
    )
  }

  @throws[SQLException]
  override def getBaseType(): Int =
    getConnection().getTypeInfo().getSQLType(getBaseTypeName())

  @throws[SQLException]
  override def getBaseTypeName(): String = {
    val elementOID = getConnection().getTypeInfo().getPGArrayElement(oid)
    getConnection().getTypeInfo().getPGType(elementOID).asInstanceOf[String] // castNonNull: no check
  }

  @throws[SQLException]
  override def getResultSet(): ResultSet = getResultSetImpl(1, 0, null)

  @throws[SQLException]
  override def getResultSet(index: Long, count: Int): ResultSet =
    getResultSetImpl(index, count, null)

  @throws[SQLException]
  override def getResultSet(map: JMap[String, Class[?]] | Null): ResultSet =
    getResultSetImpl(map)

  @throws[SQLException]
  override def getResultSet(
      index: Long,
      count: Int,
      map: JMap[String, Class[?]] | Null
  ): ResultSet =
    getResultSetImpl(index, count, map)

  @throws[SQLException]
  def getResultSetImpl(map: JMap[String, Class[?]] | Null): ResultSet =
    getResultSetImpl(1, 0, map)

  @throws[SQLException]
  def getResultSetImpl(
      index0: Long,
      count0: Int,
      map: JMap[String, Class[?]] | Null
  ): ResultSet = {
    var index = index0
    var count = count0

    // for now maps aren't supported.
    if (map != null && !map.isEmpty()) {
      throw Driver.notImplemented(this.getClass(), "getResultSetImpl(long,int,Map)")
    }

    // array index is out of range
    if (index < 1) {
      throw new PSQLException(
        GT.tr("The array index is out of range: {0}", java.lang.Long.valueOf(index)),
        PSQLState.DATA_ERROR
      )
    }

    val fb = fieldBytes
    if (fb != null) {
      return readBinaryResultSet(fb, index.toInt, count)
    }

    val arrayList = buildArrayList(fieldString) // castNonNull: no check

    if (count == 0) {
      count = arrayList.size()
    }

    // array index out of range
    index -= 1
    if (index + count > arrayList.size()) {
      throw new PSQLException(
        GT.tr(
          "The array index is out of range: {0}, number of elements: {1}.",
          java.lang.Long.valueOf(index + count),
          java.lang.Long.valueOf(arrayList.size().toLong)
        ),
        PSQLState.DATA_ERROR
      )
    }

    val rows: JList[Tuple] = new ArrayList[Tuple]()

    val fields = new Array[Field](2)

    // one dimensional array
    if (arrayList.dimensionsCount <= 1) {
      // array element type
      val baseOid = getConnection().getTypeInfo().getPGArrayElement(oid)
      fields(0) = new Field("INDEX", Oid.INT4)
      fields(1) = new Field("VALUE", baseOid)

      var i = 0
      while (i < count) {
        val offset = index.toInt + i
        val t = new Array[Array[Byte] | Null](2)
        val v = arrayList.get(offset).asInstanceOf[String | Null]
        t(0) = getConnection().encodeString(Integer.toString(offset + 1))
        t(1) = if (v == null) null else getConnection().encodeString(v)
        rows.add(new Tuple(t))
        i += 1
      }
    } else {
      // when multi-dimensional
      fields(0) = new Field("INDEX", Oid.INT4)
      fields(1) = new Field("VALUE", oid)
      var i = 0
      while (i < count) {
        val offset = index.toInt + i
        val t = new Array[Array[Byte] | Null](2)
        val v = arrayList.get(offset)

        t(0) = getConnection().encodeString(Integer.toString(offset + 1))
        t(1) =
          if (v == null) null
          else getConnection().encodeString(toString(v.asInstanceOf[PgArrayList]))
        rows.add(new Tuple(t))
        i += 1
      }
    }

    val stat = getConnection()
      .createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY)
      .asInstanceOf[BaseStatement]
    stat.createDriverResultSet(fields, rows)
  }

  override def toString(): String = {
    val fb = fieldBytes
    if (fieldString == null && fb != null) {
      try {
        val array = readBinaryArray(fb, 1, 0)

        val arraySupport = ArrayEncoding.getArrayEncoder(array)
        // Java assert (disabled by default, no -ea), not executed:
        // assert(arraySupport != null)
        fieldString = arraySupport.toArrayString(
          connection.nn.getTypeInfo().getArrayDelimiter(oid),
          array
        )
      } catch {
        case _: SQLException =>
          fieldString = "NULL" // punt
      }
    }
    // Java returns a @Nullable String here
    fieldString.asInstanceOf[String]
  }

  /** Convert array list to PG String representation (e.g. {0,1,2}). */
  @throws[SQLException]
  private def toString(list: PgArrayList | Null): String = {
    if (list == null) {
      return "NULL"
    }

    val b = new java.lang.StringBuilder().append('{').nn

    val delim = getConnection().getTypeInfo().getArrayDelimiter(oid)

    var i = 0
    while (i < list.size()) {
      val v = list.get(i)

      if (i > 0) {
        b.append(delim)
      }

      if (v == null) {
        b.append("NULL")
      } else if (v.isInstanceOf[PgArrayList]) {
        b.append(toString(v.asInstanceOf[PgArrayList]))
      } else {
        PgArray.escapeArrayElement(b, v.asInstanceOf[String])
      }
      i += 1
    }

    b.append('}')

    b.toString()
  }

  def isBinary(): Boolean = fieldBytes != null

  def toBytes(): Array[Byte] | Null = fieldBytes

  @throws[SQLException]
  override def free(): Unit = {
    connection = null
    fieldString = null
    fieldBytes = null
    arrayList = null
  }
}

object PgArray {

  ArrayAssistantRegistry.register(Oid.UUID, new UUIDArrayAssistant())
  ArrayAssistantRegistry.register(Oid.UUID_ARRAY, new UUIDArrayAssistant())

  private def ensureAssistantsRegistered(): Unit = ()

  private def calcRemainingDataLength(
      fieldBytes: Array[Byte],
      dims: Array[Int],
      pos0: Int,
      elementOid: Int,
      thisDimension: Int
  ): Int = {
    var pos = pos0
    if (thisDimension == dims.length - 1) {
      var i = 0
      while (i < dims(thisDimension)) {
        val len = ByteConverter.int4(fieldBytes, pos)
        pos += 4
        if (len != -1) {
          pos += len
        }
        i += 1
      }
    } else {
      var i = 0
      while (i < dims(thisDimension)) {
        pos = calcRemainingDataLength(fieldBytes, dims, pos, elementOid, thisDimension + 1)
        i += 1
      }
    }
    pos
  }

  def escapeArrayElement(b: java.lang.StringBuilder, s: String): Unit = {
    b.append('"')
    var j = 0
    while (j < s.length) {
      val c = s.charAt(j)
      if (c == '"' || c == '\\') {
        b.append('\\')
      }

      b.append(c)
      j += 1
    }
    b.append('"')
  }
}
