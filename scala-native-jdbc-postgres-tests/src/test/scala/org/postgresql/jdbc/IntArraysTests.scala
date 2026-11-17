package org.postgresql.jdbc

import org.postgresql.core.Oid

/** Ported from pgjdbc's org/postgresql/jdbc/IntArraysTest.java. */
class IntArraysTests extends AbstractArraysTest[Array[Int]](IntArraysTests.data, true, Oid.INT4_ARRAY)

object IntArraysTests:
  private val data: Array[Array[Array[Int]]] = Array(
    Array(Array(1, 2, 3, 4), Array(5, 6, 7, 8), Array(9, 10, 11, 12)),
    Array(Array(13, 14, 15, 16), Array(17, 18, 19, 20), Array(21, 22, 23, 24))
  )
