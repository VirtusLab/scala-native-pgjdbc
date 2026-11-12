/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

package org.postgresql.core.v3

import org.postgresql.core.{Oid, PGStream, ParameterList, Utils}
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
  */
class SimpleParameterList(
    paramCount: Int,
    private val transferModeRegistry: TypeTransferModeRegistry | Null
) extends V3ParameterList {

  private val paramValues: Array[AnyRef | Null] =
    new Array[AnyRef | Null](paramCount)
  private val paramTypes: Array[Int] = new Array[Int](paramCount)
  private val encoded: Array[Array[Byte] | Null] =
    new Array[Array[Byte] | Null](paramCount)
  private val flags: Array[Byte] = new Array[Byte](paramCount)
  private var pos: Int = 0

  @throws[SQLException]
  override def registerOutParameter(index: Int, sqlType: Int): Unit = {
    if (index < 1 || index > paramValues.length) {
      throw new PSQLException(
        GT.tr(
          "The column index is out of range: {0}, number of columns: {1}.",
          index.asInstanceOf[AnyRef],
          paramValues.length.asInstanceOf[AnyRef]
        ),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
    flags(index - 1) = (flags(index - 1) | SimpleParameterList.OUT).toByte
  }

  @throws[SQLException]
  private def bind(index: Int, value: AnyRef, oid: Int, binary: Byte): Unit = {
    if (index < 1 || index > paramValues.length) {
      throw new PSQLException(
        GT.tr(
          "The column index is out of range: {0}, number of columns: {1}.",
          index.asInstanceOf[AnyRef],
          paramValues.length.asInstanceOf[AnyRef]
        ),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }

    val idx = index - 1
    encoded(idx) = null
    paramValues(idx) = value
    flags(idx) = (direction(idx) | SimpleParameterList.IN | binary).toByte

    if (
      oid == Oid.UNSPECIFIED && paramTypes(
        idx
      ) != Oid.UNSPECIFIED && (value eq SimpleParameterList.NULL_OBJECT)
    ) {
      return
    }

    paramTypes(idx) = oid
    pos = idx + 1
  }

  override def getParameterCount(): Int = paramValues.length

  override def getOutParameterCount(): Int = {
    var count = 0
    var i = 0
    while (i < paramTypes.length) {
      if ((direction(i) & SimpleParameterList.OUT) == SimpleParameterList.OUT)
        count += 1
      i += 1
    }
    if (count == 0) count = 1
    count
  }

  override def getInParameterCount(): Int = {
    var count = 0
    var i = 0
    while (i < paramTypes.length) {
      if (direction(i) != SimpleParameterList.OUT) count += 1
      i += 1
    }
    count
  }

  @throws[SQLException]
  override def setIntParameter(index: Int, value: Int): Unit = {
    val data = new Array[Byte](4)
    ByteConverter.int4(data, 0, value)
    bind(index, data, Oid.INT4, SimpleParameterList.BINARY)
  }

  @throws[SQLException]
  override def setLiteralParameter(index: Int, value: String, oid: Int): Unit =
    bind(index, value, oid, SimpleParameterList.TEXT)

  @throws[SQLException]
  override def setStringParameter(index: Int, value: String, oid: Int): Unit =
    bind(index, value, oid, SimpleParameterList.TEXT)

  @throws[SQLException]
  override def setBinaryParameter(
      index: Int,
      value: Array[Byte],
      oid: Int
  ): Unit =
    bind(index, value, oid, SimpleParameterList.BINARY)

  @throws[SQLException]
  override def setBytea(
      index: Int,
      data: Array[Byte],
      offset: Int,
      length: Int
  ): Unit =
    bind(
      index,
      new StreamWrapper(data, offset, length),
      Oid.BYTEA,
      SimpleParameterList.BINARY
    )

  @throws[SQLException]
  override def setBytea(index: Int, stream: InputStream, length: Int): Unit =
    bind(
      index,
      new StreamWrapper(stream, length),
      Oid.BYTEA,
      SimpleParameterList.BINARY
    )

  @throws[SQLException]
  override def setBytea(index: Int, stream: InputStream): Unit =
    bind(
      index,
      new StreamWrapper(stream),
      Oid.BYTEA,
      SimpleParameterList.BINARY
    )

  @throws[SQLException]
  override def setBytea(index: Int, writer: ByteStreamWriter): Unit =
    bind(index, writer, Oid.BYTEA, SimpleParameterList.BINARY)

  @throws[SQLException]
  override def setText(index: Int, stream: InputStream): Unit =
    bind(index, new StreamWrapper(stream), Oid.TEXT, SimpleParameterList.TEXT)

  @throws[SQLException]
  override def setNull(index: Int, oid: Int): Unit = {
    var binaryTransfer: Byte = SimpleParameterList.TEXT
    if (
      transferModeRegistry != null && transferModeRegistry.nn
        .useBinaryForReceive(oid)
    ) {
      binaryTransfer = SimpleParameterList.BINARY
    }
    bind(index, SimpleParameterList.NULL_OBJECT, oid, binaryTransfer)
  }

  override def toString(
      index: Int,
      standardConformingStrings: Boolean
  ): String =
    toString(index, SqlSerializationContext.of(standardConformingStrings, true))

  override def toString(
      index: Int,
      context: SqlSerializationContext
  ): String = {
    val idx = index - 1
    val paramValue = paramValues(idx)
    if (paramValue == null) return "?"
    if (paramValue eq SimpleParameterList.NULL_OBJECT) return "(NULL)"

    var textValue: String = null
    var typeName: String | Null = null

    if (paramTypes(idx) == Oid.BYTEA) {
      try {
        return PGbytea.toPGLiteral(paramValue.nn.asInstanceOf[AnyRef], context)
      } catch {
        case e: Throwable =>
          val cause =
            if (e.isInstanceOf[IOException]) e
            else new IOException("Error writing bytes to stream", e)
          throw new PSQLException(
            GT.tr(
              "Unable to convert bytea parameter at position {0} to literal",
              idx.asInstanceOf[AnyRef]
            ),
            PSQLState.INVALID_PARAMETER_VALUE,
            cause
          ).asInstanceOf[RuntimeException]
      }
    }

    if (
      (flags(idx) & SimpleParameterList.BINARY) == SimpleParameterList.BINARY
    ) {
      val bytes = paramValue.asInstanceOf[Array[Byte]]
      paramTypes(idx) match {
        case Oid.INT2 =>
          textValue = java.lang.Short.toString(ByteConverter.int2(bytes, 0))
          typeName = "int2"
        case Oid.INT4 =>
          textValue = Integer.toString(ByteConverter.int4(bytes, 0))
          typeName = "int4"
        case Oid.INT8 =>
          textValue = java.lang.Long.toString(ByteConverter.int8(bytes, 0))
          typeName = "int8"
        case Oid.FLOAT4 =>
          val f = ByteConverter.float4(bytes, 0)
          if (java.lang.Float.isNaN(f)) return "('NaN'::real)"
          textValue = java.lang.Float.toString(f)
          typeName = "real"
        case Oid.FLOAT8 =>
          val d = ByteConverter.float8(bytes, 0)
          if (java.lang.Double.isNaN(d)) return "('NaN'::double precision)"
          textValue = java.lang.Double.toString(d)
          typeName = "double precision"
        case Oid.NUMERIC =>
          val n = ByteConverter.numeric(bytes)
          if (n.isInstanceOf[java.lang.Double]) {
            assert(n.asInstanceOf[java.lang.Double].isNaN())
            return "('NaN'::numeric)"
          }
          textValue = n.toString()
          typeName = "numeric"
        case Oid.UUID =>
          textValue =
            new UUIDArrayAssistant().buildElement(bytes, 0, 16).toString()
          typeName = "uuid"
        case Oid.POINT =>
          val p = new org.postgresql.geometric.PGpoint()
          p.setByteValue(bytes, 0)
          textValue = p.getValue()
          typeName = "point"
        case Oid.BOX =>
          val b = new org.postgresql.geometric.PGbox()
          b.setByteValue(bytes, 0)
          textValue = b.getValue()
          typeName = "box"
        case _ =>
          return "?"
      }
    } else {
      textValue = paramValue.toString()
      typeName = paramTypes(idx) match {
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
    SimpleParameterList.quoteAndCast(
      textValue,
      typeName,
      context.getStandardConformingStrings()
    )
  }

  @throws[SQLException]
  override def checkAllParametersSet(): Unit = {
    var i = 0
    while (i < paramTypes.length) {
      if (direction(i) != SimpleParameterList.OUT && paramValues(i) == null) {
        throw new PSQLException(
          GT.tr(
            "No value specified for parameter {0}.",
            (i + 1).asInstanceOf[AnyRef]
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
      if (direction(i) == SimpleParameterList.OUT) {
        paramTypes(i) = Oid.VOID
        paramValues(i) = SimpleParameterList.NULL_OBJECT
      }
      i += 1
    }
  }

  override def getTypeOIDs(): Array[Int] = paramTypes

  def getTypeOID(index: Int): Int = paramTypes(index - 1)

  def hasUnresolvedTypes(): Boolean = {
    for (paramType <- paramTypes) {
      if (paramType == Oid.UNSPECIFIED) return true
    }
    false
  }

  def setResolvedType(index: Int, oid: Int): Unit = {
    if (
      paramTypes(index - 1) == Oid.UNSPECIFIED || paramTypes(
        index - 1
      ) == Oid.VOID
    ) {
      paramTypes(index - 1) = oid
    } else if (paramTypes(index - 1) != oid) {
      throw new IllegalArgumentException(
        "Can't change resolved type for param: " + index + " from " + paramTypes(
          index - 1
        ) + " to " + oid
      )
    }
  }

  def isNull(index: Int): Boolean =
    paramValues(index - 1) eq SimpleParameterList.NULL_OBJECT

  def isBinary(index: Int): Boolean =
    (flags(index - 1) & SimpleParameterList.BINARY) != 0

  private def direction(index: Int): Byte =
    (flags(index) & SimpleParameterList.INOUT).toByte

  def getV3Length(index: Int): Int = {
    val idx = index - 1
    val value = paramValues(idx)
    if (value == null || (value eq SimpleParameterList.NULL_OBJECT)) {
      throw new IllegalArgumentException(
        "can't getV3Length() on a null parameter"
      )
    }

    value match {
      case bytes: Array[Byte @unchecked] => bytes.length
      case sw: StreamWrapper             => sw.getLength()
      case bsw: ByteStreamWriter         => bsw.getLength()
      case _                             =>
        var enc = this.encoded(idx)
        if (enc == null) {
          enc = value.toString().getBytes(StandardCharsets.UTF_8)
          this.encoded(idx) = enc
        }
        enc.nn.length
    }
  }

  @throws[IOException]
  def writeV3Value(index: Int, pgStream: PGStream): Unit = {
    val idx = index - 1
    val paramValue = paramValues(idx)
    if (paramValue == null || (paramValue eq SimpleParameterList.NULL_OBJECT)) {
      throw new IllegalArgumentException(
        "can't writeV3Value() on a null parameter"
      )
    }

    paramValue match {
      case bytes: Array[Byte @unchecked] =>
        pgStream.send(bytes)
      case sw: StreamWrapper =>
        try {
          SimpleParameterList.streamBytea(pgStream, sw)
        } finally {
          sw.close()
        }
      case bsw: ByteStreamWriter =>
        SimpleParameterList.streamByteWriter(pgStream, bsw)
      case _ =>
        if (encoded(idx) == null) {
          encoded(idx) = paramValue.toString().getBytes(StandardCharsets.UTF_8)
        }
        pgStream.send(encoded(idx).nn)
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
        val inParamCount = spl.getInParameterCount()
        if ((pos + inParamCount) > paramValues.length) {
          throw new PSQLException(
            GT.tr(
              "Added parameters index out of range: {0}, number of columns: {1}.",
              (pos + inParamCount).asInstanceOf[AnyRef],
              paramValues.length.asInstanceOf[AnyRef]
            ),
            PSQLState.INVALID_PARAMETER_VALUE
          )
        }
        System.arraycopy(
          spl.getValues(),
          0,
          this.paramValues,
          pos,
          inParamCount
        )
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
      case _ => // only SimpleParameterList is compatible
    }
  }

  override def toString(): String = {
    val ts = new StringBuilder("<[")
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

object SimpleParameterList {
  private[v3] val IN: Byte = 1
  private[v3] val OUT: Byte = 2
  private[v3] val INOUT: Byte = (IN | OUT).toByte

  private[v3] val TEXT: Byte = 0
  private[v3] val BINARY: Byte = 4

  private val NULL_OBJECT: AnyRef = new AnyRef()

  private def quoteAndCast(
      text: String,
      typeName: String | Null,
      standardConformingStrings: Boolean
  ): String = {
    val sb = new StringBuilder((text.length() + 10) / 10 * 11)
    sb.append("('")
    try {
      Utils.escapeLiteral(sb, text, standardConformingStrings)
    } catch {
      case _: SQLException =>
        sb.append('\u0000')
    }
    sb.append("'")
    if (typeName != null) {
      sb.append("::")
      sb.append(typeName)
    }
    sb.append(")")
    sb.toString()
  }

  @throws[IOException]
  private def streamBytea(pgStream: PGStream, wrapper: StreamWrapper): Unit = {
    val rawData = wrapper.getBytes()
    if (rawData != null) {
      pgStream.send(rawData, wrapper.getOffset(), wrapper.getLength())
      return
    }
    pgStream.sendStream(wrapper.getStream(), wrapper.getLength())
  }

  @throws[IOException]
  private def streamByteWriter(
      pgStream: PGStream,
      writer: ByteStreamWriter
  ): Unit = {
    pgStream.send(writer)
  }
}
