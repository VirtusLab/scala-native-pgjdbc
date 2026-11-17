package org.postgresql.jdbc

import org.postgresql.core.Oid
import java.lang.Boolean as JBoolean

/** Ported from pgjdbc's org/postgresql/jdbc/BooleanObjectArraysTest.java. */
class BooleanObjectArraysTests extends AbstractArraysTest[Array[JBoolean]](BooleanObjectArraysTests.data, true, Oid.BOOL_ARRAY)

object BooleanObjectArraysTests:
  private val data: Array[Array[Array[JBoolean]]] = Array(
    Array(Array[JBoolean](true, false, null, true), Array[JBoolean](false, false, true, true), Array[JBoolean](true, true, false, false)),
    Array(Array[JBoolean](false, true, true, false), Array[JBoolean](true, false, true, null), Array[JBoolean](false, true, false, true))
  )
