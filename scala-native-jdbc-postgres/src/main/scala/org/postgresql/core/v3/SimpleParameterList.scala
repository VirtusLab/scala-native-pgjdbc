/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3

import org.postgresql.core.{Oid, PGStream, ParameterList, Utils}
import org.postgresql.geometric.{PGbox, PGpoint}
import org.postgresql.jdbc.UUIDArrayAssistant
import org.postgresql.util.{
  ByteConverter,
  ByteStreamWriter,
  GT,
  PGbytea,
  PSQLException,
  PSQLState,
  StreamWrapper
}

import java.io.{IOException, InputStream}
import java.nio.charset.StandardCharsets
import java.sql.SQLException
import java.util.Arrays

/** Parameter list for a single-statement V3 query.
  *
  * @author
  *   Oliver Jowett (oliver@opencloud.com)
  */
private[v3] class SimpleParameterList private[v3] (
    paramCount: Int,
    transferModeRegistry0: TypeTransferModeRegistry | Null
) extends V3ParameterList {
  import SimpleParameterList.*

  private val paramValues: Array[AnyRef | Null] =
    new Array[AnyRef | Null](paramCount)
  private val paramTypes: Array[Int] = new Array[Int](paramCount)
  private val flags: Array[Byte] = new Array[Byte](paramCount)
  private val encoded: Array[Array[Byte] | Null] =
    new Array[Array[Byte] | Null](paramCount)
  private val transferModeRegistry: TypeTransferModeRegistry | Null =
    transferModeRegistry0

  private var pos: Int = 0

  @throws[SQLException]
  override def registerOutParameter(index: Int, sqlType: Int): Unit = {
    if (index < 1 || index > paramValues.length) {
      throw new PSQLException(
        GT.tr(
          "The column index is out of range: {0}, number of columns: {1}.",
          Integer.valueOf(index),
          Integer.valueOf(paramValues.length)
        ),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }

    flags(index - 1) = (flags(index - 1) | OUT).toByte
  }

  @throws[SQLException]
  private def bind(index0: Int, value: AnyRef, oid: Int, binary: Byte): Unit = {
    if (index0 < 1 || index0 > paramValues.length) {
      throw new PSQLException(
        GT.tr(
          "The column index is out of range: {0}, number of columns: {1}.",
          Integer.valueOf(index0),
          Integer.valueOf(paramValues.length)
        ),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }

    val index = index0 - 1

    encoded(index) = null
    paramValues(index) = value
    flags(index) = (direction(index) | IN | binary).toByte

    // If we are setting something to an UNSPECIFIED NULL, don't overwrite
    // our existing type for it. We don't need the correct type info to
    // send this value, and we don't want to overwrite and require a
    // reparse.
    if (
      oid == Oid.UNSPECIFIED && paramTypes(index) != Oid.UNSPECIFIED &&
      (value eq NULL_OBJECT)
    ) {
      ()
    } else {
      paramTypes(index) = oid
      pos = index + 1
    }
  }

  override def getParameterCount(): Int = paramValues.length

  override def getOutParameterCount(): Int = {
    var count = 0
    var i = 0
    while (i < paramTypes.length) {
      if ((direction(i) & OUT) == OUT) {
        count += 1
      }
      i += 1
    }
    // Every function has at least one output.
    if (count == 0) {
      count = 1
    }
    count
  }

  override def getInParameterCount(): Int = {
    var count = 0
    var i = 0
    while (i < paramTypes.length) {
      if (direction(i) != OUT) {
        count += 1
      }
      i += 1
    }
    count
  }

  @throws[SQLException]
  override def setIntParameter(index: Int, value: Int): Unit = {
    val data = new Array[Byte](4)
    ByteConverter.int4(data, 0, value)
    bind(index, data, Oid.INT4, BINARY)
  }

  @throws[SQLException]
  override def setLiteralParameter(index: Int, value: String, oid: Int): Unit = {
    bind(index, value, oid, TEXT)
  }

  @throws[SQLException]
  override def setStringParameter(index: Int, value: String, oid: Int): Unit = {
    bind(index, value, oid, TEXT)
  }

  @throws[SQLException]
  override def setBinaryParameter(
      index: Int,
      value: Array[Byte],
      oid: Int
  ): Unit = {
    bind(index, value, oid, BINARY)
  }

  @throws[SQLException]
  override def setBytea(
      index: Int,
      data: Array[Byte],
      offset: Int,
      length: Int
  ): Unit = {
    bind(index, new StreamWrapper(data, offset, length), Oid.BYTEA, BINARY)
  }

  @throws[SQLException]
  override def setBytea(index: Int, stream: InputStream, length: Int): Unit = {
    bind(index, new StreamWrapper(stream, length), Oid.BYTEA, BINARY)
  }

  @throws[SQLException]
  override def setBytea(index: Int, stream: InputStream): Unit = {
    bind(index, new StreamWrapper(stream), Oid.BYTEA, BINARY)
  }

  @throws[SQLException]
  override def setBytea(index: Int, writer: ByteStreamWriter): Unit = {
    bind(index, writer, Oid.BYTEA, BINARY)
  }

  @throws[SQLException]
  override def setText(index: Int, stream: InputStream): Unit = {
    bind(index, new StreamWrapper(stream), Oid.TEXT, TEXT)
  }

  @throws[SQLException]
  override def setNull(index: Int, oid: Int): Unit = {

    var binaryTransfer: Byte = TEXT

    if (
      transferModeRegistry != null && transferModeRegistry.nn
        .useBinaryForReceive(oid)
    ) {
      binaryTransfer = BINARY
    }
    bind(index, NULL_OBJECT, oid, binaryTransfer)
  }

  override def toString(index: Int, standardConformingStrings: Boolean): String =
    toString(index, SqlSerializationContext.of(standardConformingStrings, true))

  override def toString(index0: Int, context: SqlSerializationContext): String = {
    val index = index0 - 1
    val paramValue = paramValues(index)
    if (paramValue == null) {
      "?"
    } else if (paramValue eq NULL_OBJECT) {
      "(NULL)"
    } else if (paramTypes(index) == Oid.BYTEA) {
      try {
        PGbytea.toPGLiteral(paramValue.nn, context)
      } catch {
        case e: Throwable =>
          var cause: Throwable = e
          if (!cause.isInstanceOf[IOException]) {
            // This is for compatibilty with the similar handling in QueryExecutorImpl
            cause = new IOException("Error writing bytes to stream", e)
          }
          throw sneakyThrow(
            new PSQLException(
              GT.tr(
                "Unable to convert bytea parameter at position {0} to literal",
                Integer.valueOf(index)
              ),
              PSQLState.INVALID_PARAMETER_VALUE,
              cause
            )
          )
      }
    } else {
      binaryOrTextLiteral(index, paramValue.nn, context)
    }
  }

  /** Remainder of pgjdbc's `toString(int, SqlSerializationContext)` after the
    * null and bytea checks: both switch statements over the parameter type.
    * Returns either the early-return literal of a branch or the
    * `quoteAndCast` result.
    */
  private def binaryOrTextLiteral(
      index: Int,
      paramValue: AnyRef,
      context: SqlSerializationContext
  ): String = {
    var textValue: String | Null = null
    var tpe: String | Null = null
    var early: String | Null = null
    if ((flags(index) & BINARY) == BINARY) {
      // handle some of the numeric types
      paramTypes(index) match {
        case Oid.INT2 =>
          val s: Short =
            ByteConverter.int2(paramValue.asInstanceOf[Array[Byte]], 0)
          textValue = java.lang.Short.toString(s)
          tpe = "int2"

        case Oid.INT4 =>
          val i: Int =
            ByteConverter.int4(paramValue.asInstanceOf[Array[Byte]], 0)
          textValue = Integer.toString(i)
          tpe = "int4"

        case Oid.INT8 =>
          val l: Long =
            ByteConverter.int8(paramValue.asInstanceOf[Array[Byte]], 0)
          textValue = java.lang.Long.toString(l)
          tpe = "int8"

        case Oid.FLOAT4 =>
          val f: Float =
            ByteConverter.float4(paramValue.asInstanceOf[Array[Byte]], 0)
          if (java.lang.Float.isNaN(f)) {
            early = "('NaN'::real)"
          } else {
            textValue = java.lang.Float.toString(f)
            tpe = "real"
          }

        case Oid.FLOAT8 =>
          val d: Double =
            ByteConverter.float8(paramValue.asInstanceOf[Array[Byte]], 0)
          if (java.lang.Double.isNaN(d)) {
            early = "('NaN'::double precision)"
          } else {
            textValue = java.lang.Double.toString(d)
            tpe = "double precision"
          }

        case Oid.NUMERIC =>
          val n: Number =
            ByteConverter.numeric(paramValue.asInstanceOf[Array[Byte]])
          if (n.isInstanceOf[java.lang.Double]) {
            // Java assert (disabled by default, no -ea), not executed:
            // assert(n.asInstanceOf[java.lang.Double].isNaN())
            early = "('NaN'::numeric)"
          } else {
            textValue = n.toString()
            tpe = "numeric"
          }

        case Oid.UUID =>
          textValue = new UUIDArrayAssistant()
            .buildElement(paramValue.asInstanceOf[Array[Byte]], 0, 16)
            .toString()
          tpe = "uuid"

        case Oid.POINT =>
          val pgPoint = new PGpoint()
          pgPoint.setByteValue(paramValue.asInstanceOf[Array[Byte]], 0)
          textValue = pgPoint.toString()
          tpe = "point"

        case Oid.BOX =>
          val pgBox = new PGbox()
          pgBox.setByteValue(paramValue.asInstanceOf[Array[Byte]], 0)
          textValue = pgBox.toString()
          tpe = "box"

        case _ =>
          early = "?"
      }
    } else {
      textValue = paramValue.toString()
      tpe = paramTypes(index) match {
        case Oid.INT2        => "int2"
        case Oid.INT4        => "int4"
        case Oid.INT8        => "int8"
        case Oid.FLOAT4      => "real"
        case Oid.FLOAT8      => "double precision"
        case Oid.TIMESTAMP   => "timestamp"
        case Oid.TIMESTAMPTZ => "timestamp with time zone"
        case Oid.TIME        => "time"
        case Oid.TIMETZ      => "time with time zone"
        case Oid.DATE        => "date"
        case Oid.INTERVAL    => "interval"
        case Oid.NUMERIC     => "numeric"
        case Oid.UUID        => "uuid"
        case Oid.BOOL        => "boolean"
        case Oid.BOX         => "box"
        case Oid.POINT       => "point"
        case _               => null
      }
    }
    if (early != null) {
      early.nn
    } else {
      quoteAndCast(
        textValue.asInstanceOf[String],
        tpe,
        context.getStandardConformingStrings()
      )
    }
  }

  @throws[SQLException]
  override def checkAllParametersSet(): Unit = {
    var i = 0
    while (i < paramTypes.length) {
      if (direction(i) != OUT && paramValues(i) == null) {
        throw new PSQLException(
          GT.tr(
            "No value specified for parameter {0}.",
            Integer.valueOf(i + 1)
          ),
          PSQLState.INVALID_PARAMETER_VALUE
        )
      }
      i += 1
    }
  }

  override def convertFunctionOutParameters(): Unit = {
    var i = 0
    while (i < paramTypes.length) {
      if (direction(i) == OUT) {
        paramTypes(i) = Oid.VOID
        paramValues(i) = NULL_OBJECT
      }
      i += 1
    }
  }

  override def getTypeOIDs(): Array[Int] = paramTypes

  //
  // Package-private V3 accessors
  //

  private[v3] def getTypeOID(index: Int): Int = paramTypes(index - 1)

  private[v3] def hasUnresolvedTypes(): Boolean =
    paramTypes.exists(paramType => paramType == Oid.UNSPECIFIED)

  private[v3] def setResolvedType(index: Int, oid: Int): Unit = {
    // only allow overwriting an unknown value or VOID value
    if (
      paramTypes(index - 1) == Oid.UNSPECIFIED ||
      paramTypes(index - 1) == Oid.VOID
    ) {
      paramTypes(index - 1) = oid
    } else if (paramTypes(index - 1) != oid) {
      throw new IllegalArgumentException(
        "Can't change resolved type for param: " + index + " from "
          + paramTypes(index - 1) + " to " + oid
      )
    }
  }

  private[v3] def isNull(index: Int): Boolean =
    paramValues(index - 1) eq NULL_OBJECT

  private[v3] def isBinary(index: Int): Boolean =
    (flags(index - 1) & BINARY) != 0

  private def direction(index: Int): Byte =
    (flags(index) & INOUT).toByte

  private[v3] def getV3Length(index0: Int): Int = {
    val index = index0 - 1

    // Null?
    val value = paramValues(index)
    if (value == null || (value eq NULL_OBJECT)) {
      throw new IllegalArgumentException(
        "can't getV3Length() on a null parameter"
      )
    }

    value.nn match {
      // Directly encoded?
      case bytes: Array[Byte] @unchecked => bytes.length
      // Binary-format bytea?
      case sw: StreamWrapper => sw.getLength()
      // Binary-format bytea?
      case bsw: ByteStreamWriter => bsw.getLength()
      case other                 =>
        // Already encoded?
        var encoded = this.encoded(index)
        if (encoded == null) {
          // Encode value and compute actual length using UTF-8.
          encoded = other.toString().getBytes(StandardCharsets.UTF_8)
          this.encoded(index) = encoded
        }
        encoded.nn.length
    }
  }

  @throws[IOException]
  private[v3] def writeV3Value(index0: Int, pgStream: PGStream): Unit = {
    val index = index0 - 1

    // Null?
    val paramValue = paramValues(index)
    if (paramValue == null || (paramValue eq NULL_OBJECT)) {
      throw new IllegalArgumentException(
        "can't writeV3Value() on a null parameter"
      )
    }

    paramValue.nn match {
      // Directly encoded?
      case bytes: Array[Byte] @unchecked =>
        pgStream.send(bytes)

      // Binary-format bytea?
      case streamWrapper: StreamWrapper =>
        // try-with-resources
        var primary: Throwable | Null = null
        try {
          streamBytea(pgStream, streamWrapper)
        } catch {
          case t: Throwable =>
            primary = t
            throw t
        } finally {
          if (primary != null) {
            try streamWrapper.close()
            catch { case s: Throwable => primary.nn.addSuppressed(s) }
          } else {
            streamWrapper.close()
          }
        }

      // Streamed bytea?
      case bsw: ByteStreamWriter =>
        streamBytea(pgStream, bsw)

      // Encoded string.
      case other =>
        if (encoded(index) == null) {
          encoded(index) =
            other.asInstanceOf[String].getBytes(StandardCharsets.UTF_8)
        }
        pgStream.send(encoded(index).nn)
    }
  }

  override def copy(): ParameterList = {
    val newCopy =
      new SimpleParameterList(paramValues.length, transferModeRegistry)
    System.arraycopy(paramValues, 0, newCopy.paramValues, 0, paramValues.length)
    System.arraycopy(paramTypes, 0, newCopy.paramTypes, 0, paramTypes.length)
    System.arraycopy(flags, 0, newCopy.flags, 0, flags.length)
    newCopy.pos = pos
    newCopy
  }

  override def clear(): Unit = {
    Arrays.fill(paramValues.asInstanceOf[Array[AnyRef]], null)
    Arrays.fill(paramTypes, 0)
    Arrays.fill(encoded.asInstanceOf[Array[AnyRef]], null)
    Arrays.fill(flags, 0.toByte)
    pos = 0
  }

  override def getSubparams(): Array[SimpleParameterList] | Null = null

  override def getValues(): Array[AnyRef | Null] | Null = paramValues

  override def getParamTypes(): Array[Int] | Null = paramTypes

  override def getFlags(): Array[Byte] | Null = flags

  override def getEncoding(): Array[Array[Byte] | Null] | Null = encoded

  @throws[SQLException]
  override def appendAll(list: ParameterList): Unit = {
    list match {
      case spl: SimpleParameterList =>
        /* only v3.SimpleParameterList is compatible with this type
        we need to create copies of our parameters, otherwise the values can be changed */
        val inParamCount = spl.getInParameterCount()
        if ((pos + inParamCount) > paramValues.length) {
          throw new PSQLException(
            GT.tr(
              "Added parameters index out of range: {0}, number of columns: {1}.",
              Integer.valueOf(pos + inParamCount),
              Integer.valueOf(paramValues.length)
            ),
            PSQLState.INVALID_PARAMETER_VALUE
          )
        }
        System.arraycopy(spl.getValues(), 0, this.paramValues, pos, inParamCount)
        System.arraycopy(
          spl.getParamTypes(),
          0,
          this.paramTypes,
          pos,
          inParamCount
        )
        System.arraycopy(spl.getFlags(), 0, this.flags, pos, inParamCount)
        System.arraycopy(spl.getEncoding(), 0, this.encoded, pos, inParamCount)
        pos += inParamCount
      case _ =>
    }
  }

  /** Useful implementation of toString.
    * @return
    *   String representation of the list values
    */
  override def toString(): String = {
    val ts = new java.lang.StringBuilder("<[")
    if (paramValues.length > 0) {
      ts.append(toString(1, true))
      var c = 2
      while (c <= paramValues.length) {
        ts.append(" ,").append(toString(c, true))
        c += 1
      }
    }
    ts.append("]>")
    ts.toString()
  }
}

private[v3] object SimpleParameterList {
  private val IN: Byte = 1
  private val OUT: Byte = 2
  private val INOUT: Byte = (IN | OUT).toByte

  private val TEXT: Byte = 0
  private val BINARY: Byte = 4

  /** Marker object representing NULL; this distinguishes "parameter never set"
    * from "parameter set to null".
    */
  private val NULL_OBJECT: AnyRef = new AnyRef()

  /** Escapes a given text value as a literal, wraps it in single quotes, casts
    * it to the to the given data type, and finally wraps the whole thing in
    * parentheses.
    *
    * For example, "123" and "int4" becomes "('123'::int)"
    *
    * The additional parentheses is added to ensure that the surrounding text of
    * where the parameter value is entered does modify the interpretation of
    * the value.
    *
    * For example if our input SQL is: `SELECT ?b`
    *
    * Using a parameter value of '{}' and type of json we'd get:
    *
    * {{{
    * test=# SELECT ('{}'::json)b;
    *  b
    * ----
    *  {}
    * }}}
    *
    * But without the parentheses the result changes:
    *
    * {{{
    * test=# SELECT '{}'::jsonb;
    * jsonb
    * -------
    * {}
    * }}}
    */
  private def quoteAndCast(
      text: String,
      tpe: String | Null,
      standardConformingStrings: Boolean
  ): String = {
    val sb = new java.lang.StringBuilder(
      (text.length() + 10) / 10 * 11
    ) // Add 10% for escaping.
    sb.append("('")
    try {
      Utils.escapeLiteral(sb, text, standardConformingStrings)
    } catch {
      case _: SQLException =>
        // This should only happen if we have an embedded null
        // and there's not much we can do if we do hit one.
        //
        // To force a server side failure, we deliberately include
        // a zero byte character in the literal to force the server
        // to reject the command.
        sb.append('\u0000')
    }
    sb.append("'")
    if (tpe != null) {
      sb.append("::")
      sb.append(tpe)
    }
    sb.append(")")
    sb.toString()
  }

  /** Throws `e` without wrapping. Scala has no checked exceptions, so the
    * declared `E` only mirrors pgjdbc's signature; the "return value" exists so
    * call sites can write `throw sneakyThrow(...)` as in pgjdbc.
    */
  private def sneakyThrow[E <: Throwable](e: Throwable): RuntimeException =
    throw e.asInstanceOf[E]

  //
  // bytea helper
  //

  @throws[IOException]
  private def streamBytea(pgStream: PGStream, wrapper: StreamWrapper): Unit = {
    val rawData = wrapper.getBytes()
    if (rawData != null) {
      pgStream.send(rawData.nn, wrapper.getOffset(), wrapper.getLength())
    } else {
      pgStream.sendStream(wrapper.getStream(), wrapper.getLength())
    }
  }

  //
  // byte stream writer support
  //

  @throws[IOException]
  private def streamBytea(pgStream: PGStream, writer: ByteStreamWriter): Unit = {
    pgStream.send(writer)
  }
}
