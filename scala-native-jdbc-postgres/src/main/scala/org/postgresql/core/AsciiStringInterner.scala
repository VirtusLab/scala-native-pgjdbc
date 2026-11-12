/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

import org.postgresql.util.internal.Nullness.castNonNull

import java.io.IOException
import java.lang.ref.{ReferenceQueue, SoftReference}
import java.nio.charset.StandardCharsets
import java.util
import java.util.concurrent.ConcurrentHashMap

private[core] final class AsciiStringInterner {

  private abstract class BaseKey(private val hash: Int) {
    override final def hashCode(): Int = hash

    override final def equals(obj: Any): Boolean = obj match {
      case other: BaseKey => equalsBytes(other)
      case _              => false
    }

    def equalsBytes(other: BaseKey): Boolean
    def equals(other: Array[Byte], offset: Int, length: Int): Boolean
    def appendString(sb: StringBuilder): Unit
  }

  private class TempKey(
      hash: Int,
      val bytes: Array[Byte],
      val offset: Int,
      val length: Int
  ) extends BaseKey(hash) {
    override def equalsBytes(other: BaseKey): Boolean =
      other.equals(bytes, offset, length)

    override def equals(other: Array[Byte], offset: Int, length: Int): Boolean =
      AsciiStringInterner.arrayEquals(
        this.bytes,
        this.offset,
        this.length,
        other,
        offset,
        length
      )

    override def appendString(sb: StringBuilder): Unit = {
      var i = offset
      val j = offset + length
      while (i < j) {
        sb.append(bytes(i).toChar)
        i += 1
      }
    }
  }

  private final class Key(val key: Array[Byte], hash: Int)
      extends BaseKey(hash) {
    override def equalsBytes(other: BaseKey): Boolean =
      other.equals(key, 0, key.length)

    override def equals(other: Array[Byte], offset: Int, length: Int): Boolean =
      AsciiStringInterner.arrayEquals(
        this.key,
        0,
        this.key.length,
        other,
        offset,
        length
      )

    override def appendString(sb: StringBuilder): Unit = {
      var i = 0
      while (i < key.length) {
        sb.append(key(i).toChar)
        i += 1
      }
    }
  }

  private final class StringReference(
      private val key: BaseKey,
      referent: String
  ) extends SoftReference[String](referent, refQueue) {
    def dispose(): Unit = cache.remove(key, this)
  }

  private val cache: ConcurrentHashMap[BaseKey, SoftReference[String]] =
    new ConcurrentHashMap[BaseKey, SoftReference[String]](128)
  private val refQueue: ReferenceQueue[String] = new ReferenceQueue[String]()

  def putString(value: String): Boolean = {
    val copy = value.getBytes(StandardCharsets.UTF_8)
    val hash = AsciiStringInterner.hashKey(copy, 0, copy.length)
    if (hash == 0) return false
    val key = new Key(copy, hash)
    cache.put(key, new SoftReference[String](value))
    true
  }

  @throws[IOException]
  def getString(
      bytes: Array[Byte],
      offset: Int,
      length: Int,
      encoding: Encoding
  ): String = {
    if (length == 0) return ""

    val hash = AsciiStringInterner.hashKey(bytes, offset, length)
    if (hash == 0) return encoding.decode(bytes, offset, length)

    cleanQueue()
    val tempKey = new TempKey(hash, bytes, offset, length)
    var ref = cache.get(tempKey)
    if (ref != null) {
      val v = ref.get()
      if (v != null) return v
    }

    val copy = util.Arrays.copyOfRange(bytes, offset, offset + length)
    val key = new Key(copy, hash)
    val value = new String(copy, StandardCharsets.US_ASCII)

    ref = cache.compute(
      key,
      (_, v) => {
        if (v == null) new StringReference(key, value)
        else {
          val existing = v.get()
          if (existing != null) v else new StringReference(key, value)
        }
      }
    )

    castNonNull(ref.get())
  }

  @throws[IOException]
  def getStringIfPresent(
      bytes: Array[Byte],
      offset: Int,
      length: Int,
      encoding: Encoding
  ): String = {
    if (length == 0) return ""

    val hash = AsciiStringInterner.hashKey(bytes, offset, length)
    if (hash == 0) return encoding.decode(bytes, offset, length)

    cleanQueue()
    val tempKey = new TempKey(hash, bytes, offset, length)
    val ref = cache.get(tempKey)
    if (ref != null) {
      val v = ref.get()
      if (v != null) return v
    }

    new String(bytes, offset, length, StandardCharsets.US_ASCII)
  }

  private def cleanQueue(): Unit = {
    var ref = refQueue.poll()
    while (ref != null) {
      ref.asInstanceOf[StringReference].dispose()
      ref = refQueue.poll()
    }
  }

  override def toString: String = {
    val sb = new StringBuilder(32 + (8 * cache.size()))
    sb.append("AsciiStringInterner [")
    cache.forEach((k, _) => {
      sb.append('\'')
      k.appendString(sb)
      sb.append("', ")
    })
    val length = sb.length
    if (length > 21) sb.setLength(sb.length - 2)
    sb.append(']')
    sb.toString
  }
}

private[core] object AsciiStringInterner {
  def hashKey(bytes: Array[Byte], offset: Int, length: Int): Int = {
    var result = 1
    var i = offset
    val j = offset + length
    while (i < j) {
      val b = bytes(i)
      if (b < 0) return 0
      result = 31 * result + b
      i += 1
    }
    result
  }

  def arrayEquals(
      a: Array[Byte],
      aOffset: Int,
      aLength: Int,
      b: Array[Byte],
      bOffset: Int,
      bLength: Int
  ): Boolean = {
    if (aLength != bLength) return false
    var i = 0
    while (i < aLength) {
      if (a(aOffset + i) != b(bOffset + i)) return false
      i += 1
    }
    true
  }
}
