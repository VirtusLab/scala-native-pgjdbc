package org.postgresql.jdbc

import org.postgresql.core.Oid
import java.lang.Float as JFloat

/** Ported from pgjdbc's org/postgresql/jdbc/FloatObjectArraysTest.java. */
class FloatObjectArraysTests extends AbstractArraysTest[Array[JFloat]](FloatObjectArraysTests.data, true, Oid.FLOAT4_ARRAY)

object FloatObjectArraysTests:
  private val data: Array[Array[Array[JFloat]]] = Array(
    Array(Array[JFloat](1.3f, 2.4f, 3.1f, 4.2f), Array[JFloat](5f, 6f, 7f, 8f), Array[JFloat](9f, 10f, 11f, 12f)),
    Array(Array[JFloat](13f, 14f, 15f, 16f), Array[JFloat](17f, 18f, 19f, null), Array[JFloat](21f, 22f, 23f, 24f))
  )
