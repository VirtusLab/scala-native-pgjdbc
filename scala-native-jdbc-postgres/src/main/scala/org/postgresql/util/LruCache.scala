/*
 * Copyright (c) 2015, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.util

import java.sql.SQLException
import java.util.{Iterator as JIterator, LinkedHashMap, Map as JMap}

import scala.annotation.targetName

/** Caches values in simple least-recently-accessed order.
  */
class LruCache[Key <: AnyRef, Value <: CanEstimateSize & AnyRef](
    maxSizeEntries: Int,
    maxSizeBytes: Long,
    accessOrder: Boolean,
    createAction: LruCache.CreateAction[Key, Value] | Null,
    onEvict: LruCache.EvictAction[Value] | Null
) extends Gettable[Key, Value] {

  def this(maxSizeEntries: Int, maxSizeBytes: Long, accessOrder: Boolean) =
    this(maxSizeEntries, maxSizeBytes, accessOrder, null, null)

  private var currentSize: Long = 0L

  private val cache: JMap[Key, Value] =
    new LinkedHashMap[Key, Value](16, 0.75f, accessOrder) {
      override protected def removeEldestEntry(
          eldest: JMap.Entry[Key, Value]
      ): Boolean = {
        if (size() <= maxSizeEntries && currentSize <= maxSizeBytes) {
          return false
        }

        val it = entrySet().iterator()
        while (it.hasNext) {
          if (size() <= maxSizeEntries && currentSize <= maxSizeBytes) {
            return false
          }

          val entry = it.next()
          evictValue(entry.getValue)
          val valueSize = entry.getValue.getSize()
          if (valueSize > 0) {
            currentSize -= valueSize
          }
          it.remove()
        }
        false
      }
    }

  private def evictValue(value: Value): Unit = {
    try {
      if (onEvict != null) {
        onEvict.evict(value)
      }
    } catch {
      case _: SQLException => /* ignore */
    }
  }

  /** Returns an entry from the cache.
    */
  @targetName("gettableGet")
  override def get(key: Key): Value | Null = {
    cache.synchronized {
      cache.get(key)
    }
  }

  /** Borrows an entry from the cache.
    */
  @throws[SQLException]
  def borrow(key: Key): Value = {
    cache.synchronized {
      val value = cache.remove(key)
      if (value == null) {
        if (createAction == null) {
          throw new UnsupportedOperationException(
            "createAction == null, so can't create object"
          )
        }
        return createAction.create(key)
      }
      currentSize -= value.getSize()
      value
    }
  }

  /** Returns given value to the cache.
    */
  def put(key: Key, value: Value): Unit = {
    cache.synchronized {
      val valueSize = value.getSize()
      if (
        maxSizeBytes == 0 || maxSizeEntries == 0 || valueSize * 2 > maxSizeBytes
      ) {
        evictValue(value)
        return
      }
      currentSize += valueSize
      val prev = cache.put(key, value)
      if (prev == null) {
        return
      }
      currentSize -= prev.getSize()
      if (prev ne value) {
        evictValue(prev)
      }
    }
  }

  /** Puts all the values from the given map into the cache.
    */
  def putAll(m: JMap[Key, Value]): Unit = {
    cache.synchronized {
      val it = m.entrySet().iterator()
      while (it.hasNext) {
        val entry = it.next()
        this.put(entry.getKey, entry.getValue)
      }
    }
  }
}

object LruCache {
  trait EvictAction[Value] {
    @throws[SQLException]
    def evict(value: Value): Unit
  }

  trait CreateAction[Key, Value] {
    @throws[SQLException]
    def create(key: Key): Value
  }
}
