/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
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
import java.lang.StringBuilder
import java.lang.reflect.{Array => JArray}
import java.sql.SQLException
import java.sql.SQLFeatureNotSupportedException
import java.util.HashMap
import java.util.{Map => JMap}

/** Utility for using arrays in requests.
  *
  * <p> Binary format: <ul> <li>4 bytes with number of dimensions</li> <li>4 bytes, boolean indicating
  * nulls present or not</li> <li>4 bytes type oid</li> <li>8 bytes describing the length of each
  * dimension (repeated for each dimension)</li> <ul> <li>4 bytes for length</li> <li>4 bytes for
  * lower bound on length to check for overflow (it appears this value can always be 0)</li> </ul>
  * <li>data in depth first element order corresponding number and length of dimensions</li> <ul>
  * <li>4 bytes describing length of element, {@code 0xFFFFFFFF} ({@code -1}) means {@code null}</li>
  * <li>binary representation of element (iff not {@code null}). </ul> </ul> </p>
  *
  * @author
  *   Brett Okken
  */
private[jdbc] object ArrayEncoding {

  trait ArrayEncoder[A <: AnyRef] {

    /** The default array type oid supported by this instance.
      *
      * @return
      *   The default array type oid supported by this instance.
      */
    def getDefaultArrayTypeOid(): Int

    /** Creates {@code String} representation of the <i>array</i>.
      *
      * @param delim
      *   The character to use to delimit between elements.
      * @param array
      *   The array to represent as a {@code String}.
      * @return
      *   {@code String} representation of the <i>array</i>.
      */
    def toArrayString(delim: Char, array: A): String

    /** Indicates if an array can be encoded in binary form to array <i>oid</i>.
      *
      * @param oid
      *   The array oid to see check for binary support.
      * @return
      *   Indication of whether {@link #toBinaryRepresentation(BaseConnection, Object, int)} is
      *   supported for <i>oid</i>.
      */
    def supportBinaryRepresentation(oid: Int): Boolean

    /** Creates binary representation of the <i>array</i>.
      *
      * @param connection
      *   The connection the binary representation will be used on. Attributes from the connection
      *   might impact how values are translated to binary.
      * @param array
      *   The array to binary encode. Must not be {@code null}, but may contain {@code null}
      *   elements.
      * @param oid
      *   The array type oid to use. Calls to {@link #supportBinaryRepresentation(int)} must have
      *   returned {@code true}.
      * @return
      *   The binary representation of <i>array</i>.
      * @throws SQLFeatureNotSupportedException
      *   If {@link #supportBinaryRepresentation(int)} is false for <i>oid</i>.
      */
    @throws[SQLException]
    @throws[SQLFeatureNotSupportedException]
    def toBinaryRepresentation(connection: BaseConnection, array: A, oid: Int): Array[Byte]

    /** Append {@code String} representation of <i>array</i> to <i>sb</i>.
      *
      * @param sb
      *   The {@link StringBuilder} to append to.
      * @param delim
      *   The delimiter between elements.
      * @param array
      *   The array to represent. Will not be {@code null}, but may contain {@code null} elements.
      */
    def appendArray(sb: StringBuilder, delim: Char, array: A): Unit
  }

  /** Base class to implement {@link ArrayEncoding.ArrayEncoder} and provide multi-dimensional
    * support.
    *
    * @tparam A
    *   Base array type supported.
    */
  private abstract class AbstractArrayEncoder[A <: AnyRef](
      /** The default/primary base oid type. */
      private val oid: Int,
      /** The default/primary array oid type. */
      private[jdbc] val arrayOid: Int
  ) extends ArrayEncoder[A] {

    /** @param arrayOid
      *   The array oid to get base oid type for.
      * @return
      *   The base oid type for the given array oid type given to {@link
      *   #toBinaryRepresentation(BaseConnection, Object, int)}.
      */
    private[jdbc] def getTypeOID(@annotation.unused arrayOid: Int): Int = {
      oid
    }

    /** By default returns the <i>arrayOid</i> this instance was instantiated with.
      */
    override def getDefaultArrayTypeOid(): Int = {
      arrayOid
    }

    /** Counts the number of {@code null} elements in <i>array</i>.
      *
      * @param array
      *   The array to count {@code null} elements in.
      * @return
      *   The number of {@code null} elements in <i>array</i>.
      */
    private[jdbc] def countNulls(array: A): Int = {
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

    /** Creates {@code byte[]} of just the raw data (no metadata).
      *
      * @param connection
      *   The connection the binary representation will be used on.
      * @param array
      *   The array to create binary representation of. Will not be {@code null}, but may contain
      *   {@code null} elements.
      * @return
      *   {@code byte[]} of just the raw data (no metadata).
      * @throws SQLFeatureNotSupportedException
      *   If {@link #supportBinaryRepresentation(int)} is false for <i>oid</i>.
      */
    @throws[SQLException]
    @throws[SQLFeatureNotSupportedException]
    private[jdbc] def toSingleDimensionBinaryRepresentation(connection: BaseConnection, array: A): Array[Byte]

    /** {@inheritDoc}
      */
    override def toArrayString(delim: Char, array: A): String = {
      val sb = new StringBuilder(1024)
      appendArray(sb, delim, array)
      sb.toString()
    }

    /** By default returns {@code true} if <i>oid</i> matches the <i>arrayOid</i> this instance was
      * instantiated with.
      */
    override def supportBinaryRepresentation(oid: Int): Boolean = {
      oid == arrayOid
    }
  }

  /** Base class to provide support for {@code Number} based arrays.
    *
    * @tparam N
    *   The base type of array.
    */
  private abstract class NumberArrayEncoder[N <: Number](
      /** The fixed size to represent each value in binary. */
      private val fieldSize: Int,
      /** The base type oid. */
      oid: Int,
      /** The array type oid. */
      arrayOid: Int
  ) extends AbstractArrayEncoder[Array[N]](oid, arrayOid) {

    /** {@inheritDoc}
      */
    final override private[jdbc] def countNulls(array: Array[N]): Int = {
      var count = 0
      var i = 0
      while (i < array.length) {
        if (array(i) == null) {
          count += 1
        }
        i += 1
      }
      count
    }

    /** {@inheritDoc}
      */
    @throws[SQLException]
    @throws[SQLFeatureNotSupportedException]
    final override def toBinaryRepresentation(connection: BaseConnection, array: Array[N], oid: Int): Array[Byte] = {
      // Java assert (disabled by default, no -ea), not executed: oid == this.arrayOid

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

    /** {@inheritDoc}
      */
    @throws[SQLException]
    @throws[SQLFeatureNotSupportedException]
    final override private[jdbc] def toSingleDimensionBinaryRepresentation(
        connection: BaseConnection,
        array: Array[N]
    ): Array[Byte] = {

      val nullCount = countNulls(array)

      writeBytes(array, nullCount, 0)
    }

    private def writeBytes(array: Array[N], nullCount: Int, offset: Int): Array[Byte] = {
      val length = offset + (4 * array.length) + (fieldSize * (array.length - nullCount))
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
          write(array(i), bytes, idx)
          idx += fieldSize
        }
        i += 1
      }

      bytes
    }

    /** Write single value (<i>number</i>) to <i>bytes</i> beginning at <i>offset</i>.
      *
      * @param number
      *   The value to write to <i>bytes</i>. This will never be {@code null}.
      * @param bytes
      *   The {@code byte[]} to write to.
      * @param offset
      *   The offset into <i>bytes</i> to write the <i>number</i> value.
      */
    protected[jdbc] def write(number: N, bytes: Array[Byte], offset: Int): Unit

    /** {@inheritDoc}
      */
    final override def appendArray(sb: StringBuilder, delim: Char, array: Array[N]): Unit = {
      sb.append('{')
      var i = 0
      while (i < array.length) {
        if (i != 0) {
          sb.append(delim)
        }
        if (array(i) == null) {
          sb.append('N').append('U').append('L').append('L')
        } else {
          sb.append('"')
          sb.append(array(i).toString())
          sb.append('"')
        }
        i += 1
      }
      sb.append('}')
    }
  }

  /** Base support for primitive arrays.
    *
    * @tparam A
    *   The primitive array to support.
    */
  private abstract class FixedSizePrimitiveArrayEncoder[A <: AnyRef](
      private val fieldSize: Int,
      oid: Int,
      arrayOid: Int
  ) extends AbstractArrayEncoder[A](oid, arrayOid) {

    /** {@inheritDoc}
      *
      * <p> Always returns {@code 0}. </p>
      */
    final override private[jdbc] def countNulls(array: A): Int = {
      0
    }

    /** {@inheritDoc}
      */
    @throws[SQLException]
    @throws[SQLFeatureNotSupportedException]
    final override def toBinaryRepresentation(connection: BaseConnection, array: A, oid: Int): Array[Byte] = {
      // Java assert (disabled by default, no -ea), not executed: oid == arrayOid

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

    /** {@inheritDoc}
      */
    @throws[SQLException]
    @throws[SQLFeatureNotSupportedException]
    final override private[jdbc] def toSingleDimensionBinaryRepresentation(
        connection: BaseConnection,
        array: A
    ): Array[Byte] = {
      val length = (fieldSize + 4) * JArray.getLength(array)
      val bytes = new Array[Byte](length)

      write(array, bytes, 0)
      bytes
    }

    /** Write the entire contents of <i>array</i> to <i>bytes</i> starting at <i>offset</i> without
      * metadata describing type or length.
      *
      * @param array
      *   The array to write.
      * @param bytes
      *   The {@code byte[]} to write to.
      * @param offset
      *   The offset into <i>bytes</i> to start writing.
      */
    protected[jdbc] def write(array: A, bytes: Array[Byte], offset: Int): Unit
  }

  private val LONG_ARRAY: AbstractArrayEncoder[Array[Long]] =
    new FixedSizePrimitiveArrayEncoder[Array[Long]](8, Oid.INT8, Oid.INT8_ARRAY) {

      /** {@inheritDoc}
        */
      override def appendArray(sb: StringBuilder, delim: Char, array: Array[Long]): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) {
            sb.append(delim)
          }
          sb.append(array(i))
          i += 1
        }
        sb.append('}')
      }

      /** {@inheritDoc}
        */
      override protected[jdbc] def write(array: Array[Long], bytes: Array[Byte], offset: Int): Unit = {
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

      override protected[jdbc] def write(number: java.lang.Long, bytes: Array[Byte], offset: Int): Unit = {
        ByteConverter.int8(bytes, offset, number.longValue())
      }
    }

  private val INT_ARRAY: AbstractArrayEncoder[Array[Int]] =
    new FixedSizePrimitiveArrayEncoder[Array[Int]](4, Oid.INT4, Oid.INT4_ARRAY) {

      /** {@inheritDoc}
        */
      override def appendArray(sb: StringBuilder, delim: Char, array: Array[Int]): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) {
            sb.append(delim)
          }
          sb.append(array(i))
          i += 1
        }
        sb.append('}')
      }

      /** {@inheritDoc}
        */
      override protected[jdbc] def write(array: Array[Int], bytes: Array[Byte], offset: Int): Unit = {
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

      override protected[jdbc] def write(number: java.lang.Integer, bytes: Array[Byte], offset: Int): Unit = {
        ByteConverter.int4(bytes, offset, number.intValue())
      }
    }

  private val SHORT_ARRAY: AbstractArrayEncoder[Array[Short]] =
    new FixedSizePrimitiveArrayEncoder[Array[Short]](2, Oid.INT2, Oid.INT2_ARRAY) {

      /** {@inheritDoc}
        */
      override def appendArray(sb: StringBuilder, delim: Char, array: Array[Short]): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) {
            sb.append(delim)
          }
          // Java's StringBuilder.append(short) widens to append(int)
          sb.append(array(i).toInt)
          i += 1
        }
        sb.append('}')
      }

      /** {@inheritDoc}
        */
      override protected[jdbc] def write(array: Array[Short], bytes: Array[Byte], offset: Int): Unit = {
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

      /** {@inheritDoc}
        */
      override protected[jdbc] def write(number: java.lang.Short, bytes: Array[Byte], offset: Int): Unit = {
        ByteConverter.int2(bytes, offset, number.shortValue().toInt)
      }
    }

  private val DOUBLE_ARRAY: AbstractArrayEncoder[Array[Double]] =
    new FixedSizePrimitiveArrayEncoder[Array[Double]](8, Oid.FLOAT8, Oid.FLOAT8_ARRAY) {

      /** {@inheritDoc}
        */
      override def appendArray(sb: StringBuilder, delim: Char, array: Array[Double]): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) {
            sb.append(delim)
          }
          // use quotes to account for any issues with scientific notation
          sb.append('"')
          sb.append(array(i))
          sb.append('"')
          i += 1
        }
        sb.append('}')
      }

      /** {@inheritDoc}
        */
      override protected[jdbc] def write(array: Array[Double], bytes: Array[Byte], offset: Int): Unit = {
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

      /** {@inheritDoc}
        */
      override protected[jdbc] def write(number: java.lang.Double, bytes: Array[Byte], offset: Int): Unit = {
        ByteConverter.float8(bytes, offset, number.doubleValue())
      }
    }

  private val FLOAT_ARRAY: AbstractArrayEncoder[Array[Float]] =
    new FixedSizePrimitiveArrayEncoder[Array[Float]](4, Oid.FLOAT4, Oid.FLOAT4_ARRAY) {

      /** {@inheritDoc}
        */
      override def appendArray(sb: StringBuilder, delim: Char, array: Array[Float]): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) {
            sb.append(delim)
          }
          // use quotes to account for any issues with scientific notation
          sb.append('"')
          sb.append(array(i))
          sb.append('"')
          i += 1
        }
        sb.append('}')
      }

      /** {@inheritDoc}
        */
      override protected[jdbc] def write(array: Array[Float], bytes: Array[Byte], offset: Int): Unit = {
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

      /** {@inheritDoc}
        */
      override protected[jdbc] def write(number: java.lang.Float, bytes: Array[Byte], offset: Int): Unit = {
        ByteConverter.float4(bytes, offset, number.floatValue())
      }
    }

  private val BOOLEAN_ARRAY: AbstractArrayEncoder[Array[Boolean]] =
    new FixedSizePrimitiveArrayEncoder[Array[Boolean]](1, Oid.BOOL, Oid.BOOL_ARRAY) {

      /** {@inheritDoc}
        */
      override def appendArray(sb: StringBuilder, delim: Char, array: Array[Boolean]): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) {
            sb.append(delim)
          }
          sb.append(if (array(i)) '1' else '0')
          i += 1
        }
        sb.append('}')
      }

      /** {@inheritDoc}
        */
      override protected[jdbc] def write(array: Array[Boolean], bytes: Array[Byte], offset: Int): Unit = {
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

  private val BOOLEAN_OBJ_ARRAY: AbstractArrayEncoder[Array[java.lang.Boolean]] =
    new AbstractArrayEncoder[Array[java.lang.Boolean]](Oid.BOOL, Oid.BOOL_ARRAY) {

      /** {@inheritDoc}
        */
      @throws[SQLException]
      @throws[SQLFeatureNotSupportedException]
      override def toBinaryRepresentation(
          connection: BaseConnection,
          array: Array[java.lang.Boolean],
          oid: Int
      ): Array[Byte] = {
        // Java assert (disabled by default, no -ea), not executed: oid == arrayOid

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

      private def writeBytes(array: Array[java.lang.Boolean], nullCount: Int, offset: Int): Array[Byte] = {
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
            write(array(i), bytes, idx)
            idx += 1
          }
          i += 1
        }

        bytes
      }

      private def write(bool: java.lang.Boolean, bytes: Array[Byte], idx: Int): Unit = {
        ByteConverter.bool(bytes, idx, bool.booleanValue())
      }

      /** {@inheritDoc}
        */
      @throws[SQLException]
      @throws[SQLFeatureNotSupportedException]
      override private[jdbc] def toSingleDimensionBinaryRepresentation(
          connection: BaseConnection,
          array: Array[java.lang.Boolean]
      ): Array[Byte] = {
        val nullCount = countNulls(array)
        writeBytes(array, nullCount, 0)
      }

      /** {@inheritDoc}
        */
      override def appendArray(sb: StringBuilder, delim: Char, array: Array[java.lang.Boolean]): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i != 0) {
            sb.append(delim)
          }
          if (array(i) == null) {
            sb.append('N').append('U').append('L').append('L')
          } else {
            sb.append(if (array(i).booleanValue()) '1' else '0')
          }
          i += 1
        }
        sb.append('}')
      }
    }

  private val STRING_ARRAY: AbstractArrayEncoder[Array[String]] =
    new AbstractArrayEncoder[Array[String]](Oid.VARCHAR, Oid.VARCHAR_ARRAY) {

      /** {@inheritDoc}
        */
      override private[jdbc] def countNulls(array: Array[String]): Int = {
        var count = 0
        var i = 0
        while (i < array.length) {
          if (array(i) == null) {
            count += 1
          }
          i += 1
        }
        count
      }

      /** {@inheritDoc}
        */
      override def supportBinaryRepresentation(oid: Int): Boolean = {
        oid == Oid.VARCHAR_ARRAY || oid == Oid.TEXT_ARRAY
      }

      /** {@inheritDoc}
        */
      override private[jdbc] def getTypeOID(arrayOid: Int): Int = {
        if (arrayOid == Oid.VARCHAR_ARRAY) {
          return Oid.VARCHAR
        }

        if (arrayOid == Oid.TEXT_ARRAY) {
          return Oid.TEXT
        }

        // this should not be possible based on supportBinaryRepresentation returning
        // false for all other types
        throw new IllegalStateException("Invalid array oid: " + arrayOid)
      }

      /** {@inheritDoc}
        */
      override def appendArray(sb: StringBuilder, delim: Char, array: Array[String]): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) {
            sb.append(delim)
          }
          if (array(i) == null) {
            sb.append('N').append('U').append('L').append('L')
          } else {
            PgArray.escapeArrayElement(sb, array(i))
          }
          i += 1
        }
        sb.append('}')
      }

      /** {@inheritDoc}
        */
      @throws[SQLException]
      override def toBinaryRepresentation(connection: BaseConnection, array: Array[String], oid: Int): Array[Byte] = {
        val baos = new ByteArrayOutputStream(Math.min(1024, (array.length * 32) + 20))

        // Java assert (disabled by default, no -ea), not executed: supportBinaryRepresentation(oid)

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

          val encoding: Encoding = connection.getEncoding()
          var i = 0
          while (i < array.length) {
            val string = array(i)
            if (string != null) {
              val encoded: Array[Byte] =
                try {
                  encoding.encode(string)
                } catch {
                  case e: IOException =>
                    throw new PSQLException(
                      GT.tr("Unable to translate data into the desired encoding."),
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

          baos.toByteArray()
        } catch {
          case e: IOException =>
            // this IO exception is from writing to baos, which will never throw an
            // IOException
            throw new java.lang.AssertionError(e)
        }
      }

      /** {@inheritDoc}
        */
      @throws[SQLException]
      @throws[SQLFeatureNotSupportedException]
      override private[jdbc] def toSingleDimensionBinaryRepresentation(
          connection: BaseConnection,
          array: Array[String]
      ): Array[Byte] = {
        try {
          val baos = new ByteArrayOutputStream(Math.min(1024, (array.length * 32) + 20))
          val buffer = new Array[Byte](4)
          val encoding: Encoding = connection.getEncoding()
          var i = 0
          while (i < array.length) {
            val string = array(i)
            if (string != null) {
              val encoded: Array[Byte] =
                try {
                  encoding.encode(string)
                } catch {
                  case e: IOException =>
                    throw new PSQLException(
                      GT.tr("Unable to translate data into the desired encoding."),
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

          baos.toByteArray()
        } catch {
          case e: IOException =>
            // this IO exception is from writing to baos, which will never throw an
            // IOException
            throw new java.lang.AssertionError(e)
        }
      }
    }

  private val BYTEA_ARRAY: AbstractArrayEncoder[Array[Array[Byte]]] =
    new AbstractArrayEncoder[Array[Array[Byte]]](Oid.BYTEA, Oid.BYTEA_ARRAY) {

      /** {@inheritDoc}
        */
      @throws[SQLException]
      @throws[SQLFeatureNotSupportedException]
      override def toBinaryRepresentation(
          connection: BaseConnection,
          array: Array[Array[Byte]],
          oid: Int
      ): Array[Byte] = {

        // Java assert (disabled by default, no -ea), not executed: oid == arrayOid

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

      /** {@inheritDoc}
        */
      @throws[SQLException]
      @throws[SQLFeatureNotSupportedException]
      override private[jdbc] def toSingleDimensionBinaryRepresentation(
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

      /** {@inheritDoc}
        */
      override private[jdbc] def countNulls(array: Array[Array[Byte]]): Int = {
        var nulls = 0
        var i = 0
        while (i < array.length) {
          if (array(i) == null) {
            nulls += 1
          }
          i += 1
        }
        nulls
      }

      private def write(array: Array[Array[Byte]], bytes: Array[Byte], offset: Int): Unit = {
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

      /** {@inheritDoc}
        */
      override def appendArray(sb: StringBuilder, delim: Char, array: Array[Array[Byte]]): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) {
            sb.append(delim)
          }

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

      override def getDefaultArrayTypeOid(): Int = {
        0
      }

      /** {@inheritDoc}
        */
      override def supportBinaryRepresentation(oid: Int): Boolean = {
        false
      }

      @throws[SQLException]
      @throws[SQLFeatureNotSupportedException]
      override def toBinaryRepresentation(connection: BaseConnection, array: Array[AnyRef], oid: Int): Array[Byte] = {
        throw new SQLFeatureNotSupportedException()
      }

      @throws[SQLException]
      @throws[SQLFeatureNotSupportedException]
      override private[jdbc] def toSingleDimensionBinaryRepresentation(
          connection: BaseConnection,
          array: Array[AnyRef]
      ): Array[Byte] = {
        throw new SQLFeatureNotSupportedException()
      }

      override def appendArray(sb: StringBuilder, delim: Char, array: Array[AnyRef]): Unit = {
        sb.append('{')
        var i = 0
        while (i < array.length) {
          if (i > 0) {
            sb.append(delim)
          }
          if (array(i) == null) {
            sb.append('N').append('U').append('L').append('L')
          } else if (array(i).getClass().isArray()) {
            if (array(i).isInstanceOf[Array[Byte]]) {
              throw new UnsupportedOperationException("byte[] nested inside Object[]")
            }
            try {
              getArrayEncoder(array(i)).appendArray(sb, delim, array(i))
            } catch {
              case e: PSQLException =>
                // this should never happen
                throw new IllegalStateException(e)
            }
          } else {
            PgArray.escapeArrayElement(sb, array(i).toString())
          }
          i += 1
        }
        sb.append('}')
      }
    }

  private val ARRAY_CLASS_TO_ENCODER: JMap[Class[?], AbstractArrayEncoder[? <: AnyRef]] =
    new HashMap[Class[?], AbstractArrayEncoder[? <: AnyRef]]((14 / .75).toInt + 1)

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

  // Scala Native: reference arrays carry no element type (all are ObjectArray, component Object).
  // `false` on the JVM, so pgjdbc's exact selection runs there; if Scala Native ever gains typed
  // reference arrays it becomes `false` there too and the inference switches itself off.
  // See docs/ARRAYS.md, sections 2 and 6.1.
  private[jdbc] val referenceArrayTypesErased: Boolean =
    classOf[Array[String]].getComponentType() ne classOf[String]

  /** Scala Native: the element type of a Java array as the encoder selection sees it (docs/ARRAYS.md,
    * section 6.2). It stands for the class `leaf` wrapped in `dimensions` reference-array levels:
    *
    *   - `ComponentType(c, 0)`: exactly the class `c`, what pgjdbc gets from `getComponentType()`. On
    *     the JVM every value has this form.
    *   - `ComponentType(c, n)` with `n > 0`: an array (of an array ...) of `c`, `n` levels deep, which
    *     Scala Native cannot express as a `Class` because every reference array is `ObjectArray`.
    *   - `leaf == null`: `NoInfo`, no non-null leaf below this level (empty or all-null), so the class
    *     is unknown. `ComponentType(null, 0)` is `NoInfo` itself, `ComponentType(null, n)` an array of
    *     `NoInfo` `n` levels deep.
    */
  private[jdbc] final case class ComponentType(leaf: Class[?] | Null, dimensions: Int) {

    /** Scala Native: `true` when the element type is unknown at this level (docs/ARRAYS.md 6.5). */
    def isNoInfo: Boolean = leaf == null && dimensions == 0

    /** Scala Native: one step of pgjdbc's `getComponentType()` walk over this inferred type: the
      * component type of this type, or `null` when this type is not an array.
      */
    def componentType(): ComponentType | Null = {
      if (dimensions > 0) {
        ComponentType(leaf, dimensions - 1)
      } else if (leaf == null) {
        null
      } else {
        // a real class: on the JVM any class, on Scala Native a non-array class or a primitive
        // array class (int[], byte[], ...), whose component type is exact
        val sub: Class[?] | Null = leaf.getComponentType()
        if (sub == null) null else ComponentType(sub, 0)
      }
    }

    /** Scala Native: pgjdbc's `Object.class.isAssignableFrom(subClazz)` for this type. `NoInfo`
      * stands for unknown reference elements, so it counts as a reference type.
      */
    def isReference(): Boolean = {
      if (dimensions > 0 || leaf == null) {
        true
      } else {
        classOf[Object].isAssignableFrom(leaf)
      }
    }
  }

  // Scala Native: see ComponentType.
  private val NO_INFO: ComponentType = ComponentType(null, 0)

  // Scala Native: see ComponentType.
  private val OBJECT_COMPONENT: ComponentType = ComponentType(classOf[Object], 0)

  /** Scala Native: the element type of the Java array `array`, used everywhere pgjdbc calls
    * `getComponentType()` on a Java array that came from the user or from `ArrayDecoding`.
    *
    * Design note (normative description in docs/ARRAYS.md, sections 2, 6.2 and 6.3): on Scala Native
    * every reference array is a `scala.scalanative.runtime.ObjectArray` whose `getComponentType()` is
    * `Object`, so pgjdbc's selection by element class would treat every `String[]`, `Integer[]` or
    * `int[][]` like a generic `Object[]`. When [[referenceArrayTypesErased]] is `true`, the element
    * type of a reference array is therefore inferred from the elements themselves:
    *   - every non-null element is scanned (a typed encoder casts each element, so the inferred class
    *     must hold for all of them);
    *   - a nested reference array contributes "array of" its own inferred type (recursively), a
    *     primitive array (`int[]`, `byte[]`, ...) or any other value contributes its exact runtime
    *     class, so `byte[]` is an element (bytea) and `int[]` is one dimension above `int`;
    *   - null elements, including null rows, contribute nothing;
    *   - the contributions are combined by least common superclass: all "array of" combine their
    *     inner types (an array of `NoInfo` does not hide the type of the other rows), all plain
    *     classes walk the superclass chain (interfaces ignored), anything else (arrays mixed with
    *     non-arrays, primitive arrays of different kinds) gives `Object`;
    *   - with no contribution at all the result is `NoInfo`.
    *
    * The result then feeds pgjdbc's unchanged selection logic (`ARRAY_CLASS_TO_ENCODER`, the dimension
    * walk of [[getArrayEncoder]] and `TypeInfoCache.getJavaArrayType`).
    *
    * @param array
    *   any object; not {@code null}
    * @return
    *   `null` when `array` is not an array (as pgjdbc's `getComponentType()`); otherwise the element
    *   type as a [[ComponentType]]. When reference array types are not erased (the JVM), or for
    *   one-dimensional primitive arrays, it is always `ComponentType(array.getClass().getComponentType(), 0)`.
    */
  private[jdbc] def componentTypeOf(array: AnyRef): ComponentType | Null =
    componentTypeOf(array, null)

  /** Scala Native: [[componentTypeOf]] with the reference arrays being scanned on the current path
    * (identity set, created lazily on the first reference array). A reference array that is already
    * on the path (a cycle, e.g. an `Object[]` containing itself) contributes `Object` instead of
    * being scanned again, so it ends as OBJECT_ARRAY like the JVM's `Object[]` rather than in a
    * StackOverflowError (docs/ARRAYS.md 6.2).
    */
  private def componentTypeOf(array: AnyRef, onPath: java.util.Set[AnyRef] | Null): ComponentType | Null = {
    val c: Class[?] | Null = array.getClass().getComponentType()
    if (c == null) {
      // not an array: same as pgjdbc
      null
    } else if (!referenceArrayTypesErased) {
      // JVM: pgjdbc unchanged
      ComponentType(c, 0)
    } else if (c.isPrimitive()) {
      // int[], byte[], ...: kept on Scala Native
      ComponentType(c, 0)
    } else {
      // c == Object on Scala Native: a reference array of unknown type; derive it from the elements
      val elements = array.asInstanceOf[Array[AnyRef]]
      val path: java.util.Set[AnyRef] =
        if (onPath != null) onPath
        else java.util.Collections.newSetFromMap(new java.util.IdentityHashMap[AnyRef, java.lang.Boolean]())
      path.add(array)
      var combined: ComponentType | Null = null
      var i = 0
      while (i < elements.length) {
        val e = elements(i)
        if (e != null) {
          val kind = elementKindOf(e, path)
          combined = if (combined == null) kind else combineComponentTypes(combined, kind)
        }
        i += 1
      }
      path.remove(array)
      // no kind: empty or all-null at this level
      if (combined == null) NO_INFO else combined
    }
  }

  /** Scala Native: the contribution of one non-null element to [[componentTypeOf]] (docs/ARRAYS.md
    * 6.2).
    */
  private def elementKindOf(e: AnyRef, onPath: java.util.Set[AnyRef]): ComponentType = {
    val elementClass: Class[?] = e.getClass()
    val elementComponent: Class[?] | Null = elementClass.getComponentType()
    if (elementComponent != null && !elementComponent.isPrimitive() && onPath.contains(e)) {
      // a reference array already being scanned on this path (a cycle): contributes Object, as
      // an Object[] element does on the JVM
      OBJECT_COMPONENT
    } else if (elementComponent != null && !elementComponent.isPrimitive()) {
      // a reference array (ObjectArray): ArrayOf(componentTypeOf(e)), recursive
      val inner: ComponentType = componentTypeOf(e, onPath).asInstanceOf[ComponentType]
      ComponentType(inner.leaf, inner.dimensions + 1)
    } else {
      // a primitive array (int[], byte[], ...: an exact class) or any other value
      ComponentType(elementClass, 0)
    }
  }

  /** Scala Native: combines two element kinds of one level by least common superclass
    * (docs/ARRAYS.md 6.3).
    */
  private def combineComponentTypes(a: ComponentType, b: ComponentType): ComponentType = {
    if (a.isNoInfo) {
      // only reachable below an "array of": ArrayOf(NoInfo) combines with ArrayOf(x) as ArrayOf(x)
      b
    } else if (b.isNoInfo) {
      a
    } else if (a.dimensions > 0 && b.dimensions > 0) {
      // all ArrayOf(x): combine the inner values recursively
      val inner = combineComponentTypes(
        ComponentType(a.leaf, a.dimensions - 1),
        ComponentType(b.leaf, b.dimensions - 1)
      )
      ComponentType(inner.leaf, inner.dimensions + 1)
    } else if (a.dimensions == 0 && b.dimensions == 0) {
      val ac: Class[?] = a.leaf.asInstanceOf[Class[?]]
      val bc: Class[?] = b.leaf.asInstanceOf[Class[?]]
      if (ac.isArray() || bc.isArray()) {
        // primitive arrays: the same kind combines, different kinds (or a primitive array mixed
        // with a non-array value) give Object
        if (ac eq bc) a else OBJECT_COMPONENT
      } else {
        ComponentType(leastCommonSuperclass(ac, bc), 0)
      }
    } else {
      // mixed levels: arrays mixed with non-arrays
      OBJECT_COMPONENT
    }
  }

  /** Scala Native: the least common superclass of `c` and `d`, walking the superclass chain of `c`
    * only (interfaces ignored: pgjdbc's maps are keyed by concrete classes). docs/ARRAYS.md 6.3.
    */
  private def leastCommonSuperclass(c: Class[?], d: Class[?]): Class[?] = {
    var result: Class[?] | Null = c
    while (result != null && !result.isAssignableFrom(d)) {
      result = result.getSuperclass()
    }
    if (result == null) classOf[Object] else result
  }

  /** Scala Native: the total number of leaves of a reference array, nulls included, descending into
    * nested reference arrays. Anything else, a primitive array included, counts as one leaf. Used
    * in the `NoInfo` parameter path of `PgPreparedStatement.setObjectArray` and in the text path of
    * `PgConnection.createArrayOf`, where a zero total is sent as `{}` because PostgreSQL rejects
    * `{{}}` (docs/ARRAYS.md 6.5).
    */
  private[jdbc] def countArrayLeaves(array: AnyRef): Int = {
    val component: Class[?] | Null = array.getClass().getComponentType()
    if (component == null || component.isPrimitive()) {
      1
    } else {
      val elements = array.asInstanceOf[Array[AnyRef]]
      var count = 0
      var i = 0
      while (i < elements.length) {
        val e = elements(i)
        count += (if (e == null) 1 else countArrayLeaves(e))
        i += 1
      }
      count
    }
  }

  // Scala Native: pgjdbc's `ARRAY_CLASS_TO_ENCODER.get(subClazz)` for an inferred type; only a plain
  // class (dimensions 0, not NoInfo) can be a key, which on the JVM is every value.
  private def lookupEncoder(subClazz: ComponentType): AbstractArrayEncoder[? <: AnyRef] | Null = {
    if (subClazz.dimensions == 0 && subClazz.leaf != null) {
      ARRAY_CLASS_TO_ENCODER.get(subClazz.leaf)
    } else {
      null
    }
  }

  /** Returns support for encoding <i>array</i>.
    *
    * @param array
    *   The array to encode. Must not be {@code null}.
    * @return
    *   An instance capable of encoding <i>array</i> as a {@code String} at minimum. Some types may
    *   support binary encoding.
    * @throws PSQLException
    *   if <i>array</i> is not a supported type.
    * @see
    *   ArrayEncoding.ArrayEncoder#supportBinaryRepresentation(int)
    */
  @throws[PSQLException]
  def getArrayEncoder[A <: AnyRef](array: A): ArrayEncoder[A] = {
    // Scala Native: pgjdbc's `array.getClass().getComponentType()` and every later
    // `getComponentType()` step go through `componentTypeOf` / `ComponentType.componentType()`, the
    // `ARRAY_CLASS_TO_ENCODER` lookups through `lookupEncoder` and the
    // `Object.class.isAssignableFrom(subClazz)` checks through `isReference()`. On the JVM these are
    // exactly pgjdbc's calls; on Scala Native they see the element type inferred from the elements, a
    // `NoInfo` leaf giving OBJECT_ARRAY (wrapped like for an `Object[][]` when nested). See
    // docs/ARRAYS.md 6.4.
    var subClazz: ComponentType | Null = componentTypeOf(array)
    if (subClazz == null) {
      throw new PSQLException(GT.tr("Invalid elements {0}", array), PSQLState.INVALID_PARAMETER_TYPE)
    }
    var support: AbstractArrayEncoder[? <: AnyRef] | Null = lookupEncoder(subClazz)
    if (support != null) {
      return support.asInstanceOf[ArrayEncoder[A]]
    }
    var subSubClazz: ComponentType | Null = subClazz.componentType()
    if (subSubClazz == null) {
      if (subClazz.isReference()) {
        return OBJECT_ARRAY.asInstanceOf[ArrayEncoder[A]]
      }
      throw new PSQLException(GT.tr("Invalid elements {0}", array), PSQLState.INVALID_PARAMETER_TYPE)
    }

    subClazz = subSubClazz
    var dimensions = 2
    while (subClazz != null) {
      support = lookupEncoder(subClazz)
      if (support != null) {
        if (dimensions == 2) {
          return new TwoDimensionPrimitiveArrayEncoder(support.asInstanceOf[AbstractArrayEncoder[AnyRef]])
            .asInstanceOf[ArrayEncoder[A]]
        }
        return new RecursiveArrayEncoder(support.asInstanceOf[AbstractArrayEncoder[AnyRef]], dimensions)
          .asInstanceOf[ArrayEncoder[A]]
      }
      subSubClazz = subClazz.componentType()
      if (subSubClazz == null) {
        if (subClazz.isReference()) {
          if (dimensions == 2) {
            return new TwoDimensionPrimitiveArrayEncoder(OBJECT_ARRAY).asInstanceOf[ArrayEncoder[A]]
          }
          return new RecursiveArrayEncoder(OBJECT_ARRAY.asInstanceOf[AbstractArrayEncoder[AnyRef]], dimensions)
            .asInstanceOf[ArrayEncoder[A]]
        }
      }
      dimensions += 1
      subClazz = subSubClazz
    }

    throw new PSQLException(GT.tr("Invalid elements {0}", array), PSQLState.INVALID_PARAMETER_TYPE)
  }

  /** Wraps an {@link AbstractArrayEncoder} implementation and provides optimized support for 2
    * dimensions.
    */
  private final class TwoDimensionPrimitiveArrayEncoder[A <: AnyRef](
      /** The instance providing support for the base array type. */
      private val support: AbstractArrayEncoder[A]
  ) extends ArrayEncoder[Array[A]] {

    /** {@inheritDoc}
      */
    override def getDefaultArrayTypeOid(): Int = {
      support.getDefaultArrayTypeOid()
    }

    /** {@inheritDoc}
      */
    override def toArrayString(delim: Char, array: Array[A]): String = {
      val sb = new StringBuilder(1024)
      appendArray(sb, delim, array)
      sb.toString()
    }

    /** {@inheritDoc}
      */
    override def appendArray(sb: StringBuilder, delim: Char, array: Array[A]): Unit = {
      sb.append('{')
      var i = 0
      while (i < array.length) {
        if (i > 0) {
          sb.append(delim)
        }
        support.appendArray(sb, delim, array(i))
        i += 1
      }
      sb.append('}')
    }

    /** {@inheritDoc}
      */
    override def supportBinaryRepresentation(oid: Int): Boolean = {
      support.supportBinaryRepresentation(oid)
    }

    /** {@inheritDoc} 4 bytes - dimension 4 bytes - oid 4 bytes - ? 8*d bytes - dimension length
      */
    @throws[SQLException]
    @throws[SQLFeatureNotSupportedException]
    override def toBinaryRepresentation(connection: BaseConnection, array: Array[A], oid: Int): Array[Byte] = {
      val baos = new ByteArrayOutputStream(Math.min(1024, (array.length * 32) + 20))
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

        ByteConverter.int4(buffer, 0, if (array.length > 0) JArray.getLength(array(0)) else 0)
        baos.write(buffer)
        // postgresql uses 1 base by default
        ByteConverter.int4(buffer, 0, 1)
        baos.write(buffer)

        var j = 0
        while (j < array.length) {
          baos.write(support.toSingleDimensionBinaryRepresentation(connection, array(j)))
          j += 1
        }

        baos.toByteArray()

      } catch {
        case e: IOException =>
          // this IO exception is from writing to baos, which will never throw an
          // IOException
          throw new java.lang.AssertionError(e)
      }
    }
  }

  /** Wraps an {@link AbstractArrayEncoder} implementation and provides support for 2 or more
    * dimensions using recursion.
    */
  private final class RecursiveArrayEncoder(
      /** The instance providing support for the base array type. */
      private val support: AbstractArrayEncoder[AnyRef],
      private val dimensions: Int
  ) extends ArrayEncoder[AnyRef] {

    // Java assert (disabled by default, no -ea), not executed: dimensions >= 2

    /** {@inheritDoc}
      */
    override def getDefaultArrayTypeOid(): Int = {
      support.getDefaultArrayTypeOid()
    }

    /** {@inheritDoc}
      */
    override def toArrayString(delim: Char, array: AnyRef): String = {
      val sb = new StringBuilder(2048)
      arrayString(sb, array, delim, dimensions)
      sb.toString()
    }

    /** {@inheritDoc}
      */
    override def appendArray(sb: StringBuilder, delim: Char, array: AnyRef): Unit = {
      arrayString(sb, array, delim, dimensions)
    }

    private def arrayString(sb: StringBuilder, array: AnyRef, delim: Char, depth: Int): Unit = {

      if (depth > 1) {
        sb.append('{')
        var i = 0
        val j = JArray.getLength(array)
        while (i < j) {
          if (i > 0) {
            sb.append(delim)
          }
          arrayString(sb, JArray.get(array, i), delim, depth - 1)
          i += 1
        }
        sb.append('}')
      } else {
        support.appendArray(sb, delim, array)
      }
    }

    /** {@inheritDoc}
      */
    override def supportBinaryRepresentation(oid: Int): Boolean = {
      support.supportBinaryRepresentation(oid)
    }

    private def hasNulls(array: AnyRef, depth: Int): Boolean = {
      if (depth > 1) {
        var i = 0
        val j = JArray.getLength(array)
        while (i < j) {
          if (hasNulls(JArray.get(array, i), depth - 1)) {
            return true
          }
          i += 1
        }
        return false
      }

      support.countNulls(array) > 0
    }

    /** {@inheritDoc}
      */
    @throws[SQLException]
    @throws[SQLFeatureNotSupportedException]
    override def toBinaryRepresentation(connection: BaseConnection, array: AnyRef, oid: Int): Array[Byte] = {

      val hasNulls = this.hasNulls(array, dimensions)

      val baos = new ByteArrayOutputStream(1024 * dimensions)
      val buffer = new Array[Byte](4)

      try {
        // dimensions
        ByteConverter.int4(buffer, 0, dimensions)
        baos.write(buffer)
        // nulls
        ByteConverter.int4(buffer, 0, if (hasNulls) 1 else 0)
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

        writeArray(connection, buffer, baos, array, dimensions, true)

        baos.toByteArray()

      } catch {
        case e: IOException =>
          // this IO exception is from writing to baos, which will never throw an
          // IOException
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
        ByteConverter.int4(buffer, 0, if (length > 0) JArray.getLength(JArray.get(array, 0)) else 0)
        baos.write(buffer)
        // postgresql uses 1 base by default
        ByteConverter.int4(buffer, 0, 1)
        baos.write(buffer)
      }

      var i = 0
      while (i < length) {
        val subArray = JArray.get(array, i)
        if (depth > 2) {
          writeArray(connection, buffer, baos, subArray, depth - 1, i == 0)
        } else {
          baos.write(support.toSingleDimensionBinaryRepresentation(connection, subArray))
        }
        i += 1
      }
    }

  }
}
