package org.postgresql.jdbc

import org.postgresql.core.Oid

/** Ported from pgjdbc's org/postgresql/jdbc/DoubleArraysTest.java. */
class DoubleArraysTests extends AbstractArraysTest[Array[Double]](DoubleArraysTests.data, true, Oid.FLOAT8_ARRAY)

object DoubleArraysTests:
  private val data: Array[Array[Array[Double]]] = Array(
    Array(Array[Double](1.2, 2.3, 3.7, 4.9), Array[Double](5, 6, 7, 8), Array[Double](9, 10, 11, 12)),
    Array(Array[Double](13, 14, 15, 16), Array[Double](17, 18, 19, 20), Array[Double](21, 22, 23, 24))
  )
