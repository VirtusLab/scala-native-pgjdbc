/*
 * Copyright (c) 2020, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.util.internal.Nullness.castNonNull

import java.io.IOException
import java.lang.ref.Reference
import java.lang.ref.ReferenceQueue
// Platform deviation: pgjdbc uses SoftReference. On Scala Native 0.5.8 SoftReference is a plain
// strong reference that is never cleared or enqueued, so the static interner would grow without bound.
// WeakReference is GC-integrated there; entries are reclaimed sooner, which only lowers the hit rate.
// TODO: fix upstream when proven correct (SoftReference support in Scala Native), then revert.
import java.lang.ref.{WeakReference => SoftReference}
import java.lang.StringBuilder
import java.nio.charset.StandardCharsets
import java.util.Arrays
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentMap

import scala.util.boundary
import scala.util.boundary.break

/** Provides the canonicalization/interning of `String` instances which contain
  * only ascii characters, keyed by the `byte[]` representation (in ascii).
  *
  * The values are stored in [[SoftReference]]s, allowing them to be garbage
  * collected if not in use and there is memory pressure.
  *
  * <b>NOTE:</b> Instances are safe for concurrent use.
  *
  * @author
  *   Brett Okken
  */
private[core] final class AsciiStringInterner {
  import AsciiStringInterner._

  /** Custom [[SoftReference]] implementation which maintains a reference to the
    * key in the cache, which allows aggressive cleaning when garbage collector
    * collects the `String` instance.
    */
  private final class StringReference(
      private val key: BaseKey,
      referent: String
  ) extends SoftReference[String](referent, refQueue) {

    def dispose(): Unit = {
      cache.remove(key, this)
    }
  }

  /** Contains the canonicalized values, keyed by the ascii `byte[]`.
    */
  private[core] val cache: ConcurrentMap[BaseKey, SoftReference[String]] =
    new ConcurrentHashMap[BaseKey, SoftReference[String]](128)

  /** Used for [[Reference]] as values in `cache`.
    */
  private[core] val refQueue: ReferenceQueue[String] = new ReferenceQueue[String]()

  /** Preemptively populates a value into the cache. This is intended to be used
    * with `String` constants which are frequently used. While this can work
    * with other `String` values, if <i>val</i> is ever garbage collected, it
    * will not be actively removed from this instance.
    *
    * @param val
    *   The value to intern. Must not be `null`.
    * @return
    *   Indication if <i>val</i> is an ascii String and placed into cache.
    */
  def putString(`val`: String): Boolean = {
    // ask for utf-8 so that we can detect if any of the characters are not ascii
    val copy: Array[Byte] = `val`.getBytes(StandardCharsets.UTF_8)
    val hash: Int = hashKey(copy, 0, copy.length)
    if (hash == 0) {
      false
    } else {
      val key = new Key(copy, hash)
      // we are assuming this is a java interned string from , so this is unlikely to ever be
      // reclaimed. so there is no value in using the custom StringReference or hand off to
      // the refQueue.
      // on the outside chance it actually does get reclaimed, it will just hang around as an
      // empty reference in the map unless/until attempted to be retrieved
      cache.put(key, new SoftReference[String](`val`))
      true
    }
  }

  /** Produces a [[String]] instance for the given <i>bytes</i>. If all are
    * valid ascii (i.e. `>= 0`) either an existing value will be returned, or
    * the newly created `String` will be stored before being returned.
    *
    * If non-ascii bytes are discovered, the <i>encoding</i> will be used to
    * [[Encoding#decode(byte[], int, int) decode]] and that value will be
    * returned (but not stored).
    *
    * @param bytes
    *   The bytes of the String. Must not be `null`.
    * @param offset
    *   Offset into <i>bytes</i> to start.
    * @param length
    *   The number of bytes in <i>bytes</i> which are relevant.
    * @param encoding
    *   To use if non-ascii bytes seen.
    * @return
    *   Decoded `String` from <i>bytes</i>.
    * @throws IOException
    *   If error decoding from <i>Encoding</i>.
    */
  @throws[IOException]
  def getString(
      bytes: Array[Byte],
      offset: Int,
      length: Int,
      encoding: Encoding
  ): String = boundary {
    if (length == 0) {
      break("")
    }

    val hash: Int = hashKey(bytes, offset, length)
    // 0 indicates the presence of a non-ascii character - defer to encoding to create the string
    if (hash == 0) {
      break(encoding.decode(bytes, offset, length))
    }
    cleanQueue()
    // create a TempKey with the byte[] given
    val tempKey = new TempKey(hash, bytes, offset, length)
    var ref: SoftReference[String] = cache.get(tempKey)
    if (ref != null) {
      val v: String = ref.get()
      if (v != null) {
        break(v)
      }
    }
    // in order to insert we need to create a "real" key with copy of bytes that will not be changed
    val copy: Array[Byte] = Arrays.copyOfRange(bytes, offset, offset + length)
    val key = new Key(copy, hash)
    val value = new String(copy, StandardCharsets.US_ASCII)

    // handle case where a concurrent thread has populated the map or existing value has cleared reference
    ref = cache.compute(
      key,
      (k, v) => {
        if (v == null) {
          new StringReference(key, value)
        } else {
          val existing: String = v.get()
          if (existing != null) v else new StringReference(key, value)
        }
      }
    )

    castNonNull(ref.get())
  }

  /** Produces a [[String]] instance for the given <i>bytes</i>.
    *
    * If all are valid ascii (i.e. `>= 0`) and a corresponding `String` value
    * exists, it will be returned. If no value exists, a `String` will be
    * created, but not stored.
    *
    * If non-ascii bytes are discovered, the <i>encoding</i> will be used to
    * [[Encoding#decode(byte[], int, int) decode]] and that value will be
    * returned (but not stored).
    *
    * @param bytes
    *   The bytes of the String. Must not be `null`.
    * @param offset
    *   Offset into <i>bytes</i> to start.
    * @param length
    *   The number of bytes in <i>bytes</i> which are relevant.
    * @param encoding
    *   To use if non-ascii bytes seen.
    * @return
    *   Decoded `String` from <i>bytes</i>.
    * @throws IOException
    *   If error decoding from <i>Encoding</i>.
    */
  @throws[IOException]
  def getStringIfPresent(
      bytes: Array[Byte],
      offset: Int,
      length: Int,
      encoding: Encoding
  ): String = boundary {
    if (length == 0) {
      break("")
    }

    val hash: Int = hashKey(bytes, offset, length)
    // 0 indicates the presence of a non-ascii character - defer to encoding to create the string
    if (hash == 0) {
      break(encoding.decode(bytes, offset, length))
    }
    cleanQueue()
    // create a TempKey with the byte[] given
    val tempKey = new TempKey(hash, bytes, offset, length)
    val ref: SoftReference[String] = cache.get(tempKey)
    if (ref != null) {
      val v: String = ref.get()
      if (v != null) {
        break(v)
      }
    }

    new String(bytes, offset, length, StandardCharsets.US_ASCII)
  }

  /** Process any entries in [[refQueue]] to purge from the [[cache]].
    * @see
    *   StringReference#dispose()
    */
  private def cleanQueue(): Unit = {
    var ref: Reference[? <: String] = refQueue.poll()
    while (ref != null) {
      ref.asInstanceOf[StringReference].dispose()
      ref = refQueue.poll()
    }
  }

  /** {@inheritDoc}
    */
  override def toString(): String = {
    val sb = new StringBuilder(32 + (8 * cache.size()))
    sb.append("AsciiStringInterner [")
    cache.forEach((k, v) => {
      sb.append('\'')
      k.appendString(sb)
      sb.append("', ")
    })
    // replace trailing ', ' with ']';
    val length: Int = sb.length()
    if (length > 21) {
      sb.setLength(sb.length() - 2)
    }
    sb.append(']')
    sb.toString()
  }
}

private[core] object AsciiStringInterner {

  private[core] abstract class BaseKey(private val hash: Int) {

    override final def hashCode(): Int = hash

    override final def equals(obj: Any): Boolean = {
      if (obj.asInstanceOf[AnyRef] eq this) {
        true
      } else if (!obj.isInstanceOf[BaseKey]) {
        false
      } else {
        val other: BaseKey = obj.asInstanceOf[BaseKey]
        equalsBytes(other)
      }
    }

    private[AsciiStringInterner] def equalsBytes(other: BaseKey): Boolean

    def equals(other: Array[Byte], offset: Int, length: Int): Boolean

    private[AsciiStringInterner] def appendString(sb: StringBuilder): Unit
  }

  /** Only used for lookups, never to actually store entries.
    */
  private class TempKey(
      hash: Int,
      private[AsciiStringInterner] val bytes: Array[Byte],
      private[AsciiStringInterner] val offset: Int,
      private[AsciiStringInterner] val length: Int
  ) extends BaseKey(hash) {

    override private[AsciiStringInterner] def equalsBytes(other: BaseKey): Boolean =
      other.equals(bytes, offset, length)

    override def equals(other: Array[Byte], offset: Int, length: Int): Boolean =
      arrayEquals(this.bytes, this.offset, this.length, other, offset, length)

    override private[AsciiStringInterner] def appendString(sb: StringBuilder): Unit = {
      var i = offset
      val j = offset + length
      while (i < j) {
        sb.append(bytes(i).toChar)
        i += 1
      }
    }
  }

  /** Instance used for inserting values into the cache. The `byte[]` must be a
    * copy that will never be mutated.
    */
  private final class Key(
      private[AsciiStringInterner] val key: Array[Byte],
      hash: Int
  ) extends BaseKey(hash) {

    /** {@inheritDoc}
      */
    override private[AsciiStringInterner] def equalsBytes(other: BaseKey): Boolean =
      other.equals(key, 0, key.length)

    override def equals(other: Array[Byte], offset: Int, length: Int): Boolean =
      arrayEquals(this.key, 0, this.key.length, other, offset, length)

    /** {@inheritDoc}
      */
    override private[AsciiStringInterner] def appendString(sb: StringBuilder): Unit = {
      var i = 0
      while (i < key.length) {
        sb.append(key(i).toChar)
        i += 1
      }
    }
  }

  /** Generates a hash value for the relevant entries in <i>bytes</i> as long as
    * all values are ascii (`>= 0`).
    * @return
    *   hash code for relevant bytes, or `0` if non-ascii bytes present.
    */
  private def hashKey(bytes: Array[Byte], offset: Int, length: Int): Int =
    boundary {
      var result = 1
      var i = offset
      val j = offset + length
      while (i < j) {
        val b: Byte = bytes(i)
        // bytes are signed values. all ascii values are positive
        if (b < 0) {
          break(0)
        }
        result = 31 * result + b
        i += 1
      }
      result
    }

  /** Performs equality check between <i>a</i> and <i>b</i> (with corresponding
    * offset/length values).
    *
    * The `static boolean equals(byte[].class, int, int, byte[], int, int}`
    * method in [[java.util.Arrays]] is optimized for longer `byte[]` instances
    * than is expected to be seen here.
    */
  private[core] def arrayEquals(
      a: Array[Byte],
      aOffset: Int,
      aLength: Int,
      b: Array[Byte],
      bOffset: Int,
      bLength: Int
  ): Boolean = boundary {
    if (aLength != bLength) {
      break(false)
    }
    // Upstream note: in jdk9, could use VarHandle to read 4 bytes at a time as an int for comparison
    // or 8 bytes as a long - though we likely expect short values here
    var i = 0
    while (i < aLength) {
      if (a(aOffset + i) != b(bOffset + i)) {
        break(false)
      }
      i += 1
    }
    true
  }
}
