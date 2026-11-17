package org.postgresql.jdbc

import org.postgresql.core.Oid

/** Ported from pgjdbc's org/postgresql/jdbc/LongArraysTest.java. */
class LongArraysTests extends AbstractArraysTest[Array[Long]](LongArraysTests.data, true, Oid.INT8_ARRAY)

object LongArraysTests:
  private val data: Array[Array[Array[Long]]] = Array(
    Array(Array[Long](1, 2, 3, 4), Array[Long](5, 6, 7, 8), Array[Long](9, 10, 11, 12)),
    Array(Array[Long](13, 14, 15, 16), Array[Long](17, 18, 19, 20), Array[Long](21, 22, 23, 24))
  )
