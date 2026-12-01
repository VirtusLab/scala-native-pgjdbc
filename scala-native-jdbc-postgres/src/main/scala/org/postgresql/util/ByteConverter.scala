/*
 * Copyright (c) 2011, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import java.math.{BigDecimal, BigInteger}
import java.util.Arrays

object ByteConverter {

  private final val NUMERIC_DSCALE_MASK = 0x00003fff
  private final val NUMERIC_POS: Short = 0x0000
  private final val NUMERIC_NEG: Short = 0x4000
  private final val NUMERIC_NAN: Short = 0xc000.toShort
  private final val NUMERIC_PINF: Short = 0xd000.toShort
  private final val NUMERIC_NINF: Short = 0xf000.toShort
  private final val SHORT_BYTES = 2
  private final val LONG_BYTES = 4
  private final val INT_TEN_POWERS: Array[Int] =
    Array.tabulate(6)(i => Math.pow(10, i).toInt)
  private final val LONG_TEN_POWERS: Array[Long] =
    Array.tabulate(19)(i => Math.pow(10, i).toLong)
  private final val BI_TEN_POWERS: Array[BigInteger] =
    Array.tabulate(32)(i => BigInteger.TEN.pow(i))
  private final val BI_TEN_THOUSAND: BigInteger = BigInteger.valueOf(10000)
  private final val BI_MAX_LONG: BigInteger = BigInteger.valueOf(Long.MaxValue)

  private class PositiveShorts {
    private var shorts: Array[Short] = new Array[Short](8)
    private var idx: Int = 0

    def push(s: Short): Unit = {
      if (s < 0)
        throw new IllegalArgumentException(
          "only non-negative values accepted: " + s
        )
      if (idx == shorts.length) grow()
      shorts(idx) = s
      idx += 1
    }

    def size(): Int = idx

    def isEmpty: Boolean = idx == 0

    def pop(): Short = {
      if (idx > 0) { idx -= 1; shorts(idx) }
      else -1
    }

    private def grow(): Unit = {
      val newSize =
        if (shorts.length <= 1024) shorts.length << 1
        else (shorts.length * 1.5).toInt
      shorts = Arrays.copyOf(shorts, newSize)
    }
  }

  def bytesToInt(bytes: Array[Byte]): Int = {
    if (bytes.length == 1) bytes(0).toInt
    else if (bytes.length == SHORT_BYTES) int2(bytes, 0).toInt
    else if (bytes.length == LONG_BYTES) int4(bytes, 0)
    else throw new IllegalArgumentException("Argument bytes is empty")
  }

  def numeric(bytes: Array[Byte]): Number = numeric(bytes, 0, bytes.length)

  def numeric(bytes: Array[Byte], pos: Int, numBytes: Int): Number = {
    if (numBytes < 8)
      throw new IllegalArgumentException("number of bytes should be at-least 8")

    val len = int2(bytes, pos) & 0xffff
    var weight = int2(bytes, pos + 2)
    val sign = int2(bytes, pos + 4)
    var scale = int2(bytes, pos + 6)

    if (numBytes != (len * SHORT_BYTES + 8))
      throw new IllegalArgumentException(
        "invalid length of bytes \"numeric\" value"
      )

    sign match {
      case NUMERIC_POS | NUMERIC_NEG => // ok
      case NUMERIC_NAN               => return Double.NaN: java.lang.Double
      case NUMERIC_PINF => return Double.PositiveInfinity: java.lang.Double
      case NUMERIC_NINF => return Double.NegativeInfinity: java.lang.Double
      case _            =>
        throw new IllegalArgumentException("invalid sign in \"numeric\" value")
    }

    if ((scale & NUMERIC_DSCALE_MASK) != scale)
      throw new IllegalArgumentException("invalid scale in \"numeric\" value")

    if (len == 0)
      return new BigDecimal(BigInteger.ZERO, scale)

    var idx = pos + 8
    var d = int2(bytes, idx)

    if (weight < 0) {
      var effectiveScale: Int = scale
      weight = (weight + 1).toShort
      if (weight < 0)
        effectiveScale += 4 * weight

      var i = 1
      while (i < len && d == 0) {
        effectiveScale -= 4
        idx += 2
        d = int2(bytes, idx)
        i += 1
      }

      if (effectiveScale >= 4) {
        effectiveScale -= 4
      } else {
        d = (d / INT_TEN_POWERS(4 - effectiveScale)).toShort
        effectiveScale = 0
      }

      var unscaledBI: BigInteger = null
      var unscaledInt: Long = d
      while (i < len) {
        if (i == 4 && effectiveScale > 2)
          unscaledBI = BigInteger.valueOf(unscaledInt)
        idx += 2
        d = int2(bytes, idx)
        if (effectiveScale >= 4) {
          if (unscaledBI == null) unscaledInt *= 10000
          else unscaledBI = unscaledBI.multiply(BI_TEN_THOUSAND)
          effectiveScale -= 4
        } else {
          if (unscaledBI == null) unscaledInt *= INT_TEN_POWERS(effectiveScale)
          else unscaledBI = unscaledBI.multiply(tenPower(effectiveScale))
          d = (d / INT_TEN_POWERS(4 - effectiveScale)).toShort
          effectiveScale = 0
        }
        if (unscaledBI == null) unscaledInt += d
        else if (d != 0) unscaledBI = unscaledBI.add(BigInteger.valueOf(d))
        i += 1
      }

      if (unscaledBI == null) unscaledBI = BigInteger.valueOf(unscaledInt)
      if (effectiveScale > 0)
        unscaledBI = unscaledBI.multiply(tenPower(effectiveScale))
      if (sign == NUMERIC_NEG) unscaledBI = unscaledBI.negate()
      return new BigDecimal(unscaledBI, scale)
    }

    if (scale == 0) {
      var unscaledBI: BigInteger = null
      var unscaledInt: Long = d
      var i = 1
      while (i < len) {
        if (i == 4) unscaledBI = BigInteger.valueOf(unscaledInt)
        idx += 2
        d = int2(bytes, idx)
        if (unscaledBI == null) {
          unscaledInt *= 10000
          unscaledInt += d
        } else {
          unscaledBI = unscaledBI.multiply(BI_TEN_THOUSAND)
          if (d != 0) unscaledBI = unscaledBI.add(BigInteger.valueOf(d))
        }
        i += 1
      }
      if (unscaledBI == null) unscaledBI = BigInteger.valueOf(unscaledInt)
      if (sign == NUMERIC_NEG) unscaledBI = unscaledBI.negate()
      val bigDecScale = (len - (weight + 1)) * 4
      return if (bigDecScale == 0) new BigDecimal(unscaledBI)
      else new BigDecimal(unscaledBI, bigDecScale).setScale(0)
    }

    var unscaledBI: BigInteger = null
    var unscaledInt: Long = d
    var effectiveWeight: Int = weight
    var effectiveScale: Int = scale
    var i = 1
    while (i < len) {
      if (i == 4) unscaledBI = BigInteger.valueOf(unscaledInt)
      idx += 2
      d = int2(bytes, idx)
      if (effectiveWeight > 0) {
        effectiveWeight -= 1
        if (unscaledBI == null) unscaledInt *= 10000
        else unscaledBI = unscaledBI.multiply(BI_TEN_THOUSAND)
      } else if (effectiveScale >= 4) {
        effectiveScale -= 4
        if (unscaledBI == null) unscaledInt *= 10000
        else unscaledBI = unscaledBI.multiply(BI_TEN_THOUSAND)
      } else {
        if (unscaledBI == null) unscaledInt *= INT_TEN_POWERS(effectiveScale)
        else unscaledBI = unscaledBI.multiply(tenPower(effectiveScale))
        d = (d / INT_TEN_POWERS(4 - effectiveScale)).toShort
        effectiveScale = 0
      }
      if (unscaledBI == null) unscaledInt += d
      else if (d != 0) unscaledBI = unscaledBI.add(BigInteger.valueOf(d))
      i += 1
    }

    if (unscaledBI == null) unscaledBI = BigInteger.valueOf(unscaledInt)
    if (effectiveWeight > 0)
      unscaledBI = unscaledBI.multiply(tenPower(effectiveWeight * 4))
    if (effectiveScale > 0)
      unscaledBI = unscaledBI.multiply(tenPower(effectiveScale))
    if (sign == NUMERIC_NEG) unscaledBI = unscaledBI.negate()
    new BigDecimal(unscaledBI, scale)
  }

  def numeric(nbr: BigDecimal): Array[Byte] = {
    val shorts = new PositiveShorts()
    var unscaled = nbr.unscaledValue().abs()
    var scale = nbr.scale()
    if (unscaled.equals(BigInteger.ZERO)) {
      val bytes = Array[Byte](0, 0, -1, -1, 0, 0, 0, 0)
      int2(bytes, 6, Math.max(0, scale))
      return bytes
    }
    var weight = -1
    if (scale <= 0) {
      if (scale < 0) {
        scale = Math.abs(scale)
        weight += scale / 4
        val mod = scale % 4
        unscaled = unscaled.multiply(tenPower(mod))
        scale = 0
      }
      while (unscaled.compareTo(BI_MAX_LONG) > 0) {
        val pair = unscaled.divideAndRemainder(BI_TEN_THOUSAND)
        unscaled = pair(0)
        val shortValue = pair(1).shortValue()
        if (shortValue != 0 || !shorts.isEmpty) shorts.push(shortValue)
        weight += 1
      }
      var unscaledLong = unscaled.longValueExact()
      var continue1 = true
      while (continue1) {
        val shortValue = (unscaledLong % 10000).toShort
        if (shortValue != 0 || !shorts.isEmpty) shorts.push(shortValue)
        unscaledLong = unscaledLong / 10000L
        weight += 1
        continue1 = unscaledLong != 0
      }
    } else {
      val split = unscaled.divideAndRemainder(tenPower(scale))
      var decimal = split(1)
      var wholes = split(0)
      weight = -1
      if (!BigInteger.ZERO.equals(decimal)) {
        val mod = scale % 4
        var segments = scale / 4
        if (mod != 0) {
          decimal = decimal.multiply(tenPower(4 - mod))
          segments += 1
        }
        var continue2 = true
        while (continue2) {
          val pair = decimal.divideAndRemainder(BI_TEN_THOUSAND)
          decimal = pair(0)
          val shortValue = pair(1).shortValue()
          if (shortValue != 0 || !shorts.isEmpty) shorts.push(shortValue)
          segments -= 1
          continue2 = !BigInteger.ZERO.equals(decimal)
        }

        if (BigInteger.ZERO.equals(wholes)) {
          weight -= segments
        } else {
          var j = 0
          while (j < segments) {
            shorts.push(0)
            j += 1
          }
        }
      }
      while (!BigInteger.ZERO.equals(wholes)) {
        weight += 1
        val pair = wholes.divideAndRemainder(BI_TEN_THOUSAND)
        wholes = pair(0)
        val shortValue = pair(1).shortValue()
        if (shortValue != 0 || !shorts.isEmpty) shorts.push(shortValue)
      }
    }

    val bytes = new Array[Byte](8 + (2 * shorts.size()))
    var idx = 0
    int2(bytes, idx, shorts.size())
    idx += 2
    int2(bytes, idx, weight)
    idx += 2
    int2(bytes, idx, if (nbr.signum() == -1) NUMERIC_NEG else NUMERIC_POS)
    idx += 2
    int2(bytes, idx, Math.max(0, scale))
    idx += 2

    var s = shorts.pop()
    while (s != -1) {
      int2(bytes, idx, s)
      idx += 2
      s = shorts.pop()
    }
    bytes
  }

  private def tenPower(exponent: Int): BigInteger =
    if (BI_TEN_POWERS.length > exponent) BI_TEN_POWERS(exponent)
    else BigInteger.TEN.pow(exponent)

  def int8(bytes: Array[Byte], idx: Int): Long =
    ((bytes(idx).toLong & 255) << 56) +
      ((bytes(idx + 1).toLong & 255) << 48) +
      ((bytes(idx + 2).toLong & 255) << 40) +
      ((bytes(idx + 3).toLong & 255) << 32) +
      ((bytes(idx + 4).toLong & 255) << 24) +
      ((bytes(idx + 5).toLong & 255) << 16) +
      ((bytes(idx + 6).toLong & 255) << 8) +
      (bytes(idx + 7) & 255)

  def int4(bytes: Array[Byte], idx: Int): Int =
    ((bytes(idx) & 255) << 24) +
      ((bytes(idx + 1) & 255) << 16) +
      ((bytes(idx + 2) & 255) << 8) +
      (bytes(idx + 3) & 255)

  def int2(bytes: Array[Byte], idx: Int): Short =
    (((bytes(idx) & 255) << 8) + (bytes(idx + 1) & 255)).toShort

  def bool(bytes: Array[Byte], idx: Int): Boolean = bytes(idx) == 1

  def float4(bytes: Array[Byte], idx: Int): Float =
    java.lang.Float.intBitsToFloat(int4(bytes, idx))

  def float8(bytes: Array[Byte], idx: Int): Double =
    java.lang.Double.longBitsToDouble(int8(bytes, idx))

  def int8(target: Array[Byte], idx: Int, value: Long): Unit = {
    target(idx) = (value >>> 56).toByte
    target(idx + 1) = (value >>> 48).toByte
    target(idx + 2) = (value >>> 40).toByte
    target(idx + 3) = (value >>> 32).toByte
    target(idx + 4) = (value >>> 24).toByte
    target(idx + 5) = (value >>> 16).toByte
    target(idx + 6) = (value >>> 8).toByte
    target(idx + 7) = value.toByte
  }

  def int4(target: Array[Byte], idx: Int, value: Int): Unit = {
    target(idx) = (value >>> 24).toByte
    target(idx + 1) = (value >>> 16).toByte
    target(idx + 2) = (value >>> 8).toByte
    target(idx + 3) = value.toByte
  }

  def int2(target: Array[Byte], idx: Int, value: Int): Unit = {
    target(idx) = (value >>> 8).toByte
    target(idx + 1) = value.toByte
  }

  def bool(target: Array[Byte], idx: Int, value: Boolean): Unit =
    target(idx) = if (value) 1.toByte else 0.toByte

  def float4(target: Array[Byte], idx: Int, value: Float): Unit =
    int4(target, idx, java.lang.Float.floatToRawIntBits(value))

  def float8(target: Array[Byte], idx: Int, value: Double): Unit =
    int8(target, idx, java.lang.Double.doubleToRawLongBits(value))
}
