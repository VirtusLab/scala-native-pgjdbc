/*
 * Copyright (c) 2019, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.lang.management.ManagementFactory
import java.util.logging.{Level, Logger}

object PGPropertyMaxResultBufferParser {
  private val LOGGER =
    Logger.getLogger("org.postgresql.util.PGPropertyMaxResultBufferParser")

  private val PERCENT_PHRASES = Array("p", "pct", "percent")

  @throws[PSQLException]
  def parseProperty(value: String | Null): Long = {
    var result = -1L
    if (value == null) {
      // default
    } else if (checkIfValueContainsPercent(value)) {
      result = parseBytePercentValue(value)
    } else if (value.nonEmpty) {
      result = parseByteValue(value)
    }
    adjustResultSize(result)
  }

  private def checkIfValueContainsPercent(value: String): Boolean =
    getPercentPhraseLengthIfContains(value) != -1

  @throws[PSQLException]
  private def parseBytePercentValue(value: String): Long = {
    var result = -1L
    if (value.nonEmpty) {
      val length = getPercentPhraseLengthIfContains(value)
      if (length == -1) {
        throwExceptionAboutParsingError(
          "Received MaxResultBuffer parameter can't be parsed. Value received to parse: {0}",
          value
        )
      }
      result = calculatePercentOfMemory(value, length)
    }
    result
  }

  private def getPercentPhraseLengthIfContains(valueToCheck: String): Int = {
    var result = -1
    for (phrase <- PERCENT_PHRASES) {
      val indx = getPhraseLengthIfContains(valueToCheck, phrase)
      if (indx != -1) {
        result = indx
      }
    }
    result
  }

  private def getPhraseLengthIfContains(
      valueToCheck: String,
      phrase: String
  ): Int = {
    val searchValueLength = phrase.length
    if (valueToCheck.length > searchValueLength) {
      val subValue =
        valueToCheck.substring(valueToCheck.length - searchValueLength)
      if (subValue == phrase) return searchValueLength
    }
    -1
  }

  private def calculatePercentOfMemory(
      value: String,
      percentPhraseLength: Int
  ): Long = {
    val realValue = value.substring(0, value.length - percentPhraseLength)
    val percent = realValue.toDouble / 100
    (percent * ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getMax()).toLong
  }

  @throws[PSQLException]
  private def parseByteValue(value: String): Long = {
    var result = -1L
    var multiplier = 1L
    val mul = 1000L
    val sign = value.charAt(value.length - 1)

    sign match {
      case 'T' | 't' =>
        multiplier = mul * mul * mul * mul
        val realValue = value.substring(0, value.length - 1)
        result = realValue.toInt * multiplier
      case 'G' | 'g' =>
        multiplier = mul * mul * mul
        val realValue = value.substring(0, value.length - 1)
        result = realValue.toInt * multiplier
      case 'M' | 'm' =>
        multiplier = mul * mul
        val realValue = value.substring(0, value.length - 1)
        result = realValue.toInt * multiplier
      case 'K' | 'k' =>
        multiplier = mul
        val realValue = value.substring(0, value.length - 1)
        result = realValue.toInt * multiplier
      case '%' =>
      // return default
      case _ =>
        if (sign >= '0' && sign <= '9') {
          result = value.toLong
        } else {
          throwExceptionAboutParsingError(
            "Received MaxResultBuffer parameter can't be parsed. Value received to parse: {0}",
            value
          )
        }
    }
    result
  }

  private def adjustResultSize(value: Long): Long = {
    if (value > 0.9 * ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getMax()) {
      val newResult = (0.9 * ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getMax()).toLong
      LOGGER.log(
        Level.WARNING,
        GT.tr(
          "WARNING! Required to allocate {0} bytes, which exceeded possible heap memory size. Assigned {1} bytes as limit.",
          value.toString.asInstanceOf[AnyRef],
          newResult.toString.asInstanceOf[AnyRef]
        )
      )
      newResult
    } else {
      value
    }
  }

  @throws[PSQLException]
  private def throwExceptionAboutParsingError(
      message: String,
      values: AnyRef*
  ): Unit = {
    throw new PSQLException(
      GT.tr(message, values*),
      PSQLState.SYNTAX_ERROR
    )
  }
}

// Dummy class so the companion object has a proper class name for Logger
private class PGPropertyMaxResultBufferParser
