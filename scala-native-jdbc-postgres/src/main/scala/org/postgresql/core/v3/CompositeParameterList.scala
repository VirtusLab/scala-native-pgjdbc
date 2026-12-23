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

import org.postgresql.core.ParameterList
import org.postgresql.util.{ByteStreamWriter, GT, PSQLException, PSQLState}

import java.io.InputStream
import java.sql.SQLException

/** Parameter list for V3 query strings that contain multiple statements. We
  * delegate to one SimpleParameterList per statement, and translate parameter
  * indexes as needed.
  */
private[v3] class CompositeParameterList(
    private val subparams: Array[SimpleParameterList],
    private val offsets: Array[Int]
) extends V3ParameterList {

  private val total: Int = offsets(offsets.length - 1) + subparams(
    offsets.length - 1
  ).getInParameterCount()

  @throws[SQLException]
  private def findSubParam(index: Int): Int = {
    if (index < 1 || index > total) {
      throw new PSQLException(
        GT.tr(
          "The column index is out of range: {0}, number of columns: {1}.",
          index.asInstanceOf[AnyRef],
          total.asInstanceOf[AnyRef]
        ),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }

    var i = offsets.length - 1
    while (i >= 0) {
      if (offsets(i) < index) return i
      i -= 1
    }

    throw new IllegalArgumentException(
      "I am confused; can't find a subparam for index " + index
    )
  }

  override def registerOutParameter(index: Int, sqlType: Int): Unit = {}

  def getDirection(i: Int): Int = 0

  override def getParameterCount(): Int = total

  override def getInParameterCount(): Int = total

  override def getOutParameterCount(): Int = 0

  override def getTypeOIDs(): Array[Int] = {
    val oids = new Array[Int](total)
    var i = 0
    while (i < offsets.length) {
      val subOids = subparams(i).getTypeOIDs()
      System.arraycopy(subOids, 0, oids, offsets(i), subOids.length)
      i += 1
    }
    oids
  }

  @throws[SQLException]
  override def setIntParameter(index: Int, value: Int): Unit = {
    val sub = findSubParam(index)
    subparams(sub).setIntParameter(index - offsets(sub), value)
  }

  @throws[SQLException]
  override def setLiteralParameter(
      index: Int,
      value: String,
      oid: Int
  ): Unit = {
    val sub = findSubParam(index)
    subparams(sub).setStringParameter(index - offsets(sub), value, oid)
  }

  @throws[SQLException]
  override def setStringParameter(index: Int, value: String, oid: Int): Unit = {
    val sub = findSubParam(index)
    subparams(sub).setStringParameter(index - offsets(sub), value, oid)
  }

  @throws[SQLException]
  override def setBinaryParameter(
      index: Int,
      value: Array[Byte],
      oid: Int
  ): Unit = {
    val sub = findSubParam(index)
    subparams(sub).setBinaryParameter(index - offsets(sub), value, oid)
  }

  @throws[SQLException]
  override def setBytea(
      index: Int,
      data: Array[Byte],
      offset: Int,
      length: Int
  ): Unit = {
    val sub = findSubParam(index)
    subparams(sub).setBytea(index - offsets(sub), data, offset, length)
  }

  @throws[SQLException]
  override def setBytea(index: Int, stream: InputStream, length: Int): Unit = {
    val sub = findSubParam(index)
    subparams(sub).setBytea(index - offsets(sub), stream, length)
  }

  @throws[SQLException]
  override def setBytea(index: Int, stream: InputStream): Unit = {
    val sub = findSubParam(index)
    subparams(sub).setBytea(index - offsets(sub), stream)
  }

  @throws[SQLException]
  override def setBytea(index: Int, writer: ByteStreamWriter): Unit = {
    val sub = findSubParam(index)
    subparams(sub).setBytea(index - offsets(sub), writer)
  }

  @throws[SQLException]
  override def setText(index: Int, stream: InputStream): Unit = {
    val sub = findSubParam(index)
    subparams(sub).setText(index - offsets(sub), stream)
  }

  @throws[SQLException]
  override def setNull(index: Int, oid: Int): Unit = {
    val sub = findSubParam(index)
    subparams(sub).setNull(index - offsets(sub), oid)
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
    try {
      val sub = findSubParam(index)
      subparams(sub).toString(index - offsets(sub), context)
    } catch {
      case e: SQLException =>
        throw new IllegalStateException(e.getMessage())
    }
  }

  override def copy(): ParameterList = {
    val copySub = new Array[SimpleParameterList](subparams.length)
    var sub = 0
    while (sub < subparams.length) {
      copySub(sub) = subparams(sub).copy().asInstanceOf[SimpleParameterList]
      sub += 1
    }
    new CompositeParameterList(copySub, offsets)
  }

  override def clear(): Unit = {
    for (subparam <- subparams) {
      subparam.clear()
    }
  }

  override def getSubparams(): Array[SimpleParameterList] | Null = subparams

  @throws[SQLException]
  override def checkAllParametersSet(): Unit = {
    for (subparam <- subparams) {
      subparam.checkAllParametersSet()
    }
  }

  override def getEncoding(): Array[Array[Byte] | Null] | Null = null

  override def getFlags(): Array[Byte] | Null = null

  override def getParamTypes(): Array[Int] | Null = null

  override def getValues(): Array[AnyRef | Null] | Null = null

  @throws[SQLException]
  override def appendAll(list: ParameterList): Unit = {
    // no-op, unsupported
  }

  override def convertFunctionOutParameters(): Unit = {
    for (subparam <- subparams) {
      subparam.convertFunctionOutParameters()
    }
  }
}
