/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import org.postgresql.core.BaseConnection
import org.postgresql.core.Encoding
import org.postgresql.core.Oid
import org.postgresql.util.ByteConverter
import org.postgresql.util.GT
import org.postgresql.util.PGbytea
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.lang.reflect.Array as JArray
import java.sql.SQLException
import java.sql.SQLFeatureNotSupportedException
import java.util.HashMap
import java.util.{Map as JMap}

/** Utility for using arrays in requests.
  *
  * <p>Binary format:
  *   - 4 bytes with number of dimensions
  *   - 4 bytes, boolean indicating nulls present or not
  *   - 4 bytes type oid
  *   - 8 bytes describing the length of each dimension (repeated for each
  *     dimension)
  *     - 4 bytes for length
  *     - 4 bytes for lower bound on length to check for overflow (this value
  *       can always be 0)
  *   - data in depth-first element order corresponding number and length of
  *     dimensions
  *     - 4 bytes describing length of element, 0xFFFFFFFF (-1) means null
  *     - binary representation of element (iff not null).
  * </p>
  */
object ArrayEncoding {

  trait ArrayEncoder[A <: AnyRef] {

    /** The default array type oid supported by this instance. */
    def getDefaultArrayTypeOid(): Int

    /** Creates String representation of the array. */
    def toArrayString(delim: Char, array: A): String

    /** Indicates if an array can be encoded in binary form to array oid. */
    def supportBinaryRepresentation(oid: Int): Boolean

    /** Creates binary representation of the array. */
    @throws[SQLException]
    @throws[SQLFeatureNotSupportedException]
    def toBinaryRepresentation(
        connection: BaseConnection,
        array: A,
        oid: Int
    ): Array[Byte]

    /** Append String representation of array to sb. */
    def appendArray(sb: StringBuilder, delim: Char, array: A): Unit
  }

  /** Base class to implement [[ArrayEncoder]] and provide multi-dimensional
    * support.
    */
  private abstract class AbstractArrayEncoder[A <: AnyRef](
      oid: Int,
      val arrayOid: Int
  ) extends ArrayEncoder[A] {

    /** @param arrayOid
      *   The array oid to get base oid type for.
      * @return
      *   The base oid type for the given array oid type given to
      *   [[toBinaryRepresentation]].
      */
    def getTypeOID(arrayOid: Int): Int = oid

    /** By default returns the arrayOid this instance was instantiated with. */
    override def getDefaultArrayTypeOid(): Int = arrayOid

    /** Counts the number of null elements in array. */
    def countNulls(array: A): Int = {
      var nulls = 0
      val arrayLength = JArray.getLength(array)
      var i = 0
      while (i < arrayLength) {
        if (JArray.get(array, i) == null) {
          nulls += 1
        }
        i += 1
      }
      nulls
    }

    /** Creates byte[] of just the raw data (no metadata). */
    @throws[SQLException]
    @throws[SQLFeatureNotSupportedException]
    def toSingleDimensionBinaryRepresentation(
        connection: BaseConnection,
        array: A
    ): Array[Byte]

    override def toArrayString(delim: Char, array: A): String = {
      val sb = new StringBuilder(1024)
      appendArray(sb, delim, array)
      sb.toString()
    }

    /** By default returns true if oid matches the arrayOid this instance was
      * instantiated with.
      */
    override def supportBinaryRepresentation(oid: Int): Boolean =
      oid == arrayOid
  }

  /** Base class to provide support for Number-based arrays. */
  private abstract class NumberArrayEncoder[N <: Number](
      fieldSize: Int,
      oid: Int,
      arrayOid: Int
  ) extends AbstractArrayEncoder[Array[N]](oid, arrayOid) {

    final override def countNulls(array: Array[N]): Int = {
      var count = 0
      var i = 0
      while (i < array.length) {
        if (array(i) == null) count += 1
        i += 1
      }
      count
    }

    @throws[SQLException]
    @throws[SQLFeatureNotSupportedException]
    final override def toBinaryRepresentation(
        connection: BaseConnection,
        array: Array[N],
        oid: Int
    ): Array[Byte] = {
      // Java assert (disabled by default, no -ea), not executed:
      // assert(oid == this.arrayOid)

      val nullCount = countNulls(array)
      val bytes = writeBytes(array, nullCount, 20)

      // 1 dimension
      ByteConverter.int4(bytes, 0, 1)
      // no null
      ByteConverter.int4(bytes, 4, if (nullCount == 0) 0 else 1)
      // oid
      ByteConverter.int4(bytes, 8, getTypeOID(oid))
      // length
      ByteConverter.int4(bytes, 12, array.length)
      // postgresql uses 1 base by default
      ByteConverter.int4(bytes, 16, 1)

      bytes
    }

    @throws[SQLException]
    @throws[SQLFeatureNotSupportedException]
    final override def toSingleDimensionBinaryRepresentation(
        connection: BaseConnection,
        array: Array[N]
    ): Array[Byte] = {
      val nullCount = countNulls(array)
      writeBytes(array, nullCount, 0)
    }

    private def writeBytes(
        array: Array[N],
        nullCount: Int,
        offset: Int
    ): Array[Byte] = {
      val length =
        offset + (4 * array.length) + (fieldSize * (array.length - nullCount))
      val bytes = new Array[Byte](length)

      var idx = offset
      var i = 0
      while (i < array.length) {
        if (array(i) == null) {
          ByteConverter.int4(bytes, idx, -1)
          idx += 4
        } else {
          ByteConverter.int4(bytes, idx, fieldSize)
          idx += 4
          write(array(i).nn, bytes, idx)
          idx += fieldSize
        }
        i += 1
      }

      bytes
    }

    /** Write single value (number) to bytes beginning at offset. */
    protected def write(number: N, bytes: Array[Byte], offset: Int): Unit

    final override def appendArray(
        sb: StringBuilder,
        delim: Char,
        array: Array[N]
    ): Unit = {
      sb.append('{')
      var i = 0
      while (i < array.length) {
        if (i != 0) sb.append(delim)
        if (array(i) == null) {
          sb.append('N').append('U').append('L').append('L')
        } else {
          sb.append('"')
          sb.append(array(i).nn.toString())
          sb.append('"')
        }
        i += 1
      }
      sb.append('}')
    }
  }

  /** Base support for primitive arrays. */
  private abstract class FixedSizePrimitiveArrayEncoder[A <: AnyRef](
      fieldSize: Int,
      oid: Int,
      arrayOid: Int
  ) extends AbstractArrayEncoder[A](oid, arrayOid) {

    final override def countNulls(array: A): Int = 0

    @throws[SQLException]
    @throws[SQLFeatureNotSupportedException]
    final override def toBinaryRepresentation(
        connection: BaseConnection,
        array: A,
        oid: Int
    ): Array[Byte] = {
      // Java assert (disabled by default, no -ea), not executed:
      // assert(oid == arrayOid)

      val arrayLength = JArray.getLength(array)
      val length = 20 + ((fieldSize + 4) * arrayLength)
      val bytes = new Array[Byte](length)

      // 1 dimension
      ByteConverter.int4(bytes, 0, 1)
      // no null
      ByteConverter.int4(bytes, 4, 0)
      // oid
      ByteConverter.int4(bytes, 8, getTypeOID(oid))
      // length
      ByteConverter.int4(bytes, 12, arrayLength)
      // postgresql uses 1 base by default
      ByteConverter.int4(bytes, 16, 1)

      write(array, bytes, 20)

      bytes
    }

    @throws[SQLException]
    @throws[SQLFeatureNotSupportedException]
    final override def toSingleDimensionBinaryRepresentation(
        connection: BaseConnection,
        array: A
    ): Array[Byte] = {
      val length = (fieldSize + 4) * JArray.getLength(array)
      val bytes = new Array[Byte](length)

      write(array, bytes, 0)
      bytes
    }

    /** Write the entire contents of array to bytes starting at offset without
      * metadata describing type or length.
      */
    protected def write(array: A, bytes: Array[Byte], offset: Int): Unit
  }

  private val LONG_ARRAY: AbstractArrayEncoder[Array[Long]] =
    new FixedSizePrimitiveArrayEncoder[Array[Long]](
      8,
      Oid.INT8,
      Oid.INT8_ARRAY
    ) {

      override def appendArray(
          sb: StringBuilder,
          delim: Char,
          array: Array[Long]
      ): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) sb.append(delim)
          sb.append(array(i))
          i += 1
        }
        sb.append('}')
      }

      override protected def write(
          array: Array[Long],
          bytes: Array[Byte],
          offset: Int
      ): Unit = {
        var idx = offset
        var i = 0
        while (i < array.length) {
          bytes(idx + 3) = 8
          ByteConverter.int8(bytes, idx + 4, array(i))
          idx += 12
          i += 1
        }
      }
    }

  private val LONG_OBJ_ARRAY: AbstractArrayEncoder[Array[java.lang.Long]] =
    new NumberArrayEncoder[java.lang.Long](8, Oid.INT8, Oid.INT8_ARRAY) {
      override protected def write(
          number: java.lang.Long,
          bytes: Array[Byte],
          offset: Int
      ): Unit =
        ByteConverter.int8(bytes, offset, number.longValue())
    }

  private val INT_ARRAY: AbstractArrayEncoder[Array[Int]] =
    new FixedSizePrimitiveArrayEncoder[Array[Int]](
      4,
      Oid.INT4,
      Oid.INT4_ARRAY
    ) {

      override def appendArray(
          sb: StringBuilder,
          delim: Char,
          array: Array[Int]
      ): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) sb.append(delim)
          sb.append(array(i))
          i += 1
        }
        sb.append('}')
      }

      override protected def write(
          array: Array[Int],
          bytes: Array[Byte],
          offset: Int
      ): Unit = {
        var idx = offset
        var i = 0
        while (i < array.length) {
          bytes(idx + 3) = 4
          ByteConverter.int4(bytes, idx + 4, array(i))
          idx += 8
          i += 1
        }
      }
    }

  private val INT_OBJ_ARRAY: AbstractArrayEncoder[Array[java.lang.Integer]] =
    new NumberArrayEncoder[java.lang.Integer](4, Oid.INT4, Oid.INT4_ARRAY) {
      override protected def write(
          number: java.lang.Integer,
          bytes: Array[Byte],
          offset: Int
      ): Unit =
        ByteConverter.int4(bytes, offset, number.intValue())
    }

  private val SHORT_ARRAY: AbstractArrayEncoder[Array[Short]] =
    new FixedSizePrimitiveArrayEncoder[Array[Short]](
      2,
      Oid.INT2,
      Oid.INT2_ARRAY
    ) {

      override def appendArray(
          sb: StringBuilder,
          delim: Char,
          array: Array[Short]
      ): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) sb.append(delim)
          sb.append(array(i))
          i += 1
        }
        sb.append('}')
      }

      override protected def write(
          array: Array[Short],
          bytes: Array[Byte],
          offset: Int
      ): Unit = {
        var idx = offset
        var i = 0
        while (i < array.length) {
          bytes(idx + 3) = 2
          ByteConverter.int2(bytes, idx + 4, array(i).toInt)
          idx += 6
          i += 1
        }
      }
    }

  private val SHORT_OBJ_ARRAY: AbstractArrayEncoder[Array[java.lang.Short]] =
    new NumberArrayEncoder[java.lang.Short](2, Oid.INT2, Oid.INT2_ARRAY) {
      override protected def write(
          number: java.lang.Short,
          bytes: Array[Byte],
          offset: Int
      ): Unit =
        ByteConverter.int2(bytes, offset, number.shortValue().toInt)
    }

  private val DOUBLE_ARRAY: AbstractArrayEncoder[Array[Double]] =
    new FixedSizePrimitiveArrayEncoder[Array[Double]](
      8,
      Oid.FLOAT8,
      Oid.FLOAT8_ARRAY
    ) {

      override def appendArray(
          sb: StringBuilder,
          delim: Char,
          array: Array[Double]
      ): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) sb.append(delim)
          // use quotes to account for any issues with scientific notation
          sb.append('"')
          sb.append(array(i))
          sb.append('"')
          i += 1
        }
        sb.append('}')
      }

      override protected def write(
          array: Array[Double],
          bytes: Array[Byte],
          offset: Int
      ): Unit = {
        var idx = offset
        var i = 0
        while (i < array.length) {
          bytes(idx + 3) = 8
          ByteConverter.float8(bytes, idx + 4, array(i))
          idx += 12
          i += 1
        }
      }
    }

  private val DOUBLE_OBJ_ARRAY: AbstractArrayEncoder[Array[java.lang.Double]] =
    new NumberArrayEncoder[java.lang.Double](8, Oid.FLOAT8, Oid.FLOAT8_ARRAY) {
      override protected def write(
          number: java.lang.Double,
          bytes: Array[Byte],
          offset: Int
      ): Unit =
        ByteConverter.float8(bytes, offset, number.doubleValue())
    }

  private val FLOAT_ARRAY: AbstractArrayEncoder[Array[Float]] =
    new FixedSizePrimitiveArrayEncoder[Array[Float]](
      4,
      Oid.FLOAT4,
      Oid.FLOAT4_ARRAY
    ) {

      override def appendArray(
          sb: StringBuilder,
          delim: Char,
          array: Array[Float]
      ): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) sb.append(delim)
          // use quotes to account for any issues with scientific notation
          sb.append('"')
          sb.append(array(i))
          sb.append('"')
          i += 1
        }
        sb.append('}')
      }

      override protected def write(
          array: Array[Float],
          bytes: Array[Byte],
          offset: Int
      ): Unit = {
        var idx = offset
        var i = 0
        while (i < array.length) {
          bytes(idx + 3) = 4
          ByteConverter.float4(bytes, idx + 4, array(i))
          idx += 8
          i += 1
        }
      }
    }

  private val FLOAT_OBJ_ARRAY: AbstractArrayEncoder[Array[java.lang.Float]] =
    new NumberArrayEncoder[java.lang.Float](4, Oid.FLOAT4, Oid.FLOAT4_ARRAY) {
      override protected def write(
          number: java.lang.Float,
          bytes: Array[Byte],
          offset: Int
      ): Unit =
        ByteConverter.float4(bytes, offset, number.floatValue())
    }

  private val BOOLEAN_ARRAY: AbstractArrayEncoder[Array[Boolean]] =
    new FixedSizePrimitiveArrayEncoder[Array[Boolean]](
      1,
      Oid.BOOL,
      Oid.BOOL_ARRAY
    ) {

      override def appendArray(
          sb: StringBuilder,
          delim: Char,
          array: Array[Boolean]
      ): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) sb.append(delim)
          sb.append(if (array(i)) '1' else '0')
          i += 1
        }
        sb.append('}')
      }

      override protected def write(
          array: Array[Boolean],
          bytes: Array[Byte],
          offset: Int
      ): Unit = {
        var idx = offset
        var i = 0
        while (i < array.length) {
          bytes(idx + 3) = 1
          ByteConverter.bool(bytes, idx + 4, array(i))
          idx += 5
          i += 1
        }
      }
    }

  private val BOOLEAN_OBJ_ARRAY
      : AbstractArrayEncoder[Array[java.lang.Boolean]] =
    new AbstractArrayEncoder[Array[java.lang.Boolean]](
      Oid.BOOL,
      Oid.BOOL_ARRAY
    ) {

      @throws[SQLException]
      @throws[SQLFeatureNotSupportedException]
      override def toBinaryRepresentation(
          connection: BaseConnection,
          array: Array[java.lang.Boolean],
          oid: Int
      ): Array[Byte] = {
        // Java assert (disabled by default, no -ea), not executed:
        // assert(oid == arrayOid)

        val nullCount = countNulls(array)
        val bytes = writeBytes(array, nullCount, 20)

        // 1 dimension
        ByteConverter.int4(bytes, 0, 1)
        // no null
        ByteConverter.int4(bytes, 4, if (nullCount == 0) 0 else 1)
        // oid
        ByteConverter.int4(bytes, 8, getTypeOID(oid))
        // length
        ByteConverter.int4(bytes, 12, array.length)
        // postgresql uses 1 base by default
        ByteConverter.int4(bytes, 16, 1)

        bytes
      }

      private def writeBytes(
          array: Array[java.lang.Boolean],
          nullCount: Int,
          offset: Int
      ): Array[Byte] = {
        val length = offset + (4 * array.length) + (array.length - nullCount)
        val bytes = new Array[Byte](length)

        var idx = offset
        var i = 0
        while (i < array.length) {
          if (array(i) == null) {
            ByteConverter.int4(bytes, idx, -1)
            idx += 4
          } else {
            ByteConverter.int4(bytes, idx, 1)
            idx += 4
            write(array(i).nn, bytes, idx)
            idx += 1
          }
          i += 1
        }

        bytes
      }

      private def write(
          bool: java.lang.Boolean,
          bytes: Array[Byte],
          idx: Int
      ): Unit =
        ByteConverter.bool(bytes, idx, bool.booleanValue())

      @throws[SQLException]
      @throws[SQLFeatureNotSupportedException]
      override def toSingleDimensionBinaryRepresentation(
          connection: BaseConnection,
          array: Array[java.lang.Boolean]
      ): Array[Byte] = {
        val nullCount = countNulls(array)
        writeBytes(array, nullCount, 0)
      }

      override def appendArray(
          sb: StringBuilder,
          delim: Char,
          array: Array[java.lang.Boolean]
      ): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i != 0) sb.append(delim)
          if (array(i) == null) {
            sb.append('N').append('U').append('L').append('L')
          } else {
            sb.append(if (array(i).nn.booleanValue()) '1' else '0')
          }
          i += 1
        }
        sb.append('}')
      }
    }

  private val STRING_ARRAY: AbstractArrayEncoder[Array[String]] =
    new AbstractArrayEncoder[Array[String]](Oid.VARCHAR, Oid.VARCHAR_ARRAY) {

      override def countNulls(array: Array[String]): Int = {
        var count = 0
        var i = 0
        while (i < array.length) {
          if (array(i) == null) count += 1
          i += 1
        }
        count
      }

      override def supportBinaryRepresentation(oid: Int): Boolean =
        oid == Oid.VARCHAR_ARRAY || oid == Oid.TEXT_ARRAY

      override def getTypeOID(arrayOid: Int): Int = {
        if (arrayOid == Oid.VARCHAR_ARRAY) return Oid.VARCHAR
        if (arrayOid == Oid.TEXT_ARRAY) return Oid.TEXT
        // this should not be possible based on supportBinaryRepresentation
        // returning false for all other types
        throw new IllegalStateException("Invalid array oid: " + arrayOid)
      }

      override def appendArray(
          sb: StringBuilder,
          delim: Char,
          array: Array[String]
      ): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) sb.append(delim)
          if (array(i) == null) {
            sb.append('N').append('U').append('L').append('L')
          } else {
            PgArray.escapeArrayElement(sb, array(i))
          }
          i += 1
        }
        sb.append('}')
      }

      @throws[SQLException]
      override def toBinaryRepresentation(
          connection: BaseConnection,
          array: Array[String],
          oid: Int
      ): Array[Byte] = {
        val baos = new ByteArrayOutputStream(
          Math.min(1024, (array.length * 32) + 20)
        )

        // Java assert (disabled by default, no -ea), not executed:
        // assert(supportBinaryRepresentation(oid))

        val buffer = new Array[Byte](4)

        try {
          // 1 dimension
          ByteConverter.int4(buffer, 0, 1)
          baos.write(buffer)
          // null
          ByteConverter.int4(buffer, 0, if (countNulls(array) > 0) 1 else 0)
          baos.write(buffer)
          // oid
          ByteConverter.int4(buffer, 0, getTypeOID(oid))
          baos.write(buffer)
          // length
          ByteConverter.int4(buffer, 0, array.length)
          baos.write(buffer)

          // postgresql uses 1 base by default
          ByteConverter.int4(buffer, 0, 1)
          baos.write(buffer)

          val encoding = connection.getEncoding()
          var i = 0
          while (i < array.length) {
            val string = array(i)
            if (string != null) {
              val encoded: Array[Byte] =
                try encoding.encode(string)
                catch {
                  case e: IOException =>
                    throw new PSQLException(
                      GT.tr(
                        "Unable to translate data into the desired encoding."
                      ),
                      PSQLState.DATA_ERROR,
                      e
                    )
                }
              ByteConverter.int4(buffer, 0, encoded.length)
              baos.write(buffer)
              baos.write(encoded)
            } else {
              ByteConverter.int4(buffer, 0, -1)
              baos.write(buffer)
            }
            i += 1
          }

          baos.toByteArray().nn
        } catch {
          case e: IOException =>
            // this IO exception is from writing to baos, which will never throw
            throw new java.lang.AssertionError(e)
        }
      }

      @throws[SQLException]
      @throws[SQLFeatureNotSupportedException]
      override def toSingleDimensionBinaryRepresentation(
          connection: BaseConnection,
          array: Array[String]
      ): Array[Byte] = {
        try {
          val baos = new ByteArrayOutputStream(
            Math.min(1024, (array.length * 32) + 20)
          )
          val buffer = new Array[Byte](4)
          val encoding = connection.getEncoding()
          var i = 0
          while (i < array.length) {
            val string = array(i)
            if (string != null) {
              val encoded: Array[Byte] =
                try encoding.encode(string)
                catch {
                  case e: IOException =>
                    throw new PSQLException(
                      GT.tr(
                        "Unable to translate data into the desired encoding."
                      ),
                      PSQLState.DATA_ERROR,
                      e
                    )
                }
              ByteConverter.int4(buffer, 0, encoded.length)
              baos.write(buffer)
              baos.write(encoded)
            } else {
              ByteConverter.int4(buffer, 0, -1)
              baos.write(buffer)
            }
            i += 1
          }

          baos.toByteArray().nn
        } catch {
          case e: IOException =>
            throw new java.lang.AssertionError(e)
        }
      }
    }

  private val BYTEA_ARRAY: AbstractArrayEncoder[Array[Array[Byte]]] =
    new AbstractArrayEncoder[Array[Array[Byte]]](Oid.BYTEA, Oid.BYTEA_ARRAY) {

      @throws[SQLException]
      @throws[SQLFeatureNotSupportedException]
      override def toBinaryRepresentation(
          connection: BaseConnection,
          array: Array[Array[Byte]],
          oid: Int
      ): Array[Byte] = {
        // Java assert (disabled by default, no -ea), not executed:
        // assert(oid == arrayOid)

        var length = 20
        var i = 0
        while (i < array.length) {
          length += 4
          if (array(i) != null) {
            length += array(i).length
          }
          i += 1
        }
        val bytes = new Array[Byte](length)

        // 1 dimension
        ByteConverter.int4(bytes, 0, 1)
        // no null
        ByteConverter.int4(bytes, 4, 0)
        // oid
        ByteConverter.int4(bytes, 8, getTypeOID(oid))
        // length
        ByteConverter.int4(bytes, 12, array.length)
        // postgresql uses 1 base by default
        ByteConverter.int4(bytes, 16, 1)

        write(array, bytes, 20)

        bytes
      }

      @throws[SQLException]
      @throws[SQLFeatureNotSupportedException]
      override def toSingleDimensionBinaryRepresentation(
          connection: BaseConnection,
          array: Array[Array[Byte]]
      ): Array[Byte] = {
        var length = 0
        var i = 0
        while (i < array.length) {
          length += 4
          if (array(i) != null) {
            length += array(i).length
          }
          i += 1
        }
        val bytes = new Array[Byte](length)
        write(array, bytes, 0)
        bytes
      }

      override def countNulls(array: Array[Array[Byte]]): Int = {
        var nulls = 0
        var i = 0
        while (i < array.length) {
          if (array(i) == null) nulls += 1
          i += 1
        }
        nulls
      }

      private def write(
          array: Array[Array[Byte]],
          bytes: Array[Byte],
          offset: Int
      ): Unit = {
        var idx = offset
        var i = 0
        while (i < array.length) {
          if (array(i) != null) {
            ByteConverter.int4(bytes, idx, array(i).length)
            idx += 4
            System.arraycopy(array(i), 0, bytes, idx, array(i).length)
            idx += array(i).length
          } else {
            ByteConverter.int4(bytes, idx, -1)
            idx += 4
          }
          i += 1
        }
      }

      override def appendArray(
          sb: StringBuilder,
          delim: Char,
          array: Array[Array[Byte]]
      ): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) sb.append(delim)

          if (array(i) != null) {
            sb.append("\"\\\\x")
            PGbytea.appendHexString(sb, array(i), 0, array(i).length)
            sb.append('"')
          } else {
            sb.append("NULL")
          }
          i += 1
        }
        sb.append('}')
      }
    }

  private val OBJECT_ARRAY: AbstractArrayEncoder[Array[AnyRef]] =
    new AbstractArrayEncoder[Array[AnyRef]](0, 0) {

      override def getDefaultArrayTypeOid(): Int = 0

      override def supportBinaryRepresentation(oid: Int): Boolean = false

      @throws[SQLException]
      @throws[SQLFeatureNotSupportedException]
      override def toBinaryRepresentation(
          connection: BaseConnection,
          array: Array[AnyRef],
          oid: Int
      ): Array[Byte] =
        throw new SQLFeatureNotSupportedException()

      @throws[SQLException]
      @throws[SQLFeatureNotSupportedException]
      override def toSingleDimensionBinaryRepresentation(
          connection: BaseConnection,
          array: Array[AnyRef]
      ): Array[Byte] =
        throw new SQLFeatureNotSupportedException()

      override def appendArray(
          sb: StringBuilder,
          delim: Char,
          array: Array[AnyRef]
      ): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) sb.append(delim)
          val elem = array(i)
          if (elem == null) {
            sb.append('N').append('U').append('L').append('L')
          } else if (elem.getClass().nn.isArray()) {
            if (elem.isInstanceOf[Array[Byte]]) {
              throw new UnsupportedOperationException(
                "byte[] nested inside Object[]"
              )
            }
            try {
              getArrayEncoder[AnyRef](elem)
                .asInstanceOf[ArrayEncoder[AnyRef]]
                .appendArray(sb, delim, elem)
            } catch {
              case e: PSQLException =>
                // this should never happen
                throw new IllegalStateException(e)
            }
          } else {
            PgArray.escapeArrayElement(sb, elem.toString().nn)
          }
          i += 1
        }
        sb.append('}')
      }
    }

  private val ARRAY_CLASS_TO_ENCODER
      : JMap[Class[?], AbstractArrayEncoder[? <: AnyRef]] =
    new HashMap[Class[?], AbstractArrayEncoder[? <: AnyRef]](
      (14 / 0.75).toInt + 1
    )

  locally {
    ARRAY_CLASS_TO_ENCODER.put(java.lang.Long.TYPE, LONG_ARRAY)
    ARRAY_CLASS_TO_ENCODER.put(classOf[java.lang.Long], LONG_OBJ_ARRAY)
    ARRAY_CLASS_TO_ENCODER.put(java.lang.Integer.TYPE, INT_ARRAY)
    ARRAY_CLASS_TO_ENCODER.put(classOf[java.lang.Integer], INT_OBJ_ARRAY)
    ARRAY_CLASS_TO_ENCODER.put(java.lang.Short.TYPE, SHORT_ARRAY)
    ARRAY_CLASS_TO_ENCODER.put(classOf[java.lang.Short], SHORT_OBJ_ARRAY)
    ARRAY_CLASS_TO_ENCODER.put(java.lang.Double.TYPE, DOUBLE_ARRAY)
    ARRAY_CLASS_TO_ENCODER.put(classOf[java.lang.Double], DOUBLE_OBJ_ARRAY)
    ARRAY_CLASS_TO_ENCODER.put(java.lang.Float.TYPE, FLOAT_ARRAY)
    ARRAY_CLASS_TO_ENCODER.put(classOf[java.lang.Float], FLOAT_OBJ_ARRAY)
    ARRAY_CLASS_TO_ENCODER.put(java.lang.Boolean.TYPE, BOOLEAN_ARRAY)
    ARRAY_CLASS_TO_ENCODER.put(classOf[java.lang.Boolean], BOOLEAN_OBJ_ARRAY)
    ARRAY_CLASS_TO_ENCODER.put(classOf[Array[Byte]], BYTEA_ARRAY)
    ARRAY_CLASS_TO_ENCODER.put(classOf[String], STRING_ARRAY)
  }

  /** Returns support for encoding array.
    *
    * @param array
    *   The array to encode. Must not be null.
    * @return
    *   An instance capable of encoding array as a String at minimum. Some types
    *   may support binary encoding.
    * @throws PSQLException
    *   if array is not a supported type.
    */
  @throws[PSQLException]
  def getArrayEncoder[A <: AnyRef](array: A): ArrayEncoder[A] = {
    val arrayClazz = array.getClass().nn
    var subClazz: Class[?] | Null = arrayClazz.getComponentType()
    if (subClazz == null) {
      throw new PSQLException(
        GT.tr("Invalid elements {0}", array),
        PSQLState.INVALID_PARAMETER_TYPE
      )
    }
    var support: AbstractArrayEncoder[? <: AnyRef] | Null =
      ARRAY_CLASS_TO_ENCODER.get(subClazz.nn)
    if (support != null) {
      return support.asInstanceOf[ArrayEncoder[A]]
    }
    var subSubClazz: Class[?] | Null = subClazz.nn.getComponentType()
    if (subSubClazz == null) {
      if (classOf[AnyRef].isAssignableFrom(subClazz.nn)) {
        return OBJECT_ARRAY.asInstanceOf[ArrayEncoder[A]]
      }
      throw new PSQLException(
        GT.tr("Invalid elements {0}", array),
        PSQLState.INVALID_PARAMETER_TYPE
      )
    }

    subClazz = subSubClazz
    var dimensions = 2
    while (subClazz != null) {
      support = ARRAY_CLASS_TO_ENCODER.get(subClazz.nn)
      if (support != null) {
        if (dimensions == 2) {
          return new TwoDimensionPrimitiveArrayEncoder(support.nn)
            .asInstanceOf[ArrayEncoder[A]]
        }
        return new RecursiveArrayEncoder(
          support.nn.asInstanceOf[AbstractArrayEncoder[AnyRef]],
          dimensions
        ).asInstanceOf[ArrayEncoder[A]]
      }
      subSubClazz = subClazz.nn.getComponentType()
      if (subSubClazz == null) {
        if (classOf[AnyRef].isAssignableFrom(subClazz.nn)) {
          if (dimensions == 2) {
            return new TwoDimensionPrimitiveArrayEncoder(OBJECT_ARRAY)
              .asInstanceOf[ArrayEncoder[A]]
          }
          return new RecursiveArrayEncoder(
            OBJECT_ARRAY.asInstanceOf[AbstractArrayEncoder[AnyRef]],
            dimensions
          ).asInstanceOf[ArrayEncoder[A]]
        }
      }
      dimensions += 1
      subClazz = subSubClazz
    }

    throw new PSQLException(
      GT.tr("Invalid elements {0}", array),
      PSQLState.INVALID_PARAMETER_TYPE
    )
  }

  /** Wraps an [[AbstractArrayEncoder]] implementation and provides optimized
    * support for 2 dimensions.
    */
  private final class TwoDimensionPrimitiveArrayEncoder[A <: AnyRef](
      support: AbstractArrayEncoder[A]
  ) extends ArrayEncoder[Array[A]] {

    override def getDefaultArrayTypeOid(): Int =
      support.getDefaultArrayTypeOid()

    override def toArrayString(delim: Char, array: Array[A]): String = {
      val sb = new StringBuilder(1024)
      appendArray(sb, delim, array)
      sb.toString()
    }

    override def appendArray(
        sb: StringBuilder,
        delim: Char,
        array: Array[A]
    ): Unit = {
      sb.append('{')
      var i = 0
      while (i < array.length) {
        if (i > 0) sb.append(delim)
        support.appendArray(sb, delim, array(i))
        i += 1
      }
      sb.append('}')
    }

    override def supportBinaryRepresentation(oid: Int): Boolean =
      support.supportBinaryRepresentation(oid)

    /** {@inheritDoc} 4 bytes - dimension 4 bytes - oid 4 bytes - ? 8*d bytes -
      * dimension length
      */
    @throws[SQLException]
    @throws[SQLFeatureNotSupportedException]
    override def toBinaryRepresentation(
        connection: BaseConnection,
        array: Array[A],
        oid: Int
    ): Array[Byte] = {
      val baos = new ByteArrayOutputStream(
        Math.min(1024, (array.length * 32) + 20)
      )
      val buffer = new Array[Byte](4)

      var hasNulls = false
      var i = 0
      while (!hasNulls && i < array.length) {
        if (support.countNulls(array(i)) > 0) {
          hasNulls = true
        }
        i += 1
      }

      try {
        // 2 dimension
        ByteConverter.int4(buffer, 0, 2)
        baos.write(buffer)
        // nulls
        ByteConverter.int4(buffer, 0, if (hasNulls) 1 else 0)
        baos.write(buffer)
        // oid
        ByteConverter.int4(buffer, 0, support.getTypeOID(oid))
        baos.write(buffer)

        // length
        ByteConverter.int4(buffer, 0, array.length)
        baos.write(buffer)
        // postgres defaults to 1 based lower bound
        ByteConverter.int4(buffer, 0, 1)
        baos.write(buffer)

        ByteConverter.int4(
          buffer,
          0,
          if (array.length > 0) JArray.getLength(array(0)) else 0
        )
        baos.write(buffer)

        // postgresql uses 1 base by default
        ByteConverter.int4(buffer, 0, 1)
        baos.write(buffer)

        var j = 0
        while (j < array.length) {
          baos.write(
            support.toSingleDimensionBinaryRepresentation(connection, array(j))
          )
          j += 1
        }

        baos.toByteArray().nn
      } catch {
        case e: IOException =>
          // this IO exception is from writing to baos, which will never throw
          throw new java.lang.AssertionError(e)
      }
    }
  }

  /** Wraps an [[AbstractArrayEncoder]] implementation and provides support for
    * 2 or more dimensions using recursion.
    */
  private final class RecursiveArrayEncoder(
      support: AbstractArrayEncoder[AnyRef],
      dimensions: Int
  ) extends ArrayEncoder[AnyRef] {

    // Java assert (disabled by default, no -ea), not executed:
    // assert(dimensions >= 2)

    override def getDefaultArrayTypeOid(): Int =
      support.getDefaultArrayTypeOid()

    override def toArrayString(delim: Char, array: AnyRef): String = {
      val sb = new StringBuilder(2048)
      arrayString(sb, array, delim, dimensions)
      sb.toString()
    }

    override def appendArray(
        sb: StringBuilder,
        delim: Char,
        array: AnyRef
    ): Unit =
      arrayString(sb, array, delim, dimensions)

    private def arrayString(
        sb: StringBuilder,
        array: AnyRef,
        delim: Char,
        depth: Int
    ): Unit = {
      if (depth > 1) {
        sb.append('{')
        var i = 0
        val j = JArray.getLength(array)
        while (i < j) {
          if (i > 0) sb.append(delim)
          arrayString(sb, JArray.get(array, i).nn, delim, depth - 1)
          i += 1
        }
        sb.append('}')
      } else {
        support.appendArray(sb, delim, array)
      }
    }

    override def supportBinaryRepresentation(oid: Int): Boolean =
      support.supportBinaryRepresentation(oid)

    private def hasNulls(array: AnyRef, depth: Int): Boolean = {
      if (depth > 1) {
        var i = 0
        val j = JArray.getLength(array)
        while (i < j) {
          if (hasNulls(JArray.get(array, i).nn, depth - 1)) {
            return true
          }
          i += 1
        }
        return false
      }
      support.countNulls(array) > 0
    }

    @throws[SQLException]
    @throws[SQLFeatureNotSupportedException]
    override def toBinaryRepresentation(
        connection: BaseConnection,
        array: AnyRef,
        oid: Int
    ): Array[Byte] = {
      val hasNullsFlag = hasNulls(array, dimensions)

      val baos = new ByteArrayOutputStream(1024 * dimensions)
      val buffer = new Array[Byte](4)

      try {
        // dimensions
        ByteConverter.int4(buffer, 0, dimensions)
        baos.write(buffer)
        // nulls
        ByteConverter.int4(buffer, 0, if (hasNullsFlag) 1 else 0)
        baos.write(buffer)
        // oid
        ByteConverter.int4(buffer, 0, support.getTypeOID(oid))
        baos.write(buffer)

        // length
        ByteConverter.int4(buffer, 0, JArray.getLength(array))
        baos.write(buffer)
        // postgresql uses 1 base by default
        ByteConverter.int4(buffer, 0, 1)
        baos.write(buffer)

        writeArray(connection, buffer, baos, array, dimensions, first = true)

        baos.toByteArray().nn
      } catch {
        case e: IOException =>
          throw new java.lang.AssertionError(e)
      }
    }

    @throws[IOException]
    @throws[SQLException]
    private def writeArray(
        connection: BaseConnection,
        buffer: Array[Byte],
        baos: ByteArrayOutputStream,
        array: AnyRef,
        depth: Int,
        first: Boolean
    ): Unit = {
      val length = JArray.getLength(array)

      if (first) {
        ByteConverter.int4(
          buffer,
          0,
          if (length > 0) JArray.getLength(JArray.get(array, 0).nn) else 0
        )
        baos.write(buffer)
        // postgresql uses 1 base by default
        ByteConverter.int4(buffer, 0, 1)
        baos.write(buffer)
      }

      var i = 0
      while (i < length) {
        val subArray = JArray.get(array, i).nn
        if (depth > 2) {
          writeArray(connection, buffer, baos, subArray, depth - 1, i == 0)
        } else {
          baos.write(
            support.toSingleDimensionBinaryRepresentation(connection, subArray)
          )
        }
        i += 1
      }
    }
  }
}
