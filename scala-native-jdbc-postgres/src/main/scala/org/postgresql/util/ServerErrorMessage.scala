/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import org.postgresql.core.EncodingPredictor

import java.io.Serializable
import java.util.logging.{Level, Logger}
import scala.collection.mutable

class ServerErrorMessage extends Serializable {
  import ServerErrorMessage._

  private val mesgParts: mutable.Map[Char, String] = mutable.Map.empty

  def this(serverError: EncodingPredictor.DecodeResult) = {
    this()
    parseString(serverError.result)
    if (serverError.encoding != null) {
      mesgParts.get(MESSAGE).foreach { msg =>
        mesgParts.put(
          MESSAGE,
          msg + GT.tr(
            " (pgjdbc: autodetected server-encoding to be {0}, if the message is not readable, please check database logs and/or host, port, dbname, user, password, pg_hba.conf)",
            serverError.encoding.asInstanceOf[AnyRef]
          )
        )
      }
    }
  }

  def this(serverError: String) = {
    this()
    parseString(serverError)
  }

  private def parseString(serverError: String): Unit = {
    val chars = serverError.toCharArray
    var pos = 0
    val length = chars.length
    while (pos < length) {
      val mesgType = chars(pos)
      if (mesgType != '\u0000') {
        pos += 1
        val startString = pos
        while (pos < length && chars(pos) != '\u0000') {
          pos += 1
        }
        val mesgPart = new String(chars, startString, pos - startString)
        mesgParts.put(mesgType, mesgPart)
      }
      pos += 1
    }
  }

  def getSQLState(): String | Null = mesgParts.getOrElse(SQLSTATE, null)

  def getMessage(): String | Null = mesgParts.getOrElse(MESSAGE, null)

  def getSeverity(): String | Null = mesgParts.getOrElse(SEVERITY, null)

  def getDetail(): String | Null = mesgParts.getOrElse(DETAIL, null)

  def getHint(): String | Null = mesgParts.getOrElse(HINT, null)

  def getPosition(): Int = getIntegerPart(POSITION)

  def getWhere(): String | Null = mesgParts.getOrElse(WHERE, null)

  def getSchema(): String | Null = mesgParts.getOrElse(SCHEMA, null)

  def getTable(): String | Null = mesgParts.getOrElse(TABLE, null)

  def getColumn(): String | Null = mesgParts.getOrElse(COLUMN, null)

  def getDatatype(): String | Null = mesgParts.getOrElse(DATATYPE, null)

  def getConstraint(): String | Null = mesgParts.getOrElse(CONSTRAINT, null)

  def getFile(): String | Null = mesgParts.getOrElse(FILE, null)

  def getLine(): Int = getIntegerPart(LINE)

  def getRoutine(): String | Null = mesgParts.getOrElse(ROUTINE, null)

  def getInternalQuery(): String | Null =
    mesgParts.getOrElse(INTERNAL_QUERY, null)

  def getInternalPosition(): Int = getIntegerPart(INTERNAL_POSITION)

  private def getIntegerPart(c: Char): Int = {
    mesgParts.get(c) match {
      case Some(s) => Integer.parseInt(s)
      case None    => 0
    }
  }

  private[postgresql] def getNonSensitiveErrorMessage(): String = {
    val totalMessage = new StringBuilder
    mesgParts.get(SEVERITY).foreach(s => totalMessage.append(s).append(": "))
    mesgParts.get(MESSAGE).foreach(s => totalMessage.append(s))
    totalMessage.toString()
  }

  override def toString(): String = {
    val totalMessage = new StringBuilder
    mesgParts.get(SEVERITY).foreach(s => totalMessage.append(s).append(": "))
    mesgParts.get(MESSAGE).foreach(s => totalMessage.append(s))
    mesgParts
      .get(DETAIL)
      .foreach(s =>
        totalMessage
          .append("\n  ")
          .append(GT.tr("Detail: {0}", s.asInstanceOf[AnyRef]))
      )
    mesgParts
      .get(HINT)
      .foreach(s =>
        totalMessage
          .append("\n  ")
          .append(GT.tr("Hint: {0}", s.asInstanceOf[AnyRef]))
      )
    mesgParts
      .get(POSITION)
      .foreach(s =>
        totalMessage
          .append("\n  ")
          .append(GT.tr("Position: {0}", s.asInstanceOf[AnyRef]))
      )
    mesgParts
      .get(WHERE)
      .foreach(s =>
        totalMessage
          .append("\n  ")
          .append(GT.tr("Where: {0}", s.asInstanceOf[AnyRef]))
      )

    if (LOGGER.isLoggable(Level.FINEST)) {
      mesgParts
        .get(INTERNAL_QUERY)
        .foreach(s =>
          totalMessage
            .append("\n  ")
            .append(GT.tr("Internal Query: {0}", s.asInstanceOf[AnyRef]))
        )
      mesgParts
        .get(INTERNAL_POSITION)
        .foreach(s =>
          totalMessage
            .append("\n  ")
            .append(GT.tr("Internal Position: {0}", s.asInstanceOf[AnyRef]))
        )

      val file = mesgParts.get(FILE).orNull
      val line = mesgParts.get(LINE).orNull
      val routine = mesgParts.get(ROUTINE).orNull
      if (file != null || line != null || routine != null) {
        totalMessage
          .append("\n  ")
          .append(
            GT.tr(
              "Location: File: {0}, Routine: {1}, Line: {2}",
              file.asInstanceOf[AnyRef],
              routine.asInstanceOf[AnyRef],
              line.asInstanceOf[AnyRef]
            )
          )
      }
      mesgParts
        .get(SQLSTATE)
        .foreach(s =>
          totalMessage
            .append("\n  ")
            .append(GT.tr("Server SQLState: {0}", s.asInstanceOf[AnyRef]))
        )
    }

    totalMessage.toString()
  }
}

object ServerErrorMessage {
  private val LOGGER = Logger.getLogger(classOf[ServerErrorMessage].getName)

  private final val SEVERITY: Char = 'S'
  private final val MESSAGE: Char = 'M'
  private final val DETAIL: Char = 'D'
  private final val HINT: Char = 'H'
  private final val POSITION: Char = 'P'
  private final val WHERE: Char = 'W'
  private final val FILE: Char = 'F'
  private final val LINE: Char = 'L'
  private final val ROUTINE: Char = 'R'
  private final val SQLSTATE: Char = 'C'
  private final val INTERNAL_POSITION: Char = 'p'
  private final val INTERNAL_QUERY: Char = 'q'
  private final val SCHEMA: Char = 's'
  private final val TABLE: Char = 't'
  private final val COLUMN: Char = 'c'
  private final val DATATYPE: Char = 'd'
  private final val CONSTRAINT: Char = 'n'
}
